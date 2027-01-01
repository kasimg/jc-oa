package com.jc.oa.report.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.SettlePeriod;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.ReportErrorCode;
import com.jc.oa.report.dto.ReportSettleAdjustRequest;
import com.jc.oa.report.dto.ReportSettleConfirmRequest;
import com.jc.oa.report.dto.ReportSettleConfirmView;
import com.jc.oa.report.dto.ReportSettleMonthView;
import com.jc.oa.report.dto.ReportSettlePeriodRequest;
import com.jc.oa.report.entity.ReportSettleAdjustLogEntity;
import com.jc.oa.report.entity.ReportSettleMonthEntity;
import com.jc.oa.report.entity.ReportSettleRowEntity;
import com.jc.oa.report.enums.ReportSettleStatusEnum;
import com.jc.oa.report.mapper.ReportSettleAdjustLogMapper;
import com.jc.oa.report.mapper.ReportSettleMonthMapper;
import com.jc.oa.report.mapper.ReportSettleRowMapper;
import com.jc.oa.report.service.support.ReportSettleAmountSupport;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日报结算写服务 (流程 = 重算 → 确认, 整月一键; 要改先取消确认; 当月只预览):
 * recalc 重算并 upsert 人月行 (保留人事调整次数, 系统次数覆盖); confirm 先兜底重算,
 * 未判定窗口拒 (SAL/REPORT-1014), 两类前列示未 ack 则返回不确认; cancel 解锁月闸;
 * adjust 微调加减次数 + 原因留痕 (append-only), 金额按结算次数重算。
 */
@Service
@RequiredArgsConstructor
public class ReportSettleWriteService {

    private final ReportSettleMonthMapper monthMapper;
    private final ReportSettleRowMapper rowMapper;
    private final ReportSettleAdjustLogMapper adjustLogMapper;
    private final ReportSettleQueryService queryService;
    private final ReportSettleCalculateSupport calculateSupport;
    private final ReportSettleValidator validator;
    private final WorkReportQueryService workReportQueryService;

    /** 重算 (人事手动; 已确认拒; 未来周期/早于起算月拒; 按考勤组×周期独立) */
    @Transactional
    public ReportSettleMonthView recalc(ReportSettlePeriodRequest req) {
        YearMonth month = YearMonth.of(req.year(), req.month());
        SettlePeriod period = validator.requirePeriod(req.groupId(), month);
        validator.assertSettleMonth(month, period);
        ReportSettleMonthEntity head =
                queryService.findHeadOrNull(period.groupId(), req.year(), req.month());
        validator.assertNotConfirmed(head);
        head = ensureHead(period.groupId(), req.year(), req.month());
        mergeRows(head, calculateSupport.calculate(period.groupId(), month, OaTime.now(),
                periodStart()).rows());
        head.setRecalcAt(OaTime.now());
        head.setRecalcBy(ActorUtils.require().userId());
        monthMapper.updateById(head);
        return queryService.monthViewAfterWrite(period, req.year(), req.month());
    }

    /** 确认 (整组一键; 先兜底重算 + 检查, 三类前列示见 D28) */
    @Transactional
    public ReportSettleConfirmView confirm(ReportSettleConfirmRequest req) {
        YearMonth month = YearMonth.of(req.year(), req.month());
        SettlePeriod period = validator.requirePeriod(req.groupId(), month);
        validator.assertConfirmable(month, period);
        ReportSettleMonthEntity head =
                queryService.findHeadOrNull(period.groupId(), req.year(), req.month());
        if (head != null && head.getStatus() != null
                && head.getStatus() == ReportSettleStatusEnum.CONFIRMED.code()) {
            return new ReportSettleConfirmView(true, List.of(), List.of(),
                    ReportConstants.SETTLE_CONFIRMED_TEXT);
        }
        List<ReportSettleRowEntity> snapshot = head == null ? List.of()
                : queryService.rowsOf(head.getId());
        ReportSettleCalculateSupport.CalcResult calc =
                calculateSupport.calculate(period.groupId(), month, OaTime.now(), periodStart());
        validator.assertWindowsJudged(calc.rows());
        List<String> changed = changedNames(snapshot, calc.rows());
        if (warnNeeded(req, changed, calc.leaveMissNames())) {
            return new ReportSettleConfirmView(false, calc.leaveMissNames(), changed,
                    ReportConstants.SETTLE_NEED_ACK_TEXT);
        }
        head = head == null ? ensureHead(period.groupId(), req.year(), req.month()) : head;
        mergeRows(head, calc.rows());
        head.setStatus(ReportSettleStatusEnum.CONFIRMED.code());
        head.setConfirmAt(OaTime.now());
        head.setConfirmBy(ActorUtils.require().userId());
        monthMapper.updateById(head);
        return new ReportSettleConfirmView(true, List.of(), List.of(),
                ReportConstants.SETTLE_CONFIRMED_TEXT);
    }

    /** 取消确认 (回未确认; 月度单已确认锁定拒) */
    @Transactional
    public ReportSettleMonthView cancelConfirm(ReportSettlePeriodRequest req) {
        YearMonth month = YearMonth.of(req.year(), req.month());
        SettlePeriod period = validator.requirePeriod(req.groupId(), month);
        ReportSettleMonthEntity head =
                queryService.findHeadOrNull(period.groupId(), req.year(), req.month());
        if (head == null || head.getStatus() == null
                || head.getStatus() != ReportSettleStatusEnum.CONFIRMED.code()) {
            return queryService.monthViewAfterWrite(period, req.year(), req.month());
        }
        validator.assertMonthlyNotLocked(period.groupId(), req.year(), req.month());
        head.setStatus(ReportSettleStatusEnum.PENDING.code());
        head.setConfirmAt(null);
        head.setConfirmBy(null);
        monthMapper.updateById(head);
        return queryService.monthViewAfterWrite(period, req.year(), req.month());
    }

    /** 微调 (加减次数, 原因必填; 重算不冲调整数; 周期按行所属组判定) */
    @Transactional
    public ReportSettleMonthView adjust(ReportSettleAdjustRequest req) {
        ReportSettleRowEntity row = ReportErrorCode.SETTLE_ROW_NOT_FOUND.require(
                rowMapper.selectById(parseId(req.rowId())));
        ReportSettleMonthEntity head = ReportErrorCode.SETTLE_ROW_NOT_FOUND.require(
                monthMapper.selectById(row.getSettleId()));
        YearMonth month = YearMonth.of(head.getStatYear(), head.getStatMonth());
        SettlePeriod period = validator.requirePeriod(head, month);
        validator.assertAdjustable(month, period, head);
        validator.assertReason(req.reason());
        int lateDelta = intOrZero(req.lateDelta());
        int missDelta = intOrZero(req.missDelta());
        row.setAdjLate(intOrZero(row.getAdjLate()) + lateDelta);
        row.setAdjMiss(intOrZero(row.getAdjMiss()) + missDelta);
        applyAmounts(row);
        rowMapper.updateById(row);
        ReportSettleAdjustLogEntity log = new ReportSettleAdjustLogEntity();
        log.setSettleId(row.getSettleId());
        log.setRowId(row.getId());
        log.setEmployeeId(row.getEmployeeId());
        log.setLateDelta(lateDelta);
        log.setMissDelta(missDelta);
        log.setReason(OaTexts.trim(req.reason()));
        adjustLogMapper.insert(log);
        return queryService.monthViewAfterWrite(period, head.getStatYear(), head.getStatMonth());
    }

    // ==== 私有件 ====

    /** 确认前列示判定: 有变化未 ack / 有放假漏交未 ack → 先列名单再点一次 */
    private static boolean warnNeeded(ReportSettleConfirmRequest req, List<String> changed,
            List<String> leaveMiss) {
        boolean needChanged = !changed.isEmpty() && !Boolean.TRUE.equals(req.ackChanged());
        boolean needLeave = !leaveMiss.isEmpty() && !Boolean.TRUE.equals(req.ackLeaveMiss());
        return needChanged || needLeave;
    }

    /** 兜底重算前后数字变化的人 (无既有行 = 首次确认, 不算变化) */
    private static List<String> changedNames(List<ReportSettleRowEntity> old,
            List<ReportSettleRowEntity> fresh) {
        Map<Long, ReportSettleRowEntity> oldByEmp = new LinkedHashMap<>();
        for (ReportSettleRowEntity row : old) {
            oldByEmp.put(row.getEmployeeId(), row);
        }
        List<String> names = new ArrayList<>();
        for (ReportSettleRowEntity row : fresh) {
            ReportSettleRowEntity before = oldByEmp.get(row.getEmployeeId());
            if (before != null && changed(before, row)) {
                names.add(row.getEmployeeName());
            }
        }
        return names;
    }

    /** 系统次数变了 (金额由次数派生, 次数比即金额比; 调整次数两轮同值) */
    private static boolean changed(ReportSettleRowEntity before, ReportSettleRowEntity after) {
        int adjLate = intOrZero(before.getAdjLate());
        int adjMiss = intOrZero(before.getAdjMiss());
        int beforeLate = ReportSettleAmountSupport.settledCount(intOrZero(before.getLateCount()), adjLate);
        int afterLate = ReportSettleAmountSupport.settledCount(intOrZero(after.getLateCount()), adjLate);
        int beforeMiss = ReportSettleAmountSupport.settledCount(intOrZero(before.getMissCount()), adjMiss);
        int afterMiss = ReportSettleAmountSupport.settledCount(intOrZero(after.getMissCount()), adjMiss);
        return beforeLate != afterLate || beforeMiss != afterMiss;
    }

    /** 月头取或建 (状态 0; 按考勤组×年月) */
    private ReportSettleMonthEntity ensureHead(long groupId, int year, int month) {
        ReportSettleMonthEntity head = queryService.findHeadOrNull(groupId, year, month);
        if (head != null) {
            return head;
        }
        ReportSettleMonthEntity created = new ReportSettleMonthEntity();
        created.setAttGroupId(groupId);
        created.setStatYear(year);
        created.setStatMonth(month);
        created.setStatus(ReportSettleStatusEnum.PENDING.code());
        monthMapper.insert(created);
        return created;
    }

    /** upsert 人月行: 老行保留 id 与人事调整次数, 系统次数/金额覆盖; 不在册行逻辑删 */
    private void mergeRows(ReportSettleMonthEntity head, List<ReportSettleRowEntity> fresh) {
        Map<Long, ReportSettleRowEntity> existing = new LinkedHashMap<>();
        for (ReportSettleRowEntity row : queryService.rowsOf(head.getId())) {
            existing.put(row.getEmployeeId(), row);
        }
        Set<Long> kept = new LinkedHashSet<>();
        for (ReportSettleRowEntity row : fresh) {
            ReportSettleRowEntity old = existing.get(row.getEmployeeId());
            if (old == null) {
                row.setSettleId(head.getId());
                applyAmounts(row);
                rowMapper.insert(row);
                continue;
            }
            row.setId(old.getId());
            row.setSettleId(head.getId());
            row.setAdjLate(old.getAdjLate());
            row.setAdjMiss(old.getAdjMiss());
            applyAmounts(row);
            rowMapper.updateById(row);
            kept.add(old.getEmployeeId());
        }
        for (ReportSettleRowEntity old : existing.values()) {
            if (!kept.contains(old.getEmployeeId())) {
                rowMapper.deleteById(old.getId());
            }
        }
    }

    /** 金额按结算次数重算 (系统 + 人事调整, 最少 0) */
    private static void applyAmounts(ReportSettleRowEntity row) {
        int late = ReportSettleAmountSupport.settledCount(intOrZero(row.getLateCount()),
                intOrZero(row.getAdjLate()));
        int miss = ReportSettleAmountSupport.settledCount(intOrZero(row.getMissCount()),
                intOrZero(row.getAdjMiss()));
        row.setLateAmount(ReportSettleAmountSupport.late(late));
        row.setMissAmount(ReportSettleAmountSupport.miss(miss));
        row.setTotalAmount(row.getLateAmount().add(row.getMissAmount()));
    }

    private long parseId(String raw) {
        try {
            return Long.parseLong(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw ReportErrorCode.SETTLE_ROW_NOT_FOUND.of();
        }
    }

    private static int intOrZero(Integer value) {
        return value == null ? 0 : value;
    }

    /** 窗口起点 (sys_config report.period_start, V287 起 17:50) */
    private LocalTime periodStart() {
        return workReportQueryService.periodStart();
    }
}