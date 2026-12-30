package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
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

    /** 读端点入口 (功能点闸在规则件) */
    public ReportSettleMonthView monthView(int year, int month) {
        validator.assertViewAllowed();
        return monthViewAfterWrite(year, month);
    }

    /** 写后回显 (不再过点闸, 调用方已是写点授权) */
    public ReportSettleMonthView monthViewAfterWrite(int year, int month) {
        ReportSettleMonthEntity head = findHeadOrNull(year, month);
        List<ReportSettleRowEntity> rows = head == null ? List.of() : rowsOf(head.getId());
        return ReportSettleMapping.monthView(head, year, month, isCurrentMonth(year, month),
                validator.startMonth().toString(), rows, adjustsOf(rows));
    }

    /** 月头 (可空语义) */
    public ReportSettleMonthEntity findHeadOrNull(int year, int month) {
        return monthMapper.selectOne(Wrappers.<ReportSettleMonthEntity>lambdaQuery()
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

    /** 当月 (只预览, 不能确认/微调) */
    public boolean isCurrentMonth(int year, int month) {
        return YearMonth.from(OaTime.today()).equals(YearMonth.of(year, month));
    }
}