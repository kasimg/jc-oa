package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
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
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentInterviewEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewStatusEnum;
import com.jc.oa.hros.recruitment.mapper.RecruitmentCandidateMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentInterviewMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
import com.jc.oa.hros.recruitment.mapping.RecruitmentMapping;
import com.jc.oa.hros.recruitment.util.RecruitmentPositionUtils;
import java.time.LocalDateTime;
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
 * 面试安排读服务 (支持表头筛选、三态排序、交叉分面及组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class RecruitmentInterviewQueryService {

    private static final String FROM_SQL = "hros_rec_interview i"
            + " LEFT JOIN hros_rec_candidate c ON c.id = i.candidate_id AND c.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = c.position_id AND p.deleted = false";
    private static final String DEFAULT_ORDER_BY = "i.interview_at ASC, i.id ASC";
    private static final String ID_EXPR = "i.id";

    private final RecruitmentInterviewMapper interviewMapper;
    private final RecruitmentCandidateMapper candidateMapper;
    private final RecruitmentPositionRefMapper positionRefMapper;
    private final OrgDataScopeService dataScope;
    private final RecruitmentFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    public List<RecruitmentInterviewView> candidateInterviews(Long candidateId) {
        if (candidateId == null) {
            return List.of();
        }
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && !candidateVisible(candidateId, visiblePositions)) {
            return List.of();
        }
        List<RecruitmentInterviewEntity> rows = interviewMapper.selectList(
                Wrappers.<RecruitmentInterviewEntity>lambdaQuery()
                        .eq(RecruitmentInterviewEntity::getCandidateId, candidateId)
                        .orderByAsc(RecruitmentInterviewEntity::getInterviewAt)
                        .orderByAsc(RecruitmentInterviewEntity::getId));
        return toViews(rows);
    }

    /** 全局面试分页 (支持表头筛选、排序及组织数据范围)。 */
    public PageView<RecruitmentInterviewView> interviewPage(String scope, Integer status,
            String keyword, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        TableFilterRegistry registry = filterRegistry.interviewsRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_INTERVIEWS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildInterviewPredicates(scope, status, keyword,
                visiblePositions, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                toViews(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), interviewMapper.selectBatchIds(idPage.rows()),
                        RecruitmentInterviewEntity::getId)));
    }

    /** 面试安排交叉分面聚合。 */
    public TableFacetResult interviewFacets(String scope, Integer status, String keyword,
            String colFilters, String sortKey, String sortDir, String facetCol, String facetKw,
            Integer limit) {
        TableFilterRegistry registry = filterRegistry.interviewsRegistry();
        tableFilterGate.validateFacetCol(RecruitmentConstants.KEY_INTERVIEWS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_INTERVIEWS, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildInterviewPredicates(scope, status, keyword,
                visiblePositions, baseParams);
        return tableFilterGate.queryFacets(RecruitmentConstants.KEY_INTERVIEWS, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    public RecruitmentInterviewEntity findInterviewOrNull(Long id) {
        return id == null ? null : interviewMapper.selectById(id);
    }

    public RecruitmentInterviewView interviewDetail(Long id) {
        RecruitmentInterviewEntity interview = RecruitmentErrorCode.INTERVIEW_NOT_FOUND
                .require(findInterviewOrNull(id));
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && !candidateVisible(interview.getCandidateId(),
                visiblePositions)) {
            throw RecruitmentErrorCode.INTERVIEW_NOT_FOUND.of();
        }
        return toViews(List.of(interview)).get(0);
    }

    public long doneInterviewCount(Long candidateId) {
        return interviewMapper.selectCount(Wrappers.<RecruitmentInterviewEntity>lambdaQuery()
                .eq(RecruitmentInterviewEntity::getCandidateId, candidateId)
                .eq(RecruitmentInterviewEntity::getStatus, RecruitmentInterviewStatusEnum.DONE.code()));
    }

    private static List<String> buildInterviewPredicates(String scope, Integer status,
            String keyword, Set<Long> visiblePositions, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("i.deleted = false");
        RecruitmentSqlSupport.appendPositionScope(
                "c.position_id", visiblePositions, predicates, params);
        String view = normalizeScope(scope);
        LocalDateTime dayStart = OaTime.today().atStartOfDay();
        if (RecruitmentConstants.INTERVIEW_SCOPE_TODAY.equals(view)) {
            predicates.add("i.interview_at >= :base_day_start AND i.interview_at < :base_day_end");
            params.put("base_day_start", dayStart);
            params.put("base_day_end", dayStart.plusDays(1));
        } else if (RecruitmentConstants.INTERVIEW_SCOPE_UPCOMING.equals(view)) {
            predicates.add("i.interview_at >= :base_now");
            params.put("base_now", OaTime.now());
        }
        if (status != null) {
            predicates.add("i.status = :base_status");
            params.put("base_status", status);
        }
        RecruitmentSqlSupport.appendKeywordLike(keyword,
                List.of("c.name", "p.name", "i.place"), predicates, params);
        return predicates;
    }

    private List<RecruitmentInterviewView> toViews(List<RecruitmentInterviewEntity> entities) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<Long, RecruitmentCandidateEntity> candidates = candidateMap(entities);
        Map<Long, String> positionNames = positionNames();
        return entities.stream()
                .map(i -> {
                    RecruitmentCandidateEntity candidate = candidates.get(i.getCandidateId());
                    Long positionId = candidate == null ? null : candidate.getPositionId();
                    return RecruitmentMapping.interviewView(i,
                            candidate == null ? null : candidate.getName(),
                            positionId,
                            positionId == null ? null : positionNames.get(positionId));
                })
                .toList();
    }

    private Map<Long, RecruitmentCandidateEntity> candidateMap(
            List<RecruitmentInterviewEntity> entities) {
        List<Long> ids = entities.stream().map(RecruitmentInterviewEntity::getCandidateId)
                .distinct().toList();
        return candidateMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(RecruitmentCandidateEntity::getId, c -> c, (a, b) -> a));
    }

    private Map<Long, String> positionNames() {
        return RecruitmentPositionUtils.nameById(positionRefMapper.activePositions());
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

    private static String normalizeScope(String raw) {
        String value = OaTexts.text(OaTexts.trim(raw));
        if (RecruitmentConstants.INTERVIEW_SCOPE_TODAY.equals(value)
                || RecruitmentConstants.INTERVIEW_SCOPE_ALL.equals(value)) {
            return value;
        }
        return RecruitmentConstants.INTERVIEW_SCOPE_UPCOMING;
    }
}
