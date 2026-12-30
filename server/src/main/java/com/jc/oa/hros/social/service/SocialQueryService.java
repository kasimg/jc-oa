package com.jc.oa.hros.social.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.social.SocialConstants;
import com.jc.oa.hros.social.SocialErrorCode;
import com.jc.oa.hros.social.dto.SocialRecordView;
import com.jc.oa.hros.social.entity.SocialRecordEntity;
import com.jc.oa.hros.social.enums.SocialFundKindEnum;
import com.jc.oa.hros.social.enums.SocialRecordStatusEnum;
import com.jc.oa.hros.social.mapper.SocialEmployeeRefMapper;
import com.jc.oa.hros.social.mapper.SocialRecordMapper;
import com.jc.oa.hros.social.mapping.SocialMapping;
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
 * 社保台账读服务: 缴纳记录分页 (组织数据范围 + 表头筛选/排序/分面 + 传统参数过滤)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SocialQueryService {

    private static final String FROM_SQL = "hros_soc_record sr"
            + " LEFT JOIN hros_employee e ON e.id = sr.employee_id AND e.deleted = false";
    private static final String DEFAULT_ORDER_BY = "sr.stat_year DESC, sr.stat_month DESC, sr.id DESC";
    private static final String ID_EXPR = "sr.id";

    private final SocialRecordMapper recordMapper;
    private final SocialEmployeeRefMapper employeeRefMapper;
    private final OrgDataScopeService dataScope;
    private final SocialFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 缴纳记录分页 (含表头筛选/排序及组织数据范围隔离)。 */
    public PageView<SocialRecordView> recordPage(String rawEmployeeId, String rawStartYm,
            String rawEndYm, String rawKind, String rawStatus, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        Page<SocialRecordEntity> paging = PageSupport.of(page, size);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                SocialConstants.KEY_RECORDS, filterRegistry.registry(),
                colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(rawEmployeeId, rawStartYm, rawEndYm,
                rawKind, rawStatus, keyword, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                filterRegistry.registry(), parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, String> names = employeeNames();
        List<SocialRecordView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), recordMapper.selectBatchIds(idPage.rows()),
                        SocialRecordEntity::getId).stream()
                .map(r -> SocialMapping.recordView(r, names.get(r.getEmployeeId())))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 缴纳记录交叉分面聚合 (共享主列表基础谓词与组织数据范围)。 */
    public TableFacetResult facets(String rawEmployeeId, String rawStartYm, String rawEndYm,
            String rawKind, String rawStatus, String keyword, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        tableFilterGate.validateFacetCol(
                SocialConstants.KEY_RECORDS, filterRegistry.registry(), facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                SocialConstants.KEY_RECORDS, filterRegistry.registry(),
                colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(rawEmployeeId, rawStartYm, rawEndYm,
                rawKind, rawStatus, keyword, visible, baseParams);
        return tableFilterGate.queryFacets(SocialConstants.KEY_RECORDS, filterRegistry.registry(),
                parsed, facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    /** 记录详情 (写端点回显共用; 查无/非数字 SOC-1001) */
    public SocialRecordView recordDetail(Long id) {
        SocialRecordEntity r = SocialErrorCode.RECORD_NOT_FOUND.require(findRecordOrNull(id));
        return SocialMapping.recordView(r, employeeRefMapper.findEmpNameById(r.getEmployeeId()));
    }

    // ==== 实体门面 (写侧守卫共用; 可空语义方法 null = 不存在/已删, 红线 10) ====

    public SocialRecordEntity findRecordOrNull(Long id) {
        return id == null ? null : recordMapper.selectById(id);
    }

    /** 同员工同年月同险种的未删行 (撞档查重单源; 编辑排除自身由调用方 ne 追加) */
    public SocialRecordEntity findSamePeriod(Long employeeId, int statYear, int statMonth,
            int fundKind) {
        return recordMapper.selectOne(periodQuery(employeeId, statYear, statMonth, fundKind)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 员工姓名反查 (可空语义: null = 不存在/已删, 调用方折 SOC-1006) */
    public String employeeNameOrNull(Long employeeId) {
        return employeeId == null ? null : employeeRefMapper.findEmpNameById(employeeId);
    }

    private static List<String> buildBasePredicates(String rawEmployeeId, String rawStartYm,
            String rawEndYm, String rawKind, String rawStatus, String keyword,
            Set<Long> visible, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("sr.deleted = false");
        if (visible != null) {
            predicates.add("sr.employee_id IN (:base_scope_ids)");
            params.put("base_scope_ids", visible);
        }
        addEq(predicates, params, "sr.employee_id", "base_emp_id",
                OrgIdUtils.parseOrNull(rawEmployeeId));
        Integer startYm = ymOrNull(rawStartYm);
        if (startYm != null) {
            predicates.add("(sr.stat_year * 100 + sr.stat_month) >= :base_start_ym");
            params.put("base_start_ym", startYm);
        }
        Integer endYm = ymOrNull(rawEndYm);
        if (endYm != null) {
            predicates.add("(sr.stat_year * 100 + sr.stat_month) <= :base_end_ym");
            params.put("base_end_ym", endYm);
        }
        addEq(predicates, params, "sr.fund_kind", "base_fund_kind", kindFilter(rawKind));
        addEq(predicates, params, "sr.status", "base_status", statusFilter(rawStatus));
        String trimmedKw = OaTexts.trim(keyword);
        if (OaTexts.hasText(trimmedKw)) {
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(
                    trimmedKw.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("LOWER(COALESCE(e.emp_name, '')) LIKE :base_kw ESCAPE '\\'");
        }
        return predicates;
    }

    private static void addEq(List<String> predicates, Map<String, Object> params,
            String col, String key, Object val) {
        if (val != null) {
            predicates.add(col + " = :" + key);
            params.put(key, val);
        }
    }

    private static LambdaQueryWrapper<SocialRecordEntity> periodQuery(Long employeeId, int statYear,
            int statMonth, int fundKind) {
        return Wrappers.<SocialRecordEntity>lambdaQuery()
                .eq(SocialRecordEntity::getEmployeeId, employeeId)
                .eq(SocialRecordEntity::getStatYear, statYear)
                .eq(SocialRecordEntity::getStatMonth, statMonth)
                .eq(SocialRecordEntity::getFundKind, fundKind);
    }

    private static Integer ymOrNull(String raw) {
        String value = OaTexts.text(OaTexts.trim(raw));
        Integer year;
        Integer month;
        int hyphen = value.indexOf('-');
        if (hyphen >= 0) {
            year = intValue(value.substring(0, hyphen));
            month = intValue(value.substring(hyphen + 1));
        } else {
            Long digits = OrgIdUtils.parseOrNull(value);
            boolean inRange = digits != null && digits / 100 >= SocialConstants.STAT_YEAR_MIN
                    && digits / 100 <= SocialConstants.STAT_YEAR_MAX;
            year = inRange ? Math.toIntExact(digits / 100) : null;
            month = inRange ? Math.toIntExact(digits % 100) : null;
        }
        if (year == null || month == null || month < 1 || month > 12
                || year < SocialConstants.STAT_YEAR_MIN || year > SocialConstants.STAT_YEAR_MAX) {
            return null;
        }
        return year * 100 + month;
    }

    private static Integer kindFilter(String raw) {
        Integer code = intValue(raw);
        return code == null || SocialFundKindEnum.ofCode(code) == null ? null : code;
    }

    private static Integer statusFilter(String raw) {
        Integer code = intValue(raw);
        return code == null || SocialRecordStatusEnum.ofCode(code) == null ? null : code;
    }

    private static Integer intValue(String raw) {
        Long parsed = OrgIdUtils.parseOrNull(raw);
        return parsed == null ? null : Math.toIntExact(parsed);
    }

    private Map<Long, String> employeeNames() {
        return employeeRefMapper.activeEmployees().stream().collect(Collectors.toMap(
                SocialEmployeeRefMapper.EmployeeRow::employeeId,
                SocialEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }
}
