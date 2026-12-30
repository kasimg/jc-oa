package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLineEntity;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLogEntity;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementLineMapper;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementLogMapper;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.MountedDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleDetailView;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleHeaderView;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleLineView;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleLogView;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleMountedDetailView;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleOptionsView;
import com.jc.oa.baseoperating.service.BaseOperatingInternalSettleAccessValidator.ReadScope;
import com.jc.oa.baseoperating.service.BaseOperatingInternalSettleSupport.DetailKey;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地内部结算月单、明细与更正留痕只读服务。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingInternalSettleQueryService {

    private record ProjectBaseKey(long projectId, long baseId) {
    }

    private final BaseOperatingInternalSettleValidator validator;
    private final BaseOperatingInternalSettleAccessValidator accessValidator;
    private final BaseOperatingInternalSettleSupport settleSupport;
    private final BaseInternalSettlementMapper settlementMapper;
    private final BaseInternalSettlementLineMapper lineMapper;
    private final BaseInternalSettlementLogMapper logMapper;
    private final BaseOperatingTaskRefMapper taskRefMapper;

    /** 内部结算月单列表（支持按基地或项目、月份、状态、关键字筛选） */
    public List<InternalSettleHeaderView> list(Long baseId, String projectCode, String ym,
            String status, String kw) {
        ReadScope scope = accessValidator.resolveReadScope(baseId, projectCode);
        YearMonth parsedYm = OaTexts.hasText(ym) ? validator.parseMonthOrCurrent(ym) : null;
        String ymFilter = parsedYm == null ? null : parsedYm.toString();
        String kwNorm = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        String statusFilter = OaTexts.trim(status);

        List<MountedDetailRow> mounted = settleSupport.loadScopedMounted(
                scope.projectId(), scope.allowedBaseIds());
        Map<ProjectBaseKey, List<MountedDetailRow>> mountedByCombo = groupByCombo(mounted);
        List<BaseInternalSettlementEntity> headers = loadScopedHeaders(scope, ymFilter);
        Map<Long, ProjectRow> projectCache = new LinkedHashMap<>();

        List<InternalSettleHeaderView> out = new ArrayList<>();
        Set<ProjectBaseKey> seenInMonth = new LinkedHashSet<>();
        for (BaseInternalSettlementEntity header : headers) {
            ProjectBaseKey key = new ProjectBaseKey(header.getProjectId(), header.getBaseId());
            seenInMonth.add(key);
            int mountedCount = mountedByCombo.getOrDefault(key, List.of()).size();
            boolean canEdit = canEditCombo(projectCache, header.getProjectId(), header.getBaseId());
            InternalSettleHeaderView view = BaseOperatingInternalSettleMapping.headerView(
                    header, mountedCount, canEdit);
            if (matchesFilters(view, kwNorm, statusFilter)) {
                out.add(view);
            }
        }
        if (ymFilter != null) {
            appendUnsettledMounted(mountedByCombo, seenInMonth, ymFilter, kwNorm, statusFilter,
                    projectCache, out);
        }
        out.sort(Comparator.comparing(InternalSettleHeaderView::attributionMonth).reversed()
                .thenComparing(InternalSettleHeaderView::projectId, Comparator.reverseOrder())
                .thenComparing(InternalSettleHeaderView::baseId));
        return out;
    }

    /** 内部结算可选项（可选项目、可选基地及已挂载计价明细+当月日报参考量） */
    public InternalSettleOptionsView options(Long baseId, String projectCode, String ym) {
        ReadScope scope = accessValidator.resolveReadScope(baseId, projectCode);
        YearMonth month = validator.parseMonthOrCurrent(ym);
        List<MountedDetailRow> mounted = settleSupport.loadScopedMounted(
                scope.projectId(), scope.allowedBaseIds());
        ProjectRow fixedProj = scope.projectId() == null ? null : validator.requireProjectById(scope.projectId());
        List<InternalSettleMountedDetailView> details = (scope.projectId() != null && baseId != null)
                ? settleSupport.buildMountedDetailViews(scope.projectId(), baseId, month, List.of(),
                        settleSupport.refDailyQtyMap(scope.projectId(), baseId, month))
                : List.of();
        return new InternalSettleOptionsView(
                settleSupport.buildProjectOptions(fixedProj, mounted),
                settleSupport.buildBaseOptions(scope.allowedBaseIds(), mounted),
                details);
    }

    /** 内部结算月单详情（按 settlementId 或按 projectCode + baseId + ym 打开） */
    public InternalSettleDetailView detail(Long settlementId, Long baseId, String projectCode, String ym) {
        if (settlementId != null) {
            BaseInternalSettlementEntity entity = validator.requireSettlementById(settlementId);
            accessValidator.assertCanReadSettlement(entity);
            return assembleDetail(entity, entity.getProjectId(), entity.getProjectCode(),
                    entity.getProjectName(), entity.getBaseId(), entity.getBaseName(),
                    YearMonth.parse(entity.getAttributionMonth()));
        }
        ProjectRow project = validator.requireProjectByCode(projectCode);
        BaseRow base = validator.requireOperatingBase(baseId == null ? -1L : baseId);
        accessValidator.resolveReadScope(base.id(), project.code());
        YearMonth month = validator.parseMonthOrCurrent(ym);
        BaseInternalSettlementEntity existing = findHeader(project.id(), base.id(), month.toString());
        return assembleDetail(existing, project.id(), project.code(), project.name(),
                base.id(), base.name(), month);
    }

    /** 查询月单更正留痕 */
    public List<InternalSettleLogView> logs(Long settlementId, Long baseId, String projectCode, String ym) {
        BaseInternalSettlementEntity header = resolveHeaderForLogs(settlementId, baseId, projectCode, ym);
        if (header == null) {
            return List.of();
        }
        accessValidator.assertCanReadSettlement(header);
        return logMapper.selectList(Wrappers.<BaseInternalSettlementLogEntity>lambdaQuery()
                .eq(BaseInternalSettlementLogEntity::getSettlementId, header.getId())
                .orderByDesc(BaseInternalSettlementLogEntity::getId))
                .stream()
                .map(BaseOperatingInternalSettleMapping::logView)
                .toList();
    }

    private InternalSettleDetailView assembleDetail(BaseInternalSettlementEntity header,
            long projectId, String projectCode, String projectName,
            long baseId, String baseName, YearMonth month) {
        ProjectRow project = taskRefMapper.findProjectById(projectId);
        boolean canEdit = accessValidator.canEditQuietly(project, baseId);
        List<BaseInternalSettlementLineEntity> activeLines = header == null ? List.of()
                : lineMapper.selectList(Wrappers.<BaseInternalSettlementLineEntity>lambdaQuery()
                        .eq(BaseInternalSettlementLineEntity::getSettlementId, header.getId())
                        .orderByAsc(BaseInternalSettlementLineEntity::getId));
        Map<DetailKey, BigDecimal> refQtys = settleSupport.refDailyQtyMap(projectId, baseId, month);
        List<InternalSettleMountedDetailView> mountedViews =
                settleSupport.buildMountedDetailViews(projectId, baseId, month, activeLines, refQtys);
        InternalSettleHeaderView headerView = header == null
                ? BaseOperatingInternalSettleMapping.virtualHeaderView(
                        projectId, projectCode, projectName, baseId, baseName,
                        month.toString(), mountedViews.size(), canEdit)
                : BaseOperatingInternalSettleMapping.headerView(header, mountedViews.size(), canEdit);
        List<InternalSettleLineView> lineViews = activeLines.stream()
                .map(line -> BaseOperatingInternalSettleMapping.lineView(
                        line, refQtys.getOrDefault(
                                new DetailKey(projectId, baseId, line.getPricingDetailId()), BigDecimal.ZERO)))
                .toList();
        List<InternalSettleLogView> logViews = header == null ? List.of()
                : logMapper.selectList(Wrappers.<BaseInternalSettlementLogEntity>lambdaQuery()
                        .eq(BaseInternalSettlementLogEntity::getSettlementId, header.getId())
                        .orderByDesc(BaseInternalSettlementLogEntity::getId))
                        .stream().map(BaseOperatingInternalSettleMapping::logView).toList();
        return new InternalSettleDetailView(headerView, mountedViews, lineViews, logViews, canEdit);
    }

    private List<BaseInternalSettlementEntity> loadScopedHeaders(ReadScope scope, String ymFilter) {
        var wrapper = Wrappers.<BaseInternalSettlementEntity>lambdaQuery();
        if (scope.projectId() != null) {
            wrapper.eq(BaseInternalSettlementEntity::getProjectId, scope.projectId());
        }
        if (scope.allowedBaseIds() != null && !scope.allowedBaseIds().isEmpty()) {
            wrapper.in(BaseInternalSettlementEntity::getBaseId, scope.allowedBaseIds());
        }
        if (ymFilter != null) {
            wrapper.eq(BaseInternalSettlementEntity::getAttributionMonth, ymFilter);
        }
        return settlementMapper.selectList(wrapper);
    }

    private static Map<ProjectBaseKey, List<MountedDetailRow>> groupByCombo(List<MountedDetailRow> rows) {
        Map<ProjectBaseKey, List<MountedDetailRow>> map = new LinkedHashMap<>();
        for (MountedDetailRow row : rows) {
            map.computeIfAbsent(new ProjectBaseKey(row.projectId(), row.baseId()), k -> new ArrayList<>())
                    .add(row);
        }
        return map;
    }

    private void appendUnsettledMounted(
            Map<ProjectBaseKey, List<MountedDetailRow>> mountedByCombo,
            Set<ProjectBaseKey> seenInMonth,
            String ym,
            String kwNorm,
            String statusFilter,
            Map<Long, ProjectRow> projectCache,
            List<InternalSettleHeaderView> out) {
        for (Map.Entry<ProjectBaseKey, List<MountedDetailRow>> entry : mountedByCombo.entrySet()) {
            if (seenInMonth.contains(entry.getKey()) || entry.getValue().isEmpty()) {
                continue;
            }
            MountedDetailRow sample = entry.getValue().get(0);
            boolean canEdit = canEditCombo(projectCache, sample.projectId(), sample.baseId());
            InternalSettleHeaderView view = BaseOperatingInternalSettleMapping.virtualHeaderView(
                    sample.projectId(), sample.projectCode(), sample.projectName(),
                    sample.baseId(), sample.baseName(), ym, entry.getValue().size(), canEdit);
            if (matchesFilters(view, kwNorm, statusFilter)) {
                out.add(view);
            }
        }
    }

    private boolean canEditCombo(Map<Long, ProjectRow> cache, long projectId, long baseId) {
        ProjectRow project = cache.computeIfAbsent(projectId, taskRefMapper::findProjectById);
        return accessValidator.canEditQuietly(project, baseId);
    }

    private static boolean matchesFilters(InternalSettleHeaderView view, String kwNorm, String statusFilter) {
        if (!statusFilter.isEmpty() && !statusFilter.equals(view.status())) {
            return false;
        }
        if (kwNorm.isEmpty()) {
            return true;
        }
        return view.projectCode().toLowerCase(Locale.ROOT).contains(kwNorm)
                || view.projectName().toLowerCase(Locale.ROOT).contains(kwNorm)
                || view.baseName().toLowerCase(Locale.ROOT).contains(kwNorm);
    }

    private BaseInternalSettlementEntity resolveHeaderForLogs(Long settlementId, Long baseId,
            String projectCode, String ym) {
        if (settlementId != null) {
            return validator.requireSettlementById(settlementId);
        }
        ProjectRow project = validator.requireProjectByCode(projectCode);
        BaseRow base = validator.requireOperatingBase(baseId == null ? -1L : baseId);
        accessValidator.resolveReadScope(base.id(), project.code());
        YearMonth month = validator.parseMonthOrCurrent(ym);
        return findHeader(project.id(), base.id(), month.toString());
    }

    private BaseInternalSettlementEntity findHeader(long projectId, long baseId, String ym) {
        return settlementMapper.selectOne(Wrappers.<BaseInternalSettlementEntity>lambdaQuery()
                .eq(BaseInternalSettlementEntity::getProjectId, projectId)
                .eq(BaseInternalSettlementEntity::getBaseId, baseId)
                .eq(BaseInternalSettlementEntity::getAttributionMonth, ym)
                .last("limit 1"));
    }
}
