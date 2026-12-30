package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.PayrollMonthlyExportConstants;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyExportView;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttMonthlyRow;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.EmployeeLoginRow;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport.Row;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度计薪单 xlsx 导出服务 (2026-12-01 导出重构, 原 CSV 出口删除): 对齐月度计薪单 26 列模板,
 * D~Z 固定金额列按项目名匹配 (Q 列多候选合计, 其余列取首个命中), 未匹配应发项追加至工资收入末;
 * 未匹配扣项不导出 (扣除项目固定 7 列); 导出前考勤闸 (SAL-1131)。
 */
@Service
@RequiredArgsConstructor
public class PayrollMonthlyExportService {

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyTableQueryService tableQueryService;
    private final PayrollBatchScopeValidator batchScope;
    private final PayrollZoneValidator zoneValidator;

    record ExportPlan(List<Column> columns, List<List<Long>> columnItemIds, int grossCol,
            List<Integer> insuranceCols, int deductTotalCol, int taxCol, int netCol) {
    }

    /** 月表 xlsx 导出 (整批导出数据范围闸 SAL-1097; 考勤闸 SAL-1131) */
    @Transactional(readOnly = true)
    public PayrollMonthlyExportView exportExcel(Long groupId, Integer year, Integer month) {
        return exportExcel(groupId, year, month, null, null, null, null);
    }

    /** 月表 xlsx 导出 (支持顶栏关键词 + 表头筛选/排序与列表同口径对齐)。 */
    @Transactional(readOnly = true)
    public PayrollMonthlyExportView exportExcel(Long groupId, Integer year, Integer month,
            String keyword, String colFilters, String sortKey, String sortDir) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(groupId));
        zoneValidator.assertAttendanceGroupInCurrentZone(group.getAttGroupId());
        List<PayrollItemEntity> items = exportItems(group);
        List<PayrollMonthlyEntity> rows = filterExportRows(
                group.getId(), year, month, keyword, colFilters, sortKey, sortDir);
        Map<Long, String> names = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, e -> OaTexts.text(e.empName()), (a, b) -> a));
        Map<Long, String> logins = employeeRefMapper.employeeLoginRows().stream()
                .collect(Collectors.toMap(EmployeeLoginRow::employeeId, e -> OaTexts.text(e.username()), (a, b) -> a));
        Map<Long, AttMonthlyRow> attByRowId = attendanceByRowId(rows);
        requireAttendanceConfirmed(rows, attByRowId, names);
        ExportPlan plan = planOf(items);
        List<Row> exportRows = buildExportRows(rows, names, logins, attByRowId, plan);
        String title = String.format(PayrollMonthlyExportConstants.EXPORT_TITLE_TEMPLATE, year, month,
                OaTexts.text(queryService.attGroupNameOf(group.getId())));
        if (PayrollZoneHolder.confidential()) {
            title = PayrollConfidentialConstants.CONFIDENTIAL_EXPORT_PREFIX + title;
        }
        byte[] bytes = PayrollMonthlyExportXlsxSupport.build(title, plan.columns(), exportRows);
        // shortcut: Base64 内联回包按演示量级 (<500 人), 人数/列数大增时改受控文件下载
        return new PayrollMonthlyExportView(Base64.getEncoder().encodeToString(bytes), rows.size());
    }

    private List<PayrollMonthlyEntity> filterExportRows(Long groupId, Integer year, Integer month,
            String keyword, String colFilters, String sortKey, String sortDir) {
        List<PayrollMonthlyEntity> allRows = monthlyMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                .eq(PayrollMonthlyEntity::getGroupId, groupId)
                .eq(year != null, PayrollMonthlyEntity::getStatYear, year)
                .eq(month != null, PayrollMonthlyEntity::getStatMonth, month)
                .orderByAsc(PayrollMonthlyEntity::getEmployeeId), PayrollMonthlyEntity::getZone));
        batchScope.checkCoversAll(allRows, PayrollMonthlyEntity::getEmployeeId);
        if (!OaTexts.hasText(keyword) && !OaTexts.hasText(colFilters) && !OaTexts.hasText(sortKey)) {
            return allRows;
        }
        List<Long> filteredIds = tableQueryService.filteredMonthlyIds(
                PayrollConstants.KEY_MONTHLIES, groupId, year, month,
                keyword, colFilters, sortKey, sortDir);
        return TableFilterOrderSupport.orderedByIds(
                filteredIds, allRows, PayrollMonthlyEntity::getId);
    }

    private List<Row> buildExportRows(List<PayrollMonthlyEntity> rows, Map<Long, String> names,
            Map<Long, String> logins, Map<Long, AttMonthlyRow> attByRowId, ExportPlan plan) {
        List<Row> exportRows = new ArrayList<>();
        for (PayrollMonthlyEntity row : rows) {
            Row amounts = rowOf(row, amountsOf(row), attByRowId.get(row.getId()), plan);
            exportRows.add(new Row(
                    names.getOrDefault(row.getEmployeeId(), PayrollConstants.EMPLOYEE_DELETED_TEXT),
                    logins.getOrDefault(row.getEmployeeId(), OaConstants.EMPTY),
                    amounts.attendDays(), amounts.amounts()));
        }
        return exportRows;
    }

    static ExportPlan planOf(List<PayrollItemEntity> items) {
        return PayrollMonthlyExportPlanSupport.planOf(items);
    }

    static Row rowOf(PayrollMonthlyEntity monthly, Map<Long, BigDecimal> amounts, AttMonthlyRow att,
            ExportPlan plan) {
        List<BigDecimal> cells = new ArrayList<>();
        for (List<Long> itemIds : plan.columnItemIds()) {
            cells.add(sumAmounts(amounts, itemIds));
        }
        BigDecimal insurance = BigDecimal.ZERO;
        for (int col : plan.insuranceCols()) {
            insurance = insurance.add(cells.get(col));
        }
        // R = 应发工资: V248 起五险一金均参与应发 (引擎 gross 已扣), 加回前列可视收入才与模板一致
        cells.set(plan.grossCol(), nvlMoney(monthly.getGrossAmount()).add(insurance));
        cells.set(plan.deductTotalCol(), insurance);
        cells.set(plan.taxCol(), nvlMoney(monthly.getTaxAmount()));
        cells.set(plan.netCol(), nvlMoney(monthly.getNetAmount()));
        return new Row(null, null, att == null ? null : att.attendDays(), cells);
    }

    static void requireAttendanceConfirmed(List<PayrollMonthlyEntity> rows,
            Map<Long, AttMonthlyRow> attByRowId, Map<Long, String> names) {
        List<String> bad = new ArrayList<>();
        for (PayrollMonthlyEntity row : rows) {
            AttMonthlyRow att = attByRowId.get(row.getId());
            if (att == null || att.confirmStatus() != PayrollMonthlyExportConstants.EXPORT_ATT_CONFIRMED) {
                bad.add(names.getOrDefault(row.getEmployeeId(), PayrollConstants.EMPLOYEE_DELETED_TEXT));
            }
        }
        if (!bad.isEmpty()) throw PayrollErrorCode.MONTHLY_EXPORT_ATT_UNCONFIRMED.of(namesText(bad));
    }

    static String namesText(List<String> names) {
        if (names.size() <= PayrollMonthlyExportConstants.EXPORT_ATT_NAMES_MAX) {
            return String.join(PayrollMonthlyExportConstants.EXPORT_ATT_JOIN, names);
        }
        return String.format(PayrollMonthlyExportConstants.EXPORT_ATT_NAMES_TRUNC,
                String.join(PayrollMonthlyExportConstants.EXPORT_ATT_JOIN,
                        names.subList(0, PayrollMonthlyExportConstants.EXPORT_ATT_NAMES_MAX)),
                names.size());
    }

    private Map<Long, AttMonthlyRow> attendanceByRowId(List<PayrollMonthlyEntity> rows) {
        Map<Integer, List<PayrollMonthlyEntity>> byPeriod = rows.stream()
                .collect(Collectors.groupingBy(r -> r.getStatYear() * 100 + r.getStatMonth()));
        Map<Long, AttMonthlyRow> out = new LinkedHashMap<>();
        for (List<PayrollMonthlyEntity> period : byPeriod.values()) {
            PayrollMonthlyEntity head = period.get(0);
            Map<Long, AttMonthlyRow> byEmp = attendanceRefMapper
                    .monthlyRows(head.getStatYear(), head.getStatMonth()).stream()
                    .collect(Collectors.toMap(AttMonthlyRow::employeeId, a -> a, (a, b) -> a));
            period.stream().filter(r -> byEmp.containsKey(r.getEmployeeId()))
                    .forEach(r -> out.put(r.getId(), byEmp.get(r.getEmployeeId())));
        }
        return out;
    }

    private static Map<Long, BigDecimal> amountsOf(PayrollMonthlyEntity row) {
        return PayrollCalcSupport.readColumns(row.getItemValues()).stream()
                .collect(Collectors.toMap(PayrollCalcSupport.Column::itemId, c -> nvlMoney(c.amount()),
                        (a, b) -> a));
    }

    private List<PayrollItemEntity> exportItems(PayrollGroupEntity group) {
        List<String> itemIds = templateItemIds(group);
        return queryService.allItems().stream()
                .filter(i -> Boolean.TRUE.equals(i.getEnabled()))
                .filter(i -> itemIds.contains(String.valueOf(i.getId())))
                .filter(i -> !carrierOnly(i))
                .toList();
    }

    private static boolean carrierOnly(PayrollItemEntity item) {
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(item.getValueKind());
        boolean fixed = kind == null || kind == PayrollItemValueKindEnum.FIXED_VALUE;
        return fixed && !Boolean.TRUE.equals(item.getIncludeGross())
                && !Boolean.TRUE.equals(item.getTaxable())
                && !Boolean.TRUE.equals(item.getIncludeNet())
                && !Boolean.TRUE.equals(item.getIncludeCost());
    }

    private List<String> templateItemIds(PayrollGroupEntity group) {
        PayrollTemplateEntity template = group.getTemplateId() == null ? null
                : queryService.findTemplateOrNull(group.getTemplateId());
        return template == null ? List.of() : OaJsonb.readStrList(template.getItemIds());
    }

    private static BigDecimal sumAmounts(Map<Long, BigDecimal> amounts, List<Long> itemIds) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Long itemId : itemIds) {
            sum = sum.add(nvlMoney(amounts.get(itemId)));
        }
        return sum;
    }

    private static BigDecimal nvlMoney(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
