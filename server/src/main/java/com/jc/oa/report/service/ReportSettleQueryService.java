package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.SettlePeriod;
import com.jc.oa.report.dto.ReportSettleMonthView;
import com.jc.oa.report.entity.ReportSettleAdjustLogEntity;
import com.jc.oa.report.entity.ReportSettleMonthEntity;
import com.jc.oa.report.entity.ReportSettleRowEntity;
import com.jc.oa.report.mapper.ReportSettleAdjustLogMapper;
import com.jc.oa.report.mapper.ReportSettleMonthMapper;
import com.jc.oa.report.mapper.ReportSettleRowMapper;
import com.jc.oa.report.mapping.ReportSettleMapping;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日报结算读服务: 一月一视图 (月头状态 + 一人一行 + tip 日期清单 + 历次微调)。
 * 查看权限走功能点 report.settle.view (读键只管键发不发, 同旧全员统计先例)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportSettleQueryService {

    private final ReportSettleMonthMapper monthMapper;
    private final ReportSettleRowMapper rowMapper;
    private final ReportSettleAdjustLogMapper adjustLogMapper;
    private final ReportSettleValidator validator;

    /** 读端点入口 (功能点闸在规则件; groupId 必选, 周期窗口按组判定) */
    public ReportSettleMonthView monthView(int year, int month, String groupId) {
        validator.assertViewAllowed();
        SettlePeriod period = validator.requirePeriod(groupId, YearMonth.of(year, month));
        return monthViewAfterWrite(period, year, month);
    }

    /** 写后回显 (不再过点闸, 调用方已是写点授权) */
    public ReportSettleMonthView monthViewAfterWrite(SettlePeriod period, int year, int month) {
        ReportSettleMonthEntity head = findHeadOrNull(period.groupId(), year, month);
        List<ReportSettleRowEntity> rows = head == null ? List.of() : rowsOf(head.getId());
        return ReportSettleMapping.monthView(head, period, year, month,
                validator.currentMonth(period), validator.startMonth().toString(), rows,
                adjustsOf(rows));
    }

    /** 组×年月月头 (可空语义; 旧未分组兼容月头不参与按组读) */
    public ReportSettleMonthEntity findHeadOrNull(long groupId, int year, int month) {
        return monthMapper.selectOne(Wrappers.<ReportSettleMonthEntity>lambdaQuery()
                .eq(ReportSettleMonthEntity::getAttGroupId, groupId)
                .eq(ReportSettleMonthEntity::getStatYear, year)
                .eq(ReportSettleMonthEntity::getStatMonth, month)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 月头下的人月行 (姓名升序, 同屏稳定) */
    public List<ReportSettleRowEntity> rowsOf(long settleId) {
        return rowMapper.selectList(Wrappers.<ReportSettleRowEntity>lambdaQuery()
                .eq(ReportSettleRowEntity::getSettleId, settleId)
                .orderByAsc(ReportSettleRowEntity::getEmployeeName)
                .orderByAsc(ReportSettleRowEntity::getId));
    }

    /** 行 id → 微调留痕 (历次, 时间升序) */
    private Map<Long, List<ReportSettleAdjustLogEntity>> adjustsOf(List<ReportSettleRowEntity> rows) {
        Map<Long, List<ReportSettleAdjustLogEntity>> out = new LinkedHashMap<>();
        List<Long> rowIds = new ArrayList<>();
        for (ReportSettleRowEntity row : rows) {
            rowIds.add(row.getId());
        }
        if (rowIds.isEmpty()) {
            return out;
        }
        for (ReportSettleAdjustLogEntity log : adjustLogMapper.selectList(
                Wrappers.<ReportSettleAdjustLogEntity>lambdaQuery()
                        .in(ReportSettleAdjustLogEntity::getRowId, rowIds)
                        .orderByAsc(ReportSettleAdjustLogEntity::getId))) {
            out.computeIfAbsent(log.getRowId(), key -> new ArrayList<>()).add(log);
        }
        return out;
    }
}