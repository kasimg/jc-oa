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
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateDetailView;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateOptionView;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateView;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelView;
import com.jc.oa.hros.recruitment.dto.RecruitmentFunnelView;
import com.jc.oa.hros.recruitment.dto.RecruitmentStageCountView;
import com.jc.oa.hros.recruitment.dto.RecruitmentStageLogView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentChannelEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentStageLogEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import com.jc.oa.hros.recruitment.mapper.RecruitmentCandidateMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentChannelMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentStageLogMapper;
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
 * 招聘读服务: 渠道列表 / 候选人分页 (含表头筛选/排序/交叉分面) / 详情 / 漏斗计数。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class RecruitmentQueryService {

    private static final String FROM_SQL = "hros_rec_candidate c"
            + " LEFT JOIN hros_rec_channel ch ON ch.id = c.channel_id AND ch.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = c.position_id AND p.deleted = false";
    private static final String DEFAULT_ORDER_BY = "c.apply_date DESC, c.id DESC";
    private static final String ID_EXPR = "c.id";

    private final RecruitmentChannelMapper channelMapper;
    private final RecruitmentCandidateMapper candidateMapper;
    private final RecruitmentStageLogMapper stageLogMapper;
    private final RecruitmentPositionRefMapper positionRefMapper;
    private final OrgDataScopeService dataScope;
    private final RecruitmentFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 渠道全量列表 (非分页) */
    public List<RecruitmentChannelView> channelList() {
        List<RecruitmentChannelEntity> channels = channelMapper.selectList(
                Wrappers.<RecruitmentChannelEntity>lambdaQuery()
                        .orderByAsc(RecruitmentChannelEntity::getSortOrder)
                        .orderByAsc(RecruitmentChannelEntity::getId));
        Map<Long, Long> counts = channelCounts();
        return channels.stream()
                .map(c -> RecruitmentMapping.channelView(c, counts.getOrDefault(c.getId(), 0L)))
                .toList();
    }

    /** 候选人分页 (支持表头筛选、排序及组织数据范围)。 */
    public PageView<RecruitmentCandidateView> candidatePage(Long status, Long channelId,
            Long positionId, String keyword, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        TableFilterRegistry registry = filterRegistry.candidatesRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_CANDIDATES, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildCandidatePredicates(status, channelId, positionId,
                keyword, visiblePositions, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<RecruitmentCandidateEntity> ordered = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), candidateMapper.selectBatchIds(idPage.rows()),
                RecruitmentCandidateEntity::getId);
        Map<Long, String> names = channelNames(ordered.stream()
                .map(RecruitmentCandidateEntity::getChannelId).distinct().toList());
        Map<Long, String> positionNames = positionNames();
        List<RecruitmentCandidateView> rows = ordered.stream()
                .map(c -> RecruitmentMapping.candidateView(c, names.get(c.getChannelId()),
                        c.getPositionId() == null ? null : positionNames.get(c.getPositionId())))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 候选人交叉分面聚合。 */
    public TableFacetResult candidateFacets(Long status, Long channelId, Long positionId,
            String keyword, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.candidatesRegistry();
        tableFilterGate.validateFacetCol(RecruitmentConstants.KEY_CANDIDATES, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                RecruitmentConstants.KEY_CANDIDATES, registry, colFilters, sortKey, sortDir);
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildCandidatePredicates(status, channelId, positionId,
                keyword, visiblePositions, baseParams);
        return tableFilterGate.queryFacets(RecruitmentConstants.KEY_CANDIDATES, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    /** 候选人候选 (全阶段窄投影) */
    public List<RecruitmentCandidateOptionView> candidateOptions() {
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && visiblePositions.isEmpty()) {
            return List.of();
        }
        return candidateMapper.selectList(Wrappers.<RecruitmentCandidateEntity>lambdaQuery()
                        .in(visiblePositions != null, RecruitmentCandidateEntity::getPositionId,
                                visiblePositions)
                        .orderByAsc(RecruitmentCandidateEntity::getId))
                .stream().map(RecruitmentMapping::candidateOptionView).toList();
    }

    /** 候选人详情 = 候选行 + 流转轨迹 */
    public RecruitmentCandidateDetailView candidateDetail(Long id) {
        RecruitmentCandidateEntity candidate = RecruitmentErrorCode.CANDIDATE_NOT_FOUND
                .require(id == null ? null : candidateMapper.selectById(id));
        requirePositionVisible(candidate);
        RecruitmentChannelEntity channel = channelMapper.selectById(candidate.getChannelId());
        List<RecruitmentStageLogView> logs = logsOf(candidate.getId()).stream()
                .map(RecruitmentMapping::stageLogView)
                .toList();
        return new RecruitmentCandidateDetailView(
                RecruitmentMapping.candidateView(candidate,
                        channel == null ? null : channel.getName(),
                        positionName(candidate.getPositionId())),
                logs);
    }

    /** 漏斗计数 */
    public RecruitmentFunnelView funnel() {
        Map<Integer, Long> counts = funnelCounts();
        long recruiting = 0;
        long employed = 0;
        long eliminated = 0;
        long total = 0;
        List<RecruitmentStageCountView> rows = new ArrayList<>();
        for (RecruitmentStageEnum stage : RecruitmentStageEnum.values()) {
            long count = counts.getOrDefault(stage.code(), 0L);
            rows.add(new RecruitmentStageCountView(stage.code(), stage.text(), count));
            total += count;
            if (stage == RecruitmentStageEnum.ONBOARDED) {
                employed += count;
            } else if (stage.terminal()) {
                eliminated += count;
            } else {
                recruiting += count;
            }
        }
        return new RecruitmentFunnelView(rows, recruiting, employed, eliminated, total);
    }

    public RecruitmentChannelEntity findChannelOrNull(Long id) {
        return id == null ? null : channelMapper.selectById(id);
    }

    public RecruitmentCandidateEntity findCandidateOrNull(Long id) {
        return id == null ? null : candidateMapper.selectById(id);
    }

    public long channelCandidateCount(Long channelId) {
        return candidateMapper.selectCount(Wrappers.<RecruitmentCandidateEntity>lambdaQuery()
                .eq(RecruitmentCandidateEntity::getChannelId, channelId));
    }

    public List<RecruitmentStageLogEntity> logsOf(Long candidateId) {
        return stageLogMapper.selectList(Wrappers.<RecruitmentStageLogEntity>lambdaQuery()
                .eq(RecruitmentStageLogEntity::getCandidateId, candidateId)
                .orderByAsc(RecruitmentStageLogEntity::getId));
    }

    private static List<String> buildCandidatePredicates(Long status, Long channelId,
            Long positionId, String keyword, Set<Long> visiblePositions,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("c.deleted = false");
        RecruitmentSqlSupport.appendPositionScope(
                "c.position_id", visiblePositions, predicates, params);
        if (status != null) {
            predicates.add("c.status = :base_status");
            params.put("base_status", status);
        }
        if (channelId != null) {
            predicates.add("c.channel_id = :base_channel_id");
            params.put("base_channel_id", channelId);
        }
        if (positionId != null) {
            predicates.add("c.position_id = :base_position_id");
            params.put("base_position_id", positionId);
        }
        RecruitmentSqlSupport.appendKeywordLike(keyword,
                List.of("c.name", "c.mobile", "c.intent_position"), predicates, params);
        return predicates;
    }

    private Map<Long, Long> channelCounts() {
        return candidateMapper.countByChannel().stream().collect(Collectors.toMap(
                RecruitmentCandidateMapper.ChannelCountRow::channelId,
                RecruitmentCandidateMapper.ChannelCountRow::cnt, (a, b) -> a));
    }

    private Map<Long, String> channelNames(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return channelMapper.selectBatchIds(ids).stream().collect(Collectors.toMap(
                RecruitmentChannelEntity::getId, RecruitmentChannelEntity::getName, (a, b) -> a));
    }

    private String positionName(Long positionId) {
        return positionId == null ? null : positionNames().get(positionId);
    }

    private Map<Long, String> positionNames() {
        return RecruitmentPositionUtils.nameById(positionRefMapper.activePositions());
    }

    private Map<Integer, Long> funnelCounts() {
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions == null) {
            return candidateMapper.countByStatus().stream()
                    .collect(Collectors.toMap(RecruitmentCandidateMapper.StageCountRow::status,
                            RecruitmentCandidateMapper.StageCountRow::cnt, (a, b) -> a));
        }
        if (visiblePositions.isEmpty()) {
            return Map.of();
        }
        return candidateMapper.countByStatusIn(visiblePositions).stream()
                .collect(Collectors.toMap(RecruitmentCandidateMapper.StageCountRow::status,
                        RecruitmentCandidateMapper.StageCountRow::cnt, (a, b) -> a));
    }

    private Set<Long> visiblePositionIds() {
        return RecruitmentPositionUtils.visiblePositionIds(dataScope.current(),
                positionRefMapper.activePositions());
    }

    private void requirePositionVisible(RecruitmentCandidateEntity candidate) {
        Set<Long> visiblePositions = visiblePositionIds();
        if (visiblePositions != null && (candidate.getPositionId() == null
                || !visiblePositions.contains(candidate.getPositionId()))) {
            throw RecruitmentErrorCode.CANDIDATE_NOT_FOUND.of();
        }
    }
}
