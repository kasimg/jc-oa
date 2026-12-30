package com.jc.oa.hros.contract.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.contract.ContractConstants;
import com.jc.oa.hros.contract.ContractErrorCode;
import com.jc.oa.hros.contract.ContractProps;
import com.jc.oa.hros.contract.dto.ContractCompanyView;
import com.jc.oa.hros.contract.dto.ContractRowView;
import com.jc.oa.hros.contract.dto.ContractStatsView;
import com.jc.oa.hros.contract.dto.ContractTypeView;
import com.jc.oa.hros.contract.entity.ContractCompanyEntity;
import com.jc.oa.hros.contract.entity.ContractTypeEntity;
import com.jc.oa.hros.contract.entity.EmpContractEntity;
import com.jc.oa.hros.contract.enums.EmpContractStatusEnum;
import com.jc.oa.hros.contract.mapper.ContractCompanyMapper;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.NameRow;
import com.jc.oa.hros.contract.mapper.ContractTypeMapper;
import com.jc.oa.hros.contract.mapper.EmpContractMapper;
import com.jc.oa.hros.contract.mapping.ContractMapping;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 合同管理族读服务: 类型字典 / 签约主体 / 已签台账 / 签订记录 / 概况五计数。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelContractQueryService {

    private final EmpContractMapper contractMapper;
    private final ContractTypeMapper typeMapper;
    private final ContractCompanyMapper companyMapper;
    private final ContractEmployeeRefMapper refMapper;
    private final OrgDataScopeService dataScope;
    private final ContractProps contractProps;
    private final PersonnelContractRosterQueryService rosterQueryService;
    private final ContractFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    public List<ContractTypeView> types(boolean usedOnly) {
        LambdaQueryWrapper<ContractTypeEntity> q = Wrappers.<ContractTypeEntity>lambdaQuery()
                .eq(usedOnly, ContractTypeEntity::getIsUsed, true)
                .orderByAsc(ContractTypeEntity::getOrderNo)
                .orderByAsc(ContractTypeEntity::getId);
        return typeMapper.selectList(q).stream().map(ContractMapping::typeView).toList();
    }

    public List<ContractCompanyView> companies() {
        return companyMapper.selectList(Wrappers.<ContractCompanyEntity>lambdaQuery()
                        .orderByAsc(ContractCompanyEntity::getId))
                .stream().map(ContractMapping::companyView).toList();
    }

    /** 已签台账分页 (未结束合同 0/2/3)。 */
    public PageView<ContractRowView> signedPage(String keyword, String typeId, String companyId,
            String rawStatus, String expiring, String employeeId,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        return contractPage(ContractConstants.KEY_SIGNED, true, keyword, typeId, companyId,
                rawStatus, expiring, employeeId, colFilters, sortKey, sortDir, page, size);
    }

    /** 已签台账交叉分面。 */
    public TableFacetResult signedFacets(String keyword, String typeId, String companyId,
            String rawStatus, String expiring, String employeeId, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        return contractFacets(ContractConstants.KEY_SIGNED, true, keyword, typeId, companyId,
                rawStatus, expiring, employeeId, colFilters, sortKey, sortDir,
                facetCol, facetKw, limit);
    }

    /** 签订记录分页 (全状态历史; 门面无表头参兼容重载)。 */
    public PageView<ContractRowView> recordPage(String keyword, String typeId, String companyId,
            String rawStatus, String expiring, String employeeId, long page, long size) {
        return recordPage(keyword, typeId, companyId, rawStatus, expiring, employeeId,
                null, null, null, page, size);
    }

    /** 签订记录分页 (全状态历史)。 */
    public PageView<ContractRowView> recordPage(String keyword, String typeId, String companyId,
            String rawStatus, String expiring, String employeeId,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        return contractPage(ContractConstants.KEY_RECORDS, false, keyword, typeId, companyId,
                rawStatus, expiring, employeeId, colFilters, sortKey, sortDir, page, size);
    }

    /** 签订记录交叉分面。 */
    public TableFacetResult recordFacets(String keyword, String typeId, String companyId,
            String rawStatus, String expiring, String employeeId, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        return contractFacets(ContractConstants.KEY_RECORDS, false, keyword, typeId, companyId,
                rawStatus, expiring, employeeId, colFilters, sortKey, sortDir,
                facetCol, facetKw, limit);
    }

    /** 概况五计数 (与台账/未签/待解除同账号数据范围)。 */
    public ContractStatsView stats() {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new ContractStatsView(0, 0, 0, 0, 0);
        }
        LocalDate today = OaTime.today();
        long expiring = contractMapper.selectCount(openWindow(visible, today, today.plusDays(
                contractProps.expiringSoonDays())));
        long unrenew = contractMapper.selectCount(scoped(visible)
                .in(EmpContractEntity::getStatus, EmpContractStatusEnum.ACTIVE.code(),
                        EmpContractStatusEnum.NOT_STARTED.code())
                .isNotNull(EmpContractEntity::getEndDate)
                .lt(EmpContractEntity::getEndDate, today));
        long unsign = rosterQueryService.notSignedCount(visible);
        long sign = contractMapper.selectCount(scoped(visible)
                .isNotNull(EmpContractEntity::getSignDate)
                .ge(EmpContractEntity::getSignDate, today.withDayOfMonth(1))
                .le(EmpContractEntity::getSignDate, today));
        return new ContractStatsView(expiring, unsign, unrenew,
                rosterQueryService.abnormalCount(visible), sign);
    }

    public ContractRowView row(Long id) {
        EmpContractEntity c = ContractErrorCode.CONTRACT_NOT_FOUND.require(findOrNull(id));
        return toRow(c);
    }

    public EmpContractEntity findOrNull(Long id) {
        return id == null ? null : contractMapper.selectById(id);
    }

    private PageView<ContractRowView> contractPage(String readKey, boolean onlyOpen,
            String keyword, String typeId, String companyId, String rawStatus, String expiring,
            String employeeId, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        Page<EmpContractEntity> paging = PageSupport.of(page, size);
        TableFilterRegistry registry = filterRegistry.ledgerRegistry(!onlyOpen);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                readKey, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ContractSqlSupport.buildBasePredicates(onlyOpen, keyword,
                typeId, companyId, rawStatus, expiring, employeeId,
                contractProps.expiringSoonDays(), visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed,
                ContractSqlSupport.ID_EXPR, ContractSqlSupport.FROM_SQL,
                basePredicates, baseParams, ContractSqlSupport.DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                toRows(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), contractMapper.selectBatchIds(idPage.rows()),
                        EmpContractEntity::getId)));
    }

    private TableFacetResult contractFacets(String readKey, boolean onlyOpen, String keyword,
            String typeId, String companyId, String rawStatus, String expiring, String employeeId,
            String colFilters, String sortKey, String sortDir, String facetCol, String facetKw,
            Integer limit) {
        TableFilterRegistry registry = filterRegistry.ledgerRegistry(!onlyOpen);
        tableFilterGate.validateFacetCol(readKey, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                readKey, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ContractSqlSupport.buildBasePredicates(onlyOpen, keyword,
                typeId, companyId, rawStatus, expiring, employeeId,
                contractProps.expiringSoonDays(), visible, baseParams);
        return tableFilterGate.queryFacets(readKey, registry, parsed, facetCol, facetKw, limit,
                ContractSqlSupport.FROM_SQL, basePredicates, baseParams);
    }

    private List<ContractRowView> toRows(List<EmpContractEntity> records) {
        if (records.isEmpty()) {
            return List.of();
        }
        Map<Long, EmployeeRow> employees = refMapper.employeesByIds(
                        records.stream().map(EmpContractEntity::getEmployeeId).distinct().toList())
                .stream().collect(Collectors.toMap(EmployeeRow::id, Function.identity()));
        Map<Long, String> depts = nameMap(refMapper.departments());
        Map<Long, String> positions = nameMap(refMapper.positions());
        Map<Long, String> types = typeMapper.selectList(null).stream()
                .collect(Collectors.toMap(ContractTypeEntity::getId, ContractTypeEntity::getTitle));
        Map<Long, String> companies = companyMapper.selectList(null).stream()
                .collect(Collectors.toMap(ContractCompanyEntity::getId, ContractCompanyEntity::getName));
        LocalDate today = OaTime.today();
        List<ContractRowView> out = new ArrayList<>();
        for (EmpContractEntity c : records) {
            EmployeeRow employee = employees.get(c.getEmployeeId());
            out.add(ContractMapping.contractRow(c, employee,
                    employee == null ? null : depts.get(employee.departmentId()),
                    employee == null ? null : positions.get(employee.positionId()),
                    types.get(c.getContractTypeId()), companies.get(c.getContractCompanyId()),
                    today, contractProps.expiringSoonDays()));
        }
        return out;
    }

    private ContractRowView toRow(EmpContractEntity c) {
        return toRows(List.of(c)).get(0);
    }

    private static Map<Long, String> nameMap(List<NameRow> rows) {
        return rows.stream().collect(Collectors.toMap(NameRow::id, NameRow::name));
    }

    private static LambdaQueryWrapper<EmpContractEntity> scoped(Set<Long> visible) {
        return Wrappers.<EmpContractEntity>lambdaQuery()
                .in(visible != null, EmpContractEntity::getEmployeeId, visible);
    }

    private static LambdaQueryWrapper<EmpContractEntity> openWindow(Set<Long> visible, LocalDate from,
            LocalDate to) {
        return scoped(visible)
                .in(EmpContractEntity::getStatus, EmpContractStatusEnum.ACTIVE.code(),
                        EmpContractStatusEnum.NOT_STARTED.code())
                .isNotNull(EmpContractEntity::getEndDate)
                .ge(EmpContractEntity::getEndDate, from)
                .lt(EmpContractEntity::getEndDate, to.plusDays(1L));
    }
}
