package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollReportDeptReadResult;
import com.jc.oa.hros.payroll.dto.PayrollReportMonthlyReadResult;
import com.jc.oa.hros.payroll.dto.PayrollReportStatsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollReportTaxReadResult;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollOrgRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSocialRefMapper;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.TreeMap;

/**
 * 薪酬报表读服务 (刀10): 月度工资汇总 (按薪资配置, 组名取考勤组) / 年度个税 (按员工) / 部门人力成本
 * (按部门) 三张固定台账 + 年度逐月统计 (三图数据源: 薪资概况/薪资趋势/调薪分析)。
 * 全部读月度计薪单现值 (未生成的月整段为 0), 不落报表表; CSV 由控制器侧以
 * CsvUtils.renderCsv 拼 (POST 受控导出照月表形态)。
 */
@Service
@RequiredArgsConstructor
public class PayrollReportReadService {

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollArchiveMapper archiveMapper;
    private final PayrollQueryService queryService;
    private final PayrollOrgRefMapper orgRefMapper;
    private final PayrollSocialRefMapper socialRefMapper;

    /** 月度工资汇总 (组×月): 人数/应发/个税/实发; 组名 = 绑定考勤组名 (V291 合组刀), 缺失折「已删考勤组」 */
    @Transactional(readOnly = true)
    public List<PayrollReportMonthlyReadResult.SummaryRow> monthlySummary(int year, int month) {
        Map<Long, String> groupNames = queryService.allGroupNameRows().stream()
                .collect(Collectors.toMap(PayrollQueryService.GroupNameRow::groupId,
                        PayrollQueryService.GroupNameRow::name, (a, b) -> a));
        Map<Long, List<PayrollMonthlyEntity>> byGroup = monthlies(year, month).stream()
                .collect(Collectors.groupingBy(PayrollMonthlyEntity::getGroupId,
                        LinkedHashMap::new, Collectors.toList()));
        return byGroup.entrySet().stream()
                .map(e -> new PayrollReportMonthlyReadResult.SummaryRow(
                        e.getKey(),
                        groupNames.getOrDefault(e.getKey(), PayrollConstants.GROUP_DELETED_TEXT),
                        e.getValue().size(), totalOf(e.getValue(), MoneyKind.GROSS),
                        totalOf(e.getValue(), MoneyKind.TAX), totalOf(e.getValue(), MoneyKind.NET)))
                .toList();
    }

    /** 年度个税 (按员工×年): 计薪月数 + 应发/个税/实发累计 (全部已生成月度单口径) */
    @Transactional(readOnly = true)
    public List<PayrollReportTaxReadResult.TaxRow> taxYear(int year) {
        Map<Long, List<PayrollMonthlyEntity>> byEmployee = monthlies(year, 0).stream()
                .collect(Collectors.groupingBy(PayrollMonthlyEntity::getEmployeeId,
                        LinkedHashMap::new, Collectors.toList()));
        return byEmployee.entrySet().stream()
                .map(e -> new PayrollReportTaxReadResult.TaxRow(
                        e.getKey(), employeeNameOf(e.getKey()),
                        e.getValue().size(), totalOf(e.getValue(), MoneyKind.GROSS),
                        totalOf(e.getValue(), MoneyKind.TAX), totalOf(e.getValue(), MoneyKind.NET)))
                .toList();
    }

    /** 部门人力成本 (部门×月): 员工部门归属现查, 无部门折「未分配部门」/ 已删折「已删部门」;
     *  社保单位成本 = 当月 hros_soc_record 单位部分按部门聚合 (V227 台账, 联动+手录都算事实) */
    @Transactional(readOnly = true)
    public List<PayrollReportDeptReadResult.CostRow> deptCost(int year, int month) {
        Map<Long, Long> deptOfEmployee = queryService.allEmployeeRows().stream()
                .filter(r -> r.departmentId() != null)
                .collect(Collectors.toMap(PayrollEmployeeRefMapper.EmployeeRow::employeeId,
                        PayrollEmployeeRefMapper.EmployeeRow::departmentId, (a, b) -> a));
        Map<Long, String> deptNames = orgRefMapper.allDepartments().stream()
                .collect(Collectors.toMap(PayrollOrgRefMapper.DepartmentRow::departmentId,
                        PayrollOrgRefMapper.DepartmentRow::departmentName, (a, b) -> a));
        Map<Long, List<PayrollMonthlyEntity>> byDept = new LinkedHashMap<>();
        for (PayrollMonthlyEntity row : monthlies(year, month)) {
            Long deptId = deptOfEmployee.get(row.getEmployeeId());
            byDept.computeIfAbsent(deptId == null ? 0L : deptId, k -> new ArrayList<>()).add(row);
        }
        Map<Long, BigDecimal> socialByDept = new LinkedHashMap<>();
        if (!PayrollZoneHolder.isBase()) {
            for (PayrollSocialRefMapper.SocialCompanyRow r : socialRefMapper.companyAmounts(year, month)) {
                Long deptId = deptOfEmployee.get(r.employeeId());
                socialByDept.merge(deptId == null ? 0L : deptId, r.companyAmount(), BigDecimal::add);
            }
        }
        return byDept.entrySet().stream()
                .map(e -> new PayrollReportDeptReadResult.CostRow(
                        e.getKey(), deptNameOf(deptNames, e.getKey()),
                        e.getValue().size(), totalOf(e.getValue(), MoneyKind.GROSS),
                        socialByDept.getOrDefault(e.getKey(), BigDecimal.ZERO)))
                .toList();
    }

    /** 年度逐月统计 (三图数据源): 计薪人数 + 应发/实发合计 + 调薪次数 (档案生效月计数) */
    @Transactional(readOnly = true)
    public List<PayrollReportStatsReadResult.MonthStatRow> stats(int year) {
        Map<Integer, List<PayrollMonthlyEntity>> byMonth = monthlies(year, 0).stream()
                .collect(Collectors.groupingBy(PayrollMonthlyEntity::getStatMonth,
                        TreeMap::new, Collectors.toList()));
        Map<Integer, Long> adjustByMonth = archiveMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                                .apply(PayrollConstants.ARCHIVE_YEAR_FILTER, year), PayrollArchiveEntity::getZone))
                .stream()
                .collect(Collectors.groupingBy(a -> a.getEnableDate().getMonthValue(),
                        TreeMap::new, Collectors.counting()));
        List<PayrollReportStatsReadResult.MonthStatRow> rows = new ArrayList<>();
        for (int month = 1; month <= 12; month++) {
            List<PayrollMonthlyEntity> at = byMonth.get(month);
            rows.add(new PayrollReportStatsReadResult.MonthStatRow(month,
                    at == null ? 0 : at.size(),
                    at == null ? BigDecimal.ZERO : totalOf(at, MoneyKind.GROSS),
                    at == null ? BigDecimal.ZERO : totalOf(at, MoneyKind.NET),
                    adjustByMonth.getOrDefault(month, 0L)));
        }
        return rows;
    }

    // ==== 小件 ====

    private enum MoneyKind { GROSS, TAX, NET }

    private List<PayrollMonthlyEntity> monthlies(int year, int month) {
        return monthlyMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                .eq(PayrollMonthlyEntity::getStatYear, year)
                .eq(month > 0, PayrollMonthlyEntity::getStatMonth, month)
                .ge(PayrollMonthlyEntity::getStatus, PayrollMonthlyStatusEnum.PENDING.code()),
                PayrollMonthlyEntity::getZone));
    }

    private BigDecimal totalOf(List<PayrollMonthlyEntity> rows, MoneyKind kind) {
        return rows.stream()
                .map(r -> switch (kind) {
                    case GROSS -> r.getGrossAmount();
                    case TAX -> r.getTaxAmount();
                    case NET -> r.getNetAmount();
                })
                .map(v -> v == null ? BigDecimal.ZERO : v)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String employeeNameOf(Long employeeId) {
        return queryService.allEmployeeRows().stream()
                .filter(r -> r.employeeId() == employeeId)
                .map(r -> OaTexts.text(r.empName()))
                .findFirst()
                .orElse(PayrollConstants.EMPLOYEE_DELETED_TEXT);
    }

    private String deptNameOf(Map<Long, String> deptNames, Long deptId) {
        if (deptId == null || deptId == 0L) {
            return PayrollConstants.DEPT_UNASSIGNED_TEXT;
        }
        return deptNames.getOrDefault(deptId, PayrollConstants.DEPT_DELETED_TEXT);
    }

}
