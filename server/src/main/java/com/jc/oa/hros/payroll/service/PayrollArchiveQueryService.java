package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.dto.PayrollArchiveReadResult;
import com.jc.oa.hros.payroll.dto.PayrollArchiveRowView;
import com.jc.oa.hros.payroll.dto.PayrollSettlementsReadResult;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollSettlementEntity;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSettlementMapper;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪资档案/结算读服务 (刀2 V151)。员工名与入职/转正列走 PayrollEmployeeRefMapper
 * 批查拼列 (红线 D19b); 档案台账 = 一员工一行 (当前生效版本月工资标准口径), 详情 = 版本历史倒序;
 * keyword 员工名模糊, 筛选值非法同「未筛选」(同域读口径)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollArchiveQueryService {

    private final PayrollArchiveMapper archiveMapper;
    private final PayrollSettlementMapper settlementMapper;
    private final PayrollQueryService queryService;
    private final OrgDataScopeService dataScope;
    private final PayrollZoneValidator zoneValidator;

    /** 档案台账分页: keyword 员工名模糊; 员工 id 倒序 (新定薪在前靠 created 语义, 稳定 id 序) */
    public PageView<PayrollArchiveRowView> archivesPage(String keyword, long page, long size) {
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return paginate(List.<PayrollArchiveRowView>of(), page, size, PageView::new);
        }
        List<PayrollEmployeeRefMapper.EmployeeRow> employees = queryService.allEmployeeRows();
        Map<Long, List<PayrollArchiveEntity>> byEmployee = archiveMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                        .orderByDesc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollArchiveEntity::getEmployeeId));
        String kw = OaTexts.text(OaTexts.trim(keyword));
        List<PayrollArchiveRowView> rows = employees.stream()
                .filter(e -> visible == null || visible.contains(e.employeeId()))
                .filter(e -> byEmployee.containsKey(e.employeeId()))
                .filter(e -> kw.isEmpty() || OaTexts.text(e.empName()).contains(kw))
                .map(e -> archiveRow(e, byEmployee.get(e.employeeId())))
                .toList();
        return paginate(rows, page, size, PageView::new);
    }

    /** 单员工档案详情 (员工不存在 SAL-1030; 版本 enableDate 倒序, 逐项目名现查拼列) */
    public PayrollArchiveReadResult.ArchiveDetailView archiveDetail(Long employeeId) {
        PayrollEmployeeRefMapper.EmployeeRow employee = queryService.allEmployeeRows().stream()
                .filter(e -> e.employeeId() == employeeId).findFirst()
                .orElseThrow(() -> PayrollErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId)));
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        zoneValidator.requireDetailScopeVisible(employee.employeeId(), visible);
        List<PayrollArchiveReadResult.VersionRow> versions = archiveMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                                .eq(PayrollArchiveEntity::getEmployeeId, employeeId)
                                .orderByDesc(PayrollArchiveEntity::getEnableDate)
                                .orderByDesc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone))
                .stream().map(this::versionRow).toList();
        zoneValidator.requireBaseDetailVisible(employeeId, versions.isEmpty());
        return PayrollMapping.archiveDetail(employee, versions);
    }

    /** 离职结算分页 (keyword 员工名模糊; id 倒序; 员工已删折「已删除员工」占位) */
    public PayrollSettlementsReadResult.SettlementPageView settlementsPage(String keyword,
            long page, long size) {
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return paginate(List.of(), page, size, PayrollSettlementsReadResult.SettlementPageView::new);
        }
        Map<Long, PayrollEmployeeRefMapper.EmployeeRow> employees = queryService.allEmployeeRows()
                .stream().collect(Collectors.toMap(
                        PayrollEmployeeRefMapper.EmployeeRow::employeeId, e -> e, (a, b) -> a));
        String kw = OaTexts.text(OaTexts.trim(keyword));
        List<PayrollSettlementsReadResult.SettlementRow> rows = settlementMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollSettlementEntity>lambdaQuery()
                        .orderByDesc(PayrollSettlementEntity::getId), PayrollSettlementEntity::getZone))
                .stream()
                .filter(s -> visible == null || visible.contains(s.getEmployeeId()))
                .map(s -> PayrollMapping.settlementRow(s, employees.get(s.getEmployeeId())))
                .filter(r -> kw.isEmpty() || r.employeeName().contains(kw))
                .toList();
        return paginate(rows, page, size, PayrollSettlementsReadResult.SettlementPageView::new);
    }

    /** 版本行装配 (明细项目名现查; 已删项目折「已删除项目」占位) */
    private PayrollArchiveReadResult.VersionRow versionRow(PayrollArchiveEntity version) {
        List<PayrollCalcSupport.ArchiveItem> items = PayrollCalcSupport.readArchiveItems(version.getItemValues());
        List<PayrollArchiveReadResult.ItemRow> itemRows = items.stream()
                .map(i -> new PayrollArchiveReadResult.ItemRow(i.itemId(),
                        queryService.itemNameOrNull(i.itemId()), i.amount()))
                .toList();
        BigDecimal total = PayrollCalcSupport.archiveTotal(items);
        return PayrollMapping.versionRow(version, total, itemRows);
    }

    /** 台账行装配 (取「计薪期间内生效的最新版本」口径: enableDate ≤ 今天取最新, 全部未来版本则取首版) */
    private PayrollArchiveRowView archiveRow(PayrollEmployeeRefMapper.EmployeeRow employee,
            List<PayrollArchiveEntity> versions) {
        LocalDate today = OaTime.today();
        PayrollArchiveEntity current = versions.stream()
                .filter(v -> v.getEnableDate() != null && !v.getEnableDate().isAfter(today))
                .findFirst()
                .orElse(versions.isEmpty() ? null : versions.get(versions.size() - 1));
        BigDecimal total = current == null ? BigDecimal.ZERO
                : PayrollCalcSupport.archiveTotal(PayrollCalcSupport.readArchiveItems(current.getItemValues()));
        return PayrollMapping.archiveRow(employee, total, versions.size(), current);
    }

    /** 内存分页工厂形状 (total/page/size/rows = 域分页视图四件套) */
    private interface PageAssembler<T, V> {
        V build(long total, long page, long size, List<T> rows);
    }

    /** 内存分页 (演示量级全量算行后切页, 同域配置面「快照式契约」口径) */
    private <T, V> V paginate(List<T> rows, long page, long size, PageAssembler<T, V> factory) {
        long pageClamped = PageSupport.clampPage(page);
        long sizeClamped = PageSupport.clampSize(size);
        long total = rows.size();
        int from = (int) Math.min((pageClamped - 1) * sizeClamped, rows.size());
        int to = (int) Math.min(from + sizeClamped, rows.size());
        return factory.build(total, pageClamped, sizeClamped, rows.subList(from, to));
    }

}
