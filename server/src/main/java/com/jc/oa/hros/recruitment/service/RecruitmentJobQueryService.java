package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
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
import com.jc.oa.hros.recruitment.dto.RecruitmentJobOptionView;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentJobEntity;
import com.jc.oa.hros.recruitment.mapper.RecruitmentCandidateMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentJobMapper;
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
 * 招聘职位读服务 (支持表头筛选、三态排序、交叉分面及组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class RecruitmentJobQueryService {

    private static final String FROM_SQL = "hros_rec_job j"
            + " LEFT JOIN hros_position p ON p.id = j.position_id AND p.deleted = false"
            + " LEFT JOIN ("
            + "   SELECT position_id, COUNT(*) AS applied_count FROM hros_rec_candidate"
            + "   WHERE deleted = false AND position_id IS NOT NULL GROUP BY position_id"
            + " ) ac ON ac.position_id = j.position_id";
    private static final String DEFAULT_ORDER_BY = "j.id DESC";
    private static final String ID_EXPR = "j.id";

    private final RecruitmentJobMapper jobMapper;
    private final RecruitmentCandidateMapper candidateMapper;
    private final RecruitmentPositionRefMapper positionRefMapper;
    private final OrgDataScopeService dataScope;
    private final RecruitmentFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 职位分页 (支持表头筛选、排序及组织数据范围)。 */
    public PageView<RecruitmentJobView> jobPage(Boolean recruiting, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.jobsRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_JOBS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildJobPredicates(recruiting, keyword,
                visiblePositions, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, String> positionNames = positionNames();
        Map<Long, Long> appliedCounts = appliedCounts();
        List<RecruitmentJobView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), jobMapper.selectBatchIds(idPage.rows()),
                        RecruitmentJobEntity::getId).stream()
                .map(j -> RecruitmentMapping.jobView(j, positionNames.get(j.getPositionId()),
                        appliedCounts.getOrDefault(j.getPositionId(), 0L)))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 职位交叉分面聚合。 */
    public TableFacetResult jobFacets(Boolean recruiting, String keyword, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.jobsRegistry();
        tableFilterGate.validateFacetCol(RecruitmentConstants.KEY_JOBS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_JOBS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildJobPredicates(recruiting, keyword,
                visiblePositions, baseParams);
        return tableFilterGate.queryFacets(RecruitmentConstants.KEY_JOBS, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    public List<RecruitmentJobOptionView> jobOptions() {
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return List.of();
        }
        Map<Long, String> positionNames = positionNames();
        return jobMapper.selectList(Wrappers.<RecruitmentJobEntity>lambdaQuery()
                        .in(visiblePositions != null, RecruitmentJobEntity::getPositionId,
                                visiblePositions)
                        .orderByAsc(RecruitmentJobEntity::getId))
                .stream().map(j -> RecruitmentMapping.jobOptionView(j,
                        positionNames.get(j.getPositionId()))).toList();
    }

    public RecruitmentJobView jobDetail(Long id) {
        RecruitmentJobEntity job = RecruitmentErrorCode.JOB_NOT_FOUND.require(findJobEntityOrNull(id));
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && (job.getPositionId() == null
                || !visiblePositions.contains(job.getPositionId()))) {
            throw RecruitmentErrorCode.JOB_NOT_FOUND.of();
        }
        return RecruitmentMapping.jobView(job, positionName(job.getPositionId()),
                candidateCount(job.getPositionId()));
    }

    public RecruitmentJobEntity findJobEntityOrNull(Long id) {
        return id == null ? null : jobMapper.selectById(id);
    }

    public RecruitmentJobEntity findJobByPositionOrNull(Long positionId) {
        if (positionId == null) {
            return null;
        }
        return jobMapper.selectOne(Wrappers.<RecruitmentJobEntity>lambdaQuery()
                .eq(RecruitmentJobEntity::getPositionId, positionId)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    public RecruitmentPositionRefMapper.PositionRow findPositionOrNull(Long positionId) {
        return positionId == null ? null : positionRefMapper.findPosition(positionId);
    }

    public long candidateCount(Long positionId) {
        return candidateMapper.selectCount(Wrappers.<RecruitmentCandidateEntity>lambdaQuery()
                .eq(RecruitmentCandidateEntity::getPositionId, positionId));
    }

    private static List<String> buildJobPredicates(Boolean recruiting, String keyword,
            Set<Long> visiblePositions, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("j.deleted = false");
        RecruitmentSqlSupport.appendPositionScope(
                "j.position_id", visiblePositions, predicates, params);
        if (recruiting != null) {
            predicates.add("j.recruiting = :base_recruiting");
            params.put("base_recruiting", recruiting);
        }
        RecruitmentSqlSupport.appendKeywordLike(keyword,
                List.of("j.title", "p.name"), predicates, params);
        return predicates;
    }

    private String positionName(Long positionId) {
        return positionNames().get(positionId);
    }

    private Map<Long, String> positionNames() {
        return RecruitmentPositionUtils.nameById(positionRefMapper.activePositions());
    }

    private Set<Long> visiblePositionIds() {
        return RecruitmentPositionUtils.visiblePositionIds(dataScope.current(),
                positionRefMapper.activePositions());
    }

    private Map<Long, Long> appliedCounts() {
        return candidateMapper.countByPosition().stream().collect(Collectors.toMap(
                RecruitmentCandidateMapper.PositionCountRow::positionId,
                RecruitmentCandidateMapper.PositionCountRow::cnt, (a, b) -> a));
    }
}
