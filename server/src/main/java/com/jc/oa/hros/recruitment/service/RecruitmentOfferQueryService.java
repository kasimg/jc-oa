package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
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
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentOfferEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentOfferStatusEnum;
import com.jc.oa.hros.recruitment.mapper.RecruitmentCandidateMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentOfferMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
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
 * Offer 读服务 (支持表头筛选、三态排序、交叉分面及组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class RecruitmentOfferQueryService {

    private static final String FROM_SQL = "hros_rec_offer o"
            + " LEFT JOIN hros_rec_candidate c ON c.id = o.candidate_id AND c.deleted = false";
    private static final String DEFAULT_ORDER_BY = "o.id DESC";
    private static final String ID_EXPR = "o.id";

    private final RecruitmentOfferMapper offerMapper;
    private final RecruitmentCandidateMapper candidateMapper;
    private final RecruitmentPositionRefMapper positionRefMapper;
    private final OrgDataScopeService dataScope;
    private final RecruitmentFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 全局 Offer 分页 (支持表头筛选、排序及组织数据范围)。 */
    public PageView<RecruitmentOfferView> offerPage(Integer status, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.offersRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_OFFERS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildOfferPredicates(status, keyword,
                visiblePositions, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                toViews(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), offerMapper.selectBatchIds(idPage.rows()),
                        RecruitmentOfferEntity::getId)));
    }

    /** Offer 交叉分面聚合。 */
    public TableFacetResult offerFacets(Integer status, String keyword, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.offersRegistry();
        tableFilterGate.validateFacetCol(RecruitmentConstants.KEY_OFFERS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_OFFERS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildOfferPredicates(status, keyword,
                visiblePositions, baseParams);
        return tableFilterGate.queryFacets(RecruitmentConstants.KEY_OFFERS, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    public List<RecruitmentOfferView> candidateOffers(Long candidateId) {
        if (candidateId == null) {
            return List.of();
        }
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && !candidateVisible(candidateId, visiblePositions)) {
            return List.of();
        }
        return toViews(offerMapper.selectList(Wrappers.<RecruitmentOfferEntity>lambdaQuery()
                .eq(RecruitmentOfferEntity::getCandidateId, candidateId)
                .orderByAsc(RecruitmentOfferEntity::getId)));
    }

    public RecruitmentOfferView offerDetail(Long id) {
        RecruitmentOfferEntity offer = RecruitmentErrorCode.OFFER_NOT_FOUND
                .require(findOfferOrNull(id));
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && !candidateVisible(offer.getCandidateId(), visiblePositions)) {
            throw RecruitmentErrorCode.OFFER_NOT_FOUND.of();
        }
        return toViews(List.of(offer)).get(0);
    }

    public RecruitmentOfferEntity findOfferOrNull(Long id) {
        return id == null ? null : offerMapper.selectById(id);
    }

    public long acceptedOfferCount(Long candidateId) {
        return offerMapper.selectCount(Wrappers.<RecruitmentOfferEntity>lambdaQuery()
                .eq(RecruitmentOfferEntity::getCandidateId, candidateId)
                .eq(RecruitmentOfferEntity::getStatus, RecruitmentOfferStatusEnum.ACCEPTED.code()));
    }

    public long activeOfferCount(Long candidateId, Long excludeId) {
        return offerMapper.selectCount(Wrappers.<RecruitmentOfferEntity>lambdaQuery()
                .eq(RecruitmentOfferEntity::getCandidateId, candidateId)
                .in(RecruitmentOfferEntity::getStatus,
                        RecruitmentOfferStatusEnum.PENDING.code(),
                        RecruitmentOfferStatusEnum.SENT.code())
                .ne(excludeId != null, RecruitmentOfferEntity::getId, excludeId));
    }

    private static List<String> buildOfferPredicates(Integer status, String keyword,
            Set<Long> visiblePositions, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("o.deleted = false");
        RecruitmentSqlSupport.appendPositionScope(
                "c.position_id", visiblePositions, predicates, params);
        if (status != null) {
            predicates.add("o.status = :base_status");
            params.put("base_status", status);
        }
        RecruitmentSqlSupport.appendKeywordLike(keyword,
                List.of("c.name", "c.mobile"), predicates, params);
        return predicates;
    }

    private List<RecruitmentOfferView> toViews(List<RecruitmentOfferEntity> entities) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, RecruitmentCandidateEntity> candidates = candidateMap(entities);
        Map<Long, String> positionNames = RecruitmentPositionUtils.nameById(
                positionRefMapper.activePositions());
        return entities.stream()
                .map(o -> {
                    RecruitmentCandidateEntity candidate = candidates.get(o.getCandidateId());
                    Long positionId = candidate == null ? null : candidate.getPositionId();
                    return RecruitmentMapping.offerView(o,
                            candidate == null ? null : candidate.getName(),
                            positionId,
                            positionId == null ? null : positionNames.get(positionId));
                })
                .toList();
    }

    private Map<Long, RecruitmentCandidateEntity> candidateMap(
            List<RecruitmentOfferEntity> entities) {
        List<Long> ids = entities.stream().map(RecruitmentOfferEntity::getCandidateId)
                .distinct().toList();
        return candidateMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(RecruitmentCandidateEntity::getId, c -> c, (a, b) -> a));
    }

    private Set<Long> visiblePositionIds() {
        return RecruitmentPositionUtils.visiblePositionIds(dataScope.current(),
                positionRefMapper.activePositions());
    }

    private boolean candidateVisible(Long candidateId, Set<Long> visiblePositions) {
        RecruitmentCandidateEntity candidate = candidateId == null ? null
                : candidateMapper.selectById(candidateId);
        return candidate != null && candidate.getPositionId() != null
                && visiblePositions.contains(candidate.getPositionId());
    }
}
