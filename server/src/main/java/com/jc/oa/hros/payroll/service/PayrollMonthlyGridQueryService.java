package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditLogRowView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyGridRowView;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEditLogEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyEditLogMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapping.PayrollGridMapping;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度计薪单整表网格读服务 (C-2 贴片刀; Checkstyle 拆件 —— 网格两读从 PayrollMonthlyQueryService
 * 分出, 维表拼列同口径): monthlyGrid = 组×期全量行带列值快照全列 (行=组内员工, 列=模板全部薪资项目,
 * 动态列由首行快照派生); monthlyEditLogs = 单×列行级留痕 (最新在前, 格级 ▲ 历史浮层消费)。
 * 数据范围口径同 monthliesPage/monthlyDetail (visibleEmployeeIdsOrNull 过滤/拒)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollMonthlyGridQueryService {

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollMonthlyEditLogMapper editLogMapper;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyValidator monthlyValidator;
    private final OrgDataScopeService dataScope;

    /**
     * 整表网格 (C-2 定案 13): groupId/year/month 必选 (网格按组×期整批出, 缺 = 空集);
     * 行按员工 id 升序 (网格稳定序)。
     */
    public List<PayrollMonthlyGridRowView> monthlyGrid(Long groupId, Integer year, Integer month) {
        if (groupId == null || year == null || month == null) {
            return List.of();
        }
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        List<PayrollMonthlyEntity> rows = monthlyMapper.selectList(
                PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(PayrollMonthlyEntity::getGroupId, groupId)
                        .eq(PayrollMonthlyEntity::getStatYear, year)
                        .eq(PayrollMonthlyEntity::getStatMonth, month)
                        .in(visible != null, PayrollMonthlyEntity::getEmployeeId, visible)
                        .orderByAsc(PayrollMonthlyEntity::getEmployeeId), PayrollMonthlyEntity::getZone));
        Map<Long, String> employeeNames = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(PayrollEmployeeRefMapper.EmployeeRow::employeeId,
                        PayrollEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
        Set<Long> lockedBaseItemIds = PayrollMapping.lockedBaseItemIds(queryService.allItems());
        return rows.stream().map(m -> PayrollGridMapping.monthlyGridRow(m,
                employeeNames.get(m.getEmployeeId()),
                PayrollCalcSupport.readColumns(m.getItemValues()).stream()
                        .map(c -> PayrollMapping.monthlyColumn(c, lockedBaseItemIds)).toList())).toList();
    }

    /** 行级编辑留痕 (单×列, id 倒序最新在前; 单不在数据范围/查无 SAL-1044 同详情口径) */
    public List<PayrollMonthlyEditLogRowView> monthlyEditLogs(Long monthlyId, Long itemId) {
        if (monthlyId == null || itemId == null) {
            return List.of();
        }
        PayrollMonthlyEntity monthly = PayrollErrorCode.MONTHLY_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(monthlyMapper, PayrollMonthlyEntity::getId,
                        PayrollMonthlyEntity::getZone, monthlyId));
        monthlyValidator.checkEmployeeVisible(monthly.getEmployeeId(),
                PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull());
        return editLogMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEditLogEntity>lambdaQuery()
                        .eq(PayrollMonthlyEditLogEntity::getMonthlyId, monthlyId)
                        .eq(PayrollMonthlyEditLogEntity::getItemId, itemId)
                        .orderByDesc(PayrollMonthlyEditLogEntity::getId), PayrollMonthlyEditLogEntity::getZone)).stream()
                .map(PayrollGridMapping::editLogRow).toList();
    }
}
