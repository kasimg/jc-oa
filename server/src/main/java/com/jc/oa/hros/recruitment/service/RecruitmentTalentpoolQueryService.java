package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateDetailView;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolDetailView;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentTalentpoolEntity;
import com.jc.oa.hros.recruitment.mapper.RecruitmentCandidateMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentTalentpoolMapper;
import com.jc.oa.hros.recruitment.mapping.RecruitmentMapping;
import com.jc.oa.hros.recruitment.util.RecruitmentPositionUtils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人才库读服务 (支持表头筛选、三态排序、交叉分面及组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class RecruitmentTalentpoolQueryService {

    private static final String FROM_SQL = "hros_rec_talentpool tp"
            + " LEFT JOIN hros_rec_candidate c ON c.id = tp.candidate_id AND c.deleted = false";
    private static final String DEFAULT_ORDER_BY = "tp.id DESC";
    private static final String ID_EXPR = "tp.id";

    private final RecruitmentTalentpoolMapper poolMapper;
    private final RecruitmentCandidateMapper candidateMapper;
    private final RecruitmentPositionRefMapper positionRefMapper;
    private final RecruitmentQueryService queryService;
    private final OrgDataScopeService dataScope;
    private final RecruitmentFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 人才库分页 (支持表头筛选、排序及组织数据范围)。 */
    public PageView<RecruitmentTalentpoolView> poolPage(String tag, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.talentpoolsRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_TALENTPOOLS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = RecruitmentPositionUtils.visiblePositionIds(
                dataScope.current(), positionRefMapper.activePositions());
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildPoolPredicates(tag, keyword, visiblePositions, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                toViews(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), poolMapper.selectBatchIds(idPage.rows()),
                        RecruitmentTalentpoolEntity::getId)));
    }

    /** 人才库交叉分面聚合。 */
    public TableFacetResult poolFacets(String tag, String keyword, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.talentpoolsRegistry();
        tableFilterGate.validateFacetCol(RecruitmentConstants.KEY_TALENTPOOLS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_TALENTPOOLS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = RecruitmentPositionUtils.visiblePositionIds(
                dataScope.current(), positionRefMapper.activePositions());
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildPoolPredicates(tag, keyword, visiblePositions, baseParams);
        return tableFilterGate.queryFacets(RecruitmentConstants.KEY_TALENTPOOLS, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    public RecruitmentTalentpoolDetailView poolDetail(Long id) {
        RecruitmentTalentpoolEntity pool = RecruitmentErrorCode.TALENTPOOL_NOT_FOUND
                .require(findPoolOrNull(id));
        RecruitmentCandidateDetailView candidate = queryService.candidateDetail(pool.getCandidateId());
        return new RecruitmentTalentpoolDetailView(
                toViews(List.of(pool)).get(0), candidate.candidate(), candidate.stageLogs());
    }

    public RecruitmentTalentpoolEntity findPoolOrNull(Long id) {
        return id == null ? null : poolMapper.selectById(id);
    }

    public RecruitmentTalentpoolEntity findPoolByCandidateOrNull(Long candidateId) {
        return candidateId == null ? null : poolMapper.selectOne(
                Wrappers.<RecruitmentTalentpoolEntity>lambdaQuery()
                        .eq(RecruitmentTalentpoolEntity::getCandidateId, candidateId)
                        .last(OaConstants.SQL_LIMIT_ONE));
    }

    private static List<String> buildPoolPredicates(String tag, String keyword,
            Set<Long> visiblePositions, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("tp.deleted = false");
        RecruitmentSqlSupport.appendPositionScope(
                "c.position_id", visiblePositions, predicates, params);
        String tagValue = OaTexts.text(OaTexts.trim(tag));
        if (OaTexts.hasText(tagValue)) {
            predicates.add("tp.tags @> CAST(:base_tag AS jsonb)");
            params.put("base_tag", OaJsonb.write(List.of(tagValue)));
        }
        RecruitmentSqlSupport.appendKeywordLike(keyword,
                List.of("c.name", "c.mobile"), predicates, params);
        return predicates;
    }

    private List<RecruitmentTalentpoolView> toViews(List<RecruitmentTalentpoolEntity> entities) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, RecruitmentCandidateEntity> candidates = candidateMap(entities);
        return entities.stream()
                .map(p -> RecruitmentMapping.talentpoolView(p, candidates.get(p.getCandidateId())))
                .toList();
    }

    private Map<Long, RecruitmentCandidateEntity> candidateMap(
            List<RecruitmentTalentpoolEntity> entities) {
        List<Long> ids = entities.stream().map(RecruitmentTalentpoolEntity::getCandidateId)
                .distinct().toList();
        return candidateMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(RecruitmentCandidateEntity::getId, c -> c, (a, b) -> a));
    }
}
