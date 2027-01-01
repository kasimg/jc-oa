package com.jc.oa.report.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.SettlePeriod;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.ReportErrorCode;
import com.jc.oa.report.entity.ReportSettleMonthEntity;
import com.jc.oa.report.entity.ReportSettleRowEntity;
import com.jc.oa.report.enums.ReportSettleStatusEnum;
import com.jc.oa.report.mapper.ReportPayrollRefMapper;
import com.jc.oa.report.mapper.ReportSysConfigRefMapper;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 日报结算规则闸 (红线 I-24 多行规则外置): 起算月 / 未来月 / 当月预览 / 已确认 / 微调原因 /
 * 确认前窗口已判定清单。错误出口全走 ReportErrorCode, 闸序 = 方案档 §2.4。
 */
@Component
@RequiredArgsConstructor
public class ReportSettleValidator {

    /** 未判定窗口名单上限 (超量截断「等 N 人」) */
    private static final int BLOCK_LIST_LIMIT = 10;

    private final ReportSysConfigRefMapper sysConfigRefMapper;
    private final ReportPayrollRefMapper payrollRefMapper;
    private final AttendanceReportCalendarQuery calendarQuery;
    private final PointGate points;

    /** 查看权限闸 (report.settle.view; 读键只管键发不发, 功能点判在这里) */
    public void assertViewAllowed() {
        if (!points.holds(ReportConstants.POINT_SETTLE_VIEW)) {
            throw ReportErrorCode.SETTLE_DENIED.of();
        }
    }

    /** 本考勤组月度单已确认锁定 → 结算不可取消确认 (D27 联动; 跨域只读投影, 按考勤组隔离) */
    public void assertMonthlyNotLocked(long attGroupId, int year, int month) {
        if (payrollRefMapper.existsLockedMonthly(attGroupId, year, month,
                ReportConstants.PAYROLL_MONTHLY_LOCKED)) {
            throw ReportErrorCode.SETTLE_MONTHLY_LOCKED.of();
        }
    }

    /** 起算月 (sys_config yyyy-MM; 缺行/脏值回落远未来 = 不结算) */
    public YearMonth startMonth() {
        String value = OaTexts.blankToNull(OaTexts.trim(
                sysConfigRefMapper.valueByKey(ReportConstants.SETTLE_START_KEY)));
        String text = value == null ? ReportConstants.SETTLE_START_DEFAULT : value;
        try {
            return YearMonth.parse(text);
        } catch (DateTimeParseException e) {
            // swallow-ok: 脏配置回落默认起算月（视同不结算），不比静默漂移更早暴露
            return YearMonth.parse(ReportConstants.SETTLE_START_DEFAULT);
        }
    }

    /** 解析考勤组并取该组×结束月标签的结算周期 (空/非数字/查无 = REPORT-1026/1027) */
    public SettlePeriod requirePeriod(String rawGroupId, YearMonth label) {
        if (!OaTexts.hasText(rawGroupId)) {
            throw ReportErrorCode.SETTLE_GROUP_REQUIRED.of();
        }
        long groupId;
        try {
            groupId = Long.parseLong(OaTexts.trim(rawGroupId));
        } catch (NumberFormatException e) {
            throw ReportErrorCode.SETTLE_GROUP_NOT_FOUND.of();
        }
        SettlePeriod period = calendarQuery.settlePeriod(groupId, label);
        if (period == null) {
            throw ReportErrorCode.SETTLE_GROUP_NOT_FOUND.of();
        }
        return period;
    }

    /** 行所属月头 → 该组周期 (月头无考勤组按行查无处理) */
    public SettlePeriod requirePeriod(ReportSettleMonthEntity head, YearMonth label) {
        if (head.getAttGroupId() == null) {
            throw ReportErrorCode.SETTLE_ROW_NOT_FOUND.of();
        }
        return requirePeriod(String.valueOf(head.getAttGroupId()), label);
    }

    /** 当前周期未结束 (周期末日 >= 今天) = 仅预览; 周期结束次日起可确认/微调 */
    public boolean currentMonth(SettlePeriod period) {
        return !period.end().isBefore(OaTime.today());
    }

    /** 重算/首次确认: 早于起算月拒 → 周期尚未开始 (未来周期) 拒 */
    public void assertSettleMonth(YearMonth month, SettlePeriod period) {
        if (month.isBefore(startMonth())) {
            throw ReportErrorCode.SETTLE_BEFORE_START.of(startMonth().toString());
        }
        if (period.start().isAfter(OaTime.today())) {
            throw ReportErrorCode.SETTLE_FUTURE_MONTH.of();
        }
    }

    /** 已确认的月份拒重算/微调 (先取消确认) */
    public void assertNotConfirmed(ReportSettleMonthEntity head) {
        if (head != null && head.getStatus() != null
                && head.getStatus() == ReportSettleStatusEnum.CONFIRMED.code()) {
            throw ReportErrorCode.SETTLE_CONFIRMED.of();
        }
    }

    /** 确认只对已结束的周期 (未结束/未来周期拒) */
    public void assertConfirmable(YearMonth month, SettlePeriod period) {
        assertSettleMonth(month, period);
        if (currentMonth(period)) {
            throw ReportErrorCode.SETTLE_CURRENT_MONTH.of();
        }
    }

    /** 微调只对已结束且未确认的周期 */
    public void assertAdjustable(YearMonth month, SettlePeriod period, ReportSettleMonthEntity head) {
        assertSettleMonth(month, period);
        if (currentMonth(period)) {
            throw ReportErrorCode.SETTLE_CURRENT_MONTH.of();
        }
        assertNotConfirmed(head);
    }

    /** 微调原因必填 (trim 后空拒) */
    public void assertReason(String reason) {
        if (!OaTexts.hasText(OaTexts.trim(reason))) {
            throw ReportErrorCode.SETTLE_REASON_REQUIRED.of();
        }
    }

    /**
     * 确认前窗口判定清单: 有「未到截止」「待排班」即拒 (D28 第①类), 文案列人 × 窗口数;
     * 超量截断「等 N 人」。
     */
    public void assertWindowsJudged(List<ReportSettleRowEntity> rows) {
        List<String> blocked = new ArrayList<>();
        int total = 0;
        for (ReportSettleRowEntity row : rows) {
            int open = intOrZero(row.getPendingCount()) + intOrZero(row.getUnscheduledCount());
            if (open <= 0) {
                continue;
            }
            total++;
            if (blocked.size() < BLOCK_LIST_LIMIT) {
                blocked.add(String.format(ReportConstants.FMT_SETTLE_BLOCK,
                        row.getEmployeeName(), open));
            }
        }
        if (total == 0) {
            return;
        }
        String list = String.join(ReportConstants.FMT_SETTLE_LIST_JOIN, blocked);
        if (total > blocked.size()) {
            list = String.format(ReportConstants.FMT_SETTLE_MORE, list, total - blocked.size());
        }
        throw ReportErrorCode.SETTLE_WINDOW_OPEN.of(list);
    }

    private static int intOrZero(Integer value) {
        return value == null ? 0 : value;
    }
}