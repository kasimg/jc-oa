package com.jc.oa.hros.approval.service;

import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.dto.ApprovalFormView;
import com.jc.oa.hros.approval.dto.ApprovalHandledRowView;
import com.jc.oa.hros.approval.dto.ApprovalListFilterRequest;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import com.jc.oa.hros.approval.mapping.ApprovalMapping;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批三分页列表与交叉分面读服务: 统一走 {@link TableFilterGate} 与 {@link ApprovalSqlSupport},
 * 确保主列表与分面聚合共享完全一致的审批人/发起人/已处理人隔离谓词。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ApprovalListQueryService {

    private final ApprovalQueryService queryService;
    private final ApprovalStepMapper stepMapper;
    private final ApprovalFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 待我审批分页 (支持表头筛选与三态排序)。 */
    public PageView<ApprovalFormView> todoPage(ApprovalListFilterRequest filter, long page, long size) {
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ApprovalSqlSupport.buildTodoPredicates(
                queryService.currentUserId(), filter, baseParams);
        return formPage(ApprovalConstants.KEY_TODO, filterRegistry.todoRegistry(),
                filter, basePredicates, baseParams, page, size);
    }

    /** 待我审批列交叉分面聚合 (跳过目标列自身条件, 共享审批人可见范围)。 */
    public TableFacetResult todoFacets(ApprovalListFilterRequest filter, String facetCol,
            String facetKw, Integer limit) {
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ApprovalSqlSupport.buildTodoPredicates(
                queryService.currentUserId(), filter, baseParams);
        return formFacets(ApprovalConstants.KEY_TODO, filterRegistry.todoRegistry(),
                filter, facetCol, facetKw, limit, basePredicates, baseParams);
    }

    /** 我发起的分页 (支持表头筛选与三态排序, 仅限本人发起)。 */
    public PageView<ApprovalFormView> minePage(ApprovalListFilterRequest filter, long page, long size) {
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ApprovalSqlSupport.buildMinePredicates(
                queryService.currentUserId(), filter, baseParams);
        return formPage(ApprovalConstants.KEY_MINE, filterRegistry.mineRegistry(),
                filter, basePredicates, baseParams, page, size);
    }

    /** 我发起的列交叉分面聚合 (跳过目标列自身条件, 共享发起人可见范围)。 */
    public TableFacetResult mineFacets(ApprovalListFilterRequest filter, String facetCol,
            String facetKw, Integer limit) {
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ApprovalSqlSupport.buildMinePredicates(
                queryService.currentUserId(), filter, baseParams);
        return formFacets(ApprovalConstants.KEY_MINE, filterRegistry.mineRegistry(),
                filter, facetCol, facetKw, limit, basePredicates, baseParams);
    }

    /** 已处理分页: 我动作过的节点一行一条 (支持表头筛选与三态排序)。 */
    public PageView<ApprovalHandledRowView> handledPage(ApprovalListFilterRequest filter,
            long page, long size) {
        TableFilterRegistry registry = filterRegistry.handledRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ApprovalConstants.KEY_HANDLED, registry,
                filter.colFilters(), filter.sortKey(), filter.sortDir());
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ApprovalSqlSupport.buildHandledPredicates(
                queryService.currentUserId(), filter, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, "s.id", ApprovalSqlSupport.HANDLED_FROM_SQL,
                basePredicates, baseParams, ApprovalSqlSupport.DEFAULT_HANDLED_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<ApprovalStepEntity> steps = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), stepMapper.selectBatchIds(idPage.rows()), ApprovalStepEntity::getId);
        Map<Long, String> names = queryService.userNames();
        Map<Integer, String> custom = queryService.customNames();
        Map<Long, ApprovalFormEntity> forms = queryService.formsById(
                steps.stream().map(ApprovalStepEntity::getFormId).distinct().toList());
        List<ApprovalHandledRowView> rows = steps.stream()
                .map(s -> ApprovalMapping.handledRow(
                        ApprovalMapping.formView(forms.get(s.getFormId()),
                                names.get(forms.get(s.getFormId()).getApplicantUserId()), custom), s))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 已处理列交叉分面聚合 (跳过目标列自身条件, 严格限定本人已动作节点)。 */
    public TableFacetResult handledFacets(ApprovalListFilterRequest filter, String facetCol,
            String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.handledRegistry();
        tableFilterGate.validateFacetCol(ApprovalConstants.KEY_HANDLED, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ApprovalConstants.KEY_HANDLED, registry,
                filter.colFilters(), filter.sortKey(), filter.sortDir());
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = ApprovalSqlSupport.buildHandledPredicates(
                queryService.currentUserId(), filter, baseParams);
        return tableFilterGate.queryFacets(
                ApprovalConstants.KEY_HANDLED, registry, parsed, facetCol, facetKw, limit,
                ApprovalSqlSupport.HANDLED_FROM_SQL, basePredicates, baseParams);
    }

    PageView<ApprovalFormView> formPage(String readKey, TableFilterRegistry registry,
            ApprovalListFilterRequest filter, List<String> basePredicates,
            Map<String, Object> baseParams, long page, long size) {
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                readKey, registry, filter.colFilters(), filter.sortKey(), filter.sortDir());
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, "f.id", ApprovalSqlSupport.FORM_FROM_SQL,
                basePredicates, baseParams, ApprovalSqlSupport.DEFAULT_FORM_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, String> names = queryService.userNames();
        Map<Integer, String> custom = queryService.customNames();
        List<ApprovalFormView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), queryService.formsById(idPage.rows())).stream()
                .map(f -> ApprovalMapping.formView(f, names.get(f.getApplicantUserId()), custom))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    TableFacetResult formFacets(String readKey, TableFilterRegistry registry,
            ApprovalListFilterRequest filter, String facetCol, String facetKw, Integer limit,
            List<String> basePredicates, Map<String, Object> baseParams) {
        tableFilterGate.validateFacetCol(readKey, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                readKey, registry, filter.colFilters(), filter.sortKey(), filter.sortDir());
        return tableFilterGate.queryFacets(readKey, registry, parsed, facetCol, facetKw, limit,
                ApprovalSqlSupport.FORM_FROM_SQL, basePredicates, baseParams);
    }
}
