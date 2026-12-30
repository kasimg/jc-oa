package com.jc.oa.hros.adminass.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.adminass.AdminAssetConstants;
import com.jc.oa.hros.adminass.AdminAssetErrorCode;
import com.jc.oa.hros.adminass.dto.AdminAssetView;
import com.jc.oa.hros.adminass.entity.AdminAssetEntity;
import com.jc.oa.hros.adminass.enums.AdminAssetCategoryEnum;
import com.jc.oa.hros.adminass.enums.AdminAssetStatusEnum;
import com.jc.oa.hros.adminass.mapper.AdminAssetEmployeeRefMapper;
import com.jc.oa.hros.adminass.mapper.AdminAssetMapper;
import com.jc.oa.hros.adminass.mapping.AdminAssetMapping;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 行政台账读服务: 资产分页 (组织数据范围 + 表头筛选/排序/分面 + 传统参数过滤)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AdminAssetQueryService {

    private static final String FROM_SQL = "hros_adm_asset aa"
            + " LEFT JOIN hros_employee e ON e.id = aa.holder_employee_id AND e.deleted = false";
    private static final String DEFAULT_ORDER_BY = "aa.id DESC";
    private static final String ID_EXPR = "aa.id";

    private final AdminAssetMapper assetMapper;
    private final AdminAssetEmployeeRefMapper employeeRefMapper;
    private final OrgDataScopeService dataScope;
    private final AdminAssetFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 资产分页 (含表头筛选/排序及组织数据范围隔离)。 */
    public PageView<AdminAssetView> assetPage(String rawCategory, String rawStatus,
            String rawKeyword, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        Page<AdminAssetEntity> paging = PageSupport.of(page, size);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AdminAssetConstants.KEY_ASSETS, filterRegistry.registry(),
                colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(rawCategory, rawStatus, rawKeyword,
                visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                filterRegistry.registry(), parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, String> names = employeeNames();
        List<AdminAssetView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), assetMapper.selectBatchIds(idPage.rows()),
                        AdminAssetEntity::getId).stream()
                .map(a -> AdminAssetMapping.assetView(a, names.get(a.getHolderEmployeeId())))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 资产交叉分面聚合 (共享主列表基础谓词与组织数据范围)。 */
    public TableFacetResult facets(String rawCategory, String rawStatus, String rawKeyword,
            String colFilters, String sortKey, String sortDir, String facetCol, String facetKw,
            Integer limit) {
        tableFilterGate.validateFacetCol(
                AdminAssetConstants.KEY_ASSETS, filterRegistry.registry(), facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AdminAssetConstants.KEY_ASSETS, filterRegistry.registry(),
                colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(rawCategory, rawStatus, rawKeyword,
                visible, baseParams);
        return tableFilterGate.queryFacets(AdminAssetConstants.KEY_ASSETS,
                filterRegistry.registry(), parsed, facetCol, facetKw, limit,
                FROM_SQL, basePredicates, baseParams);
    }

    /** 资产详情 (写端点回显共用; 查无/非数字 ADM-1001) */
    public AdminAssetView assetDetail(Long id) {
        AdminAssetEntity a = AdminAssetErrorCode.ASSET_NOT_FOUND.require(findAssetOrNull(id));
        return AdminAssetMapping.assetView(a, employeeNameOrNull(a.getHolderEmployeeId()));
    }

    // ==== 实体门面 (写侧守卫共用; 可空语义方法 null = 不存在/已删, 红线 10) ====

    public AdminAssetEntity findAssetOrNull(Long id) {
        return id == null ? null : assetMapper.selectById(id);
    }

    /** 编号未删行 (撞号查重单源; 编辑排除自身由调用方比对 id) */
    public AdminAssetEntity findByNo(String assetNo) {
        return assetMapper.selectOne(Wrappers.<AdminAssetEntity>lambdaQuery()
                .eq(AdminAssetEntity::getAssetNo, assetNo)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 员工姓名反查 (可空语义: null = 不存在/已删, 调用方折 ADM-1004) */
    public String employeeNameOrNull(Long employeeId) {
        return employeeId == null ? null : employeeRefMapper.findEmpNameById(employeeId);
    }

    private static List<String> buildBasePredicates(String rawCategory, String rawStatus,
            String rawKeyword, Set<Long> visible, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("aa.deleted = false");
        if (visible != null) {
            predicates.add("aa.holder_employee_id IN (:base_scope_ids)");
            params.put("base_scope_ids", visible);
        }
        Integer category = categoryFilter(rawCategory);
        if (category != null) {
            predicates.add("aa.category = :base_category");
            params.put("base_category", category);
        }
        Integer status = statusFilter(rawStatus);
        if (status != null) {
            predicates.add("aa.status = :base_status");
            params.put("base_status", status);
        }
        String keyword = OaTexts.trim(rawKeyword);
        if (OaTexts.hasText(keyword)) {
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(
                    keyword.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(COALESCE(aa.asset_no, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(aa.asset_name, '')) LIKE :base_kw ESCAPE '\\')");
        }
        return predicates;
    }

    private static Integer categoryFilter(String raw) {
        Integer parsed = intValueOrNull(OrgIdUtils.parseOrNull(raw));
        return parsed == null || AdminAssetCategoryEnum.ofCode(parsed) == null ? null : parsed;
    }

    private static Integer statusFilter(String raw) {
        Integer parsed = intValueOrNull(OrgIdUtils.parseOrNull(raw));
        return parsed == null || AdminAssetStatusEnum.ofCode(parsed) == null ? null : parsed;
    }

    private static Integer intValueOrNull(Long code) {
        if (code == null || code < Integer.MIN_VALUE || code > Integer.MAX_VALUE) {
            return null;
        }
        return code.intValue();
    }

    private Map<Long, String> employeeNames() {
        return employeeRefMapper.activeEmployees().stream().collect(Collectors.toMap(
                AdminAssetEmployeeRefMapper.EmployeeRow::employeeId,
                AdminAssetEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }
}
