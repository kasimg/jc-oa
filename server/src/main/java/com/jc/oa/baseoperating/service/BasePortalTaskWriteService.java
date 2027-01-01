package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.service.BaseTaskCrossWriteService;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalTaskBatchClaimRequest;
import com.jc.oa.baseoperating.dto.BasePortalTaskSaveRequest;
import com.jc.oa.baseoperating.entity.BasePortalTaskClaimEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.baseoperating.mapper.BasePortalTaskClaimMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper.PortalTaskRow;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户任务写服务（02 号工单 / ADR 0031）：
 * 去班组化任务新建（委托 BaseTaskCrossWriteService）、角色裁剪查询与幂等批量领取。
 */
@Service
@RequiredArgsConstructor
public class BasePortalTaskWriteService {

    /** 基地门户任务视图行 */
    public record BasePortalTaskView(long id, long baseId, int zone, long projectId,
            String projectCode, String projectName, String projectStartDate, String projectStatus,
            Long pricingDetailId, String pricingDetailLabel, String unit, String title,
            Long ownerUserId, String ownerName, Long perfRuleId, String perfRuleName,
            int executorCount, boolean claimedByMe, String claimDate, String claimStatus,
            int inFlightPendingCount) {
    }

    /** 批量领取回执 */
    public record BatchClaimView(List<Long> claimedIds, List<Long> skippedIds, String claimDate) {
    }

    private static final class ClaimStats {
        private final Map<Long, Integer> executorCount;
        private final Map<Long, Integer> pendingCount;
        private final Map<Long, BasePortalTaskClaimEntity> myClaim;

        private ClaimStats(Map<Long, Integer> executorCount, Map<Long, Integer> pendingCount,
                Map<Long, BasePortalTaskClaimEntity> myClaim) {
            this.executorCount = executorCount;
            this.pendingCount = pendingCount;
            this.myClaim = myClaim;
        }
    }

    private final BaseAccessScopeService accessScope;
    private final BasePortalContextService contextService;
    private final BasePortalTaskReadMapper taskReadMapper;
    private final BasePortalTaskClaimMapper claimMapper;
    private final BaseOperatingTaskRefMapper taskRefMapper;
    private final BaseTaskCrossWriteService baseTaskCrossWrite;

    @Transactional(readOnly = true)
    public List<BasePortalTaskView> listTasks(Long baseId, String requestedScope,
            String statusFilter, String kw) {
        if (baseId == null) {
            throw BaseOperatingErrorCode.PORTAL_TASK_NOT_FOUND.of();
        }
        accessScope.requireBaseAccess(baseId);
        String scope = resolveAllowedScope(contextService.context(baseId).portalRole(), requestedScope);
        Long currentUserId = ActorUtils.require().userId();
        ClaimStats stats = loadClaimStats(baseId, currentUserId);
        String normalizedKw = kw == null ? "" : kw.trim().toLowerCase(Locale.ROOT);
        List<BasePortalTaskView> result = new ArrayList<>();
        for (PortalTaskRow row : taskReadMapper.listByBaseId(baseId)) {
            String syncStatus = normalizeProjectStatus(row.projectStatus());
            BasePortalTaskClaimEntity myClaim = stats.myClaim.get(row.id());
            if (matchesTask(row, syncStatus, myClaim != null, scope, statusFilter, normalizedKw, currentUserId)) {
                result.add(toTaskView(row, syncStatus, stats, myClaim));
            }
        }
        return result;
    }

    @Transactional
    public long createTask(BasePortalTaskSaveRequest req) {
        if (req == null || req.baseId() == null || req.projectId() == null
                || req.pricingDetailId() == null || req.ownerUserId() == null) {
            throw BaseOperatingErrorCode.PORTAL_TASK_REQUIRED_FIELDS.of();
        }
        accessScope.requireBaseAccess(req.baseId());
        ProjectRow project = taskRefMapper.findProjectById(req.projectId());
        if (project == null) {
            throw BaseOperatingErrorCode.PORTAL_TASK_NOT_FOUND.of();
        }
        String title = req.title() == null ? null : req.title().trim();
        return baseTaskCrossWrite.createPortalTask(
                req.projectId(), req.baseId(), req.pricingDetailId(), title,
                req.ownerUserId(), "", req.perfRuleId(), null);
    }

    @Transactional
    public BatchClaimView batchClaim(BasePortalTaskBatchClaimRequest req) {
        if (req == null || req.baseId() == null) {
            throw BaseOperatingErrorCode.PORTAL_TASK_NOT_FOUND.of();
        }
        Set<Long> uniqueTaskIds = collectNonNullIds(req.taskIds());
        accessScope.requireBaseAccess(req.baseId());
        Long claimerUserId = ActorUtils.require().userId();
        LocalDate today = OaTime.today();
        List<Long> claimedIds = new ArrayList<>();
        List<Long> skippedIds = new ArrayList<>();
        for (Long taskId : uniqueTaskIds) {
            if (tryClaimOne(req.baseId(), taskId, claimerUserId, today)) {
                claimedIds.add(taskId);
            } else {
                skippedIds.add(taskId);
            }
        }
        return new BatchClaimView(claimedIds, skippedIds, today.toString());
    }

    private ClaimStats loadClaimStats(Long baseId, Long currentUserId) {
        List<BasePortalTaskClaimEntity> baseClaims = claimMapper.selectList(
                Wrappers.<BasePortalTaskClaimEntity>lambdaQuery()
                        .eq(BasePortalTaskClaimEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalTaskClaimEntity::getBaseId, baseId)
                        .eq(BasePortalTaskClaimEntity::getActiveFlag, true)
                        .eq(BasePortalTaskClaimEntity::getDeleted, false));
        Map<Long, Integer> executorCount = new LinkedHashMap<>();
        Map<Long, Integer> pendingCount = new LinkedHashMap<>();
        Map<Long, BasePortalTaskClaimEntity> myClaim = new LinkedHashMap<>();
        for (BasePortalTaskClaimEntity claim : baseClaims) {
            executorCount.merge(claim.getTaskId(), 1, Integer::sum);
            if ("pending".equals(claim.getClaimStatus())) {
                pendingCount.merge(claim.getTaskId(), 1, Integer::sum);
            }
            if (currentUserId != null && Objects.equals(currentUserId, claim.getClaimerUserId())) {
                myClaim.put(claim.getTaskId(), claim);
            }
        }
        return new ClaimStats(executorCount, pendingCount, myClaim);
    }

    private static boolean matchesTask(PortalTaskRow row, String syncStatus, boolean claimedByMe,
            String scope, String statusFilter, String normalizedKw, Long currentUserId) {
        if ("owned".equals(scope) && (currentUserId == null || !Objects.equals(currentUserId, row.ownerUserId()))) {
            return false;
        }
        if ("claimed".equals(scope) && !claimedByMe) {
            return false;
        }
        if (statusFilter != null && !statusFilter.isBlank() && !"all".equals(statusFilter)
                && !syncStatus.equals(statusFilter)) {
            return false;
        }
        if (normalizedKw.isEmpty()) {
            return true;
        }
        String hay = (row.title() + " " + row.projectName() + " " + row.projectCode()
                + " " + row.pricingDetailLabel() + " " + row.ownerName()).toLowerCase(Locale.ROOT);
        return hay.contains(normalizedKw);
    }

    private static BasePortalTaskView toTaskView(PortalTaskRow row, String syncStatus,
            ClaimStats stats, BasePortalTaskClaimEntity myClaim) {
        return new BasePortalTaskView(
                row.id(), row.baseId(), BaseOperatingConstants.PORTAL_ZONE,
                row.projectId(), row.projectCode(), row.projectName(),
                row.projectStartDate() == null ? "" : row.projectStartDate().toString(),
                syncStatus, row.pricingDetailId(),
                row.pricingDetailLabel() == null ? "" : row.pricingDetailLabel(),
                row.unit() == null ? "" : row.unit(),
                row.title() == null ? "" : row.title(),
                row.ownerUserId(), row.ownerName() == null ? "" : row.ownerName(),
                row.perfRuleId(), row.perfRuleId() == null ? "" : "规则 #" + row.perfRuleId(),
                stats.executorCount.getOrDefault(row.id(), 0), myClaim != null,
                myClaim == null || myClaim.getClaimDate() == null ? "" : myClaim.getClaimDate().toString(),
                myClaim == null ? "none" : myClaim.getClaimStatus(),
                stats.pendingCount.getOrDefault(row.id(), 0));
    }

    private boolean tryClaimOne(Long baseId, Long taskId, Long claimerUserId, LocalDate today) {
        PortalTaskRow task = taskReadMapper.findByBaseAndId(baseId, taskId);
        if (task == null || !"in_progress".equals(normalizeProjectStatus(task.projectStatus()))) {
            return false;
        }
        Long existingCount = claimMapper.selectCount(
                Wrappers.<BasePortalTaskClaimEntity>lambdaQuery()
                        .eq(BasePortalTaskClaimEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalTaskClaimEntity::getBaseId, baseId)
                        .eq(BasePortalTaskClaimEntity::getTaskId, taskId)
                        .eq(BasePortalTaskClaimEntity::getClaimerUserId, claimerUserId)
                        .eq(BasePortalTaskClaimEntity::getActiveFlag, true)
                        .eq(BasePortalTaskClaimEntity::getDeleted, false));
        if (existingCount != null && existingCount > 0) {
            return false;
        }
        BasePortalTaskClaimEntity claim = new BasePortalTaskClaimEntity();
        claim.setZone(BaseOperatingConstants.PORTAL_ZONE);
        claim.setBaseId(baseId);
        claim.setTaskId(taskId);
        claim.setClaimerUserId(claimerUserId);
        claim.setClaimDate(today);
        claim.setClaimStatus("pending");
        claim.setActiveFlag(true);
        claimMapper.insert(claim);
        return true;
    }

    private static Set<Long> collectNonNullIds(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw BaseOperatingErrorCode.PORTAL_TASK_CLAIM_EMPTY.of();
        }
        Set<Long> out = new LinkedHashSet<>();
        for (Long id : rawIds) {
            if (id != null) {
                out.add(id);
            }
        }
        if (out.isEmpty()) {
            throw BaseOperatingErrorCode.PORTAL_TASK_CLAIM_EMPTY.of();
        }
        return out;
    }

    /** 按四类门户角色裁剪合法视角 */
    public static String resolveAllowedScope(String portalRole, String requestedScope) {
        if (BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI.equals(portalRole)
                || BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER.equals(portalRole)) {
            if ("owned".equals(requestedScope) || "claimed".equals(requestedScope)) {
                return requestedScope;
            }
            return "all";
        }
        if (BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER.equals(portalRole)) {
            return "claimed".equals(requestedScope) ? "claimed" : "owned";
        }
        return "claimed";
    }

    /** 所属项目状态归一化（1=进行中 / 2=暂停 / 3=已结束） */
    public static String normalizeProjectStatus(Integer status) {
        if (status == null || status == 1) {
            return "in_progress";
        }
        return status == 2 ? "paused" : "ended";
    }
}
