package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalApprovalBatchRequest;
import com.jc.oa.baseoperating.entity.BasePortalDailyEntryEntity;
import com.jc.oa.baseoperating.entity.BasePortalTaskClaimEntity;
import com.jc.oa.baseoperating.mapper.BasePortalApprovalReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalApprovalReadMapper.TaskApprovalRow;
import com.jc.oa.baseoperating.mapper.BasePortalApprovalReadMapper.YieldApprovalRow;
import com.jc.oa.baseoperating.mapper.BasePortalDailyEntryMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskClaimMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper.PortalTaskRow;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 统一审批台核心写服务（04 号工单 / ADR 0031）：
 * 同级同构双签（产量审批 / 任务审批），强制 (zone=2, base_id) 硬隔离与任务负责人校验。
 */
@Service
@RequiredArgsConstructor
public class BasePortalApprovalWriteService {

    /** 产量审批视图行 */
    public record YieldApprovalView(long id, long baseId, long userId, String userName,
            long projectId, String projectCode, String projectName, String projectStatus,
            Long pricingDetailId, String pricingDetailLabel, String unit,
            long taskId, String taskTitle, Long ownerUserId, String ownerName,
            String entryDate, BigDecimal hours, BigDecimal yieldQty,
            String approvalStatus, String rejectReason, String postedAt) {
    }

    /** 任务审批视图行 */
    public record TaskApprovalView(long id, long baseId, long userId, String userName,
            long projectId, String projectCode, String projectName, String projectStatus,
            Long pricingDetailId, String pricingDetailLabel, String unit,
            long taskId, String taskTitle, Long ownerUserId, String ownerName,
            String claimDate, String approvalStatus, String rejectReason) {
    }

    /** 批量审批回执 */
    public record BatchReviewView(List<Long> processedIds, String action, int postedCount) {
    }

    private final BaseAccessScopeService accessScope;
    private final BasePortalContextService contextService;
    private final BasePortalApprovalReadMapper approvalReadMapper;
    private final BasePortalDailyEntryMapper dailyEntryMapper;
    private final BasePortalTaskClaimMapper claimMapper;
    private final BasePortalTaskReadMapper taskReadMapper;
    private final BasePortalMonthFreezeGuard freezeGuard;

    @Transactional(readOnly = true)
    public List<YieldApprovalView> listYieldApprovals(Long baseId, String startDate, String endDate,
            Long projectId, String status, String kw) {
        String portalRole = requireBaseAndRole(baseId);
        if (BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE.equals(portalRole)) {
            return List.of();
        }
        Long currentUserId = ActorUtils.require().userId();
        boolean canViewAll = isManagerOrHq(portalRole);
        String normalizedKw = normalizeKw(kw);
        List<YieldApprovalView> result = new ArrayList<>();
        for (YieldApprovalRow row : approvalReadMapper.listYieldByBaseId(baseId)) {
            String entryDate = row.entryDate() == null ? "" : row.entryDate().toString();
            if (matchesCommon(canViewAll, currentUserId, row.ownerUserId(), entryDate,
                    startDate, endDate, projectId, row.projectId(), status, row.approvalStatus(),
                    normalizedKw, row.userName(), row.projectCode(), row.projectName(),
                    row.pricingDetailLabel(), row.taskTitle(), row.ownerName())) {
                result.add(toYieldView(row, entryDate));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public List<TaskApprovalView> listTaskApprovals(Long baseId, String startDate, String endDate,
            Long projectId, String status, String kw) {
        String portalRole = requireBaseAndRole(baseId);
        if (BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE.equals(portalRole)) {
            return List.of();
        }
        Long currentUserId = ActorUtils.require().userId();
        boolean canViewAll = isManagerOrHq(portalRole);
        String normalizedKw = normalizeKw(kw);
        List<TaskApprovalView> result = new ArrayList<>();
        for (TaskApprovalRow row : approvalReadMapper.listTaskClaimsByBaseId(baseId)) {
            String claimDate = row.claimDate() == null ? "" : row.claimDate().toString();
            if (matchesCommon(canViewAll, currentUserId, row.ownerUserId(), claimDate,
                    startDate, endDate, projectId, row.projectId(), status, row.claimStatus(),
                    normalizedKw, row.userName(), row.projectCode(), row.projectName(),
                    row.pricingDetailLabel(), row.taskTitle(), row.ownerName())) {
                result.add(toTaskView(row, claimDate));
            }
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public BatchReviewView batchReviewYield(BasePortalApprovalBatchRequest req) {
        String action = validateBatchRequest(req);
        boolean canFallback = requireReviewerFallback(req.baseId());
        Long actorId = ActorUtils.require().userId();
        LocalDateTime now = OaTime.now();
        String reason = "reject".equals(action) ? req.reason().trim() : null;
        List<Long> processedIds = new ArrayList<>();
        int postedCount = 0;
        for (Long id : new LinkedHashSet<>(req.ids())) {
            postedCount += reviewOneYield(req.baseId(), id, action, reason, actorId, canFallback, now);
            processedIds.add(id);
        }
        return new BatchReviewView(processedIds, action, postedCount);
    }

    @Transactional(rollbackFor = Exception.class)
    public BatchReviewView batchReviewTasks(BasePortalApprovalBatchRequest req) {
        String action = validateBatchRequest(req);
        boolean canFallback = requireReviewerFallback(req.baseId());
        Long actorId = ActorUtils.require().userId();
        LocalDateTime now = OaTime.now();
        String reason = "reject".equals(action) ? req.reason().trim() : null;
        List<Long> processedIds = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(req.ids())) {
            reviewOneTask(req.baseId(), id, action, reason, actorId, canFallback, now);
            processedIds.add(id);
        }
        return new BatchReviewView(processedIds, action, 0);
    }

    private int reviewOneYield(Long baseId, Long id, String action, String reason,
            Long actorId, boolean canFallback, LocalDateTime now) {
        BasePortalDailyEntryEntity entry = dailyEntryMapper.selectById(id);
        if (entry == null || Boolean.TRUE.equals(entry.getDeleted())
                || !Objects.equals(entry.getZone(), BaseOperatingConstants.PORTAL_ZONE)
                || !Objects.equals(entry.getBaseId(), baseId)) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_RECORD_NOT_FOUND.of();
        }
        if (!"pending".equals(entry.getApprovalStatus())) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_NOT_PENDING.of();
        }
        freezeGuard.assertWritable(baseId, entry.getEntryDate());
        assertCanReviewTask(baseId, entry.getTaskId(), actorId, canFallback);
        boolean approved = "approve".equals(action);
        entry.setApprovalStatus(approved ? "approved" : "rejected");
        entry.setRejectReason(approved ? null : reason);
        entry.setApprovedBy(actorId);
        entry.setApprovedAt(now);
        if (approved) {
            entry.setPostedAt(now);
        }
        dailyEntryMapper.updateById(entry);
        return approved ? 1 : 0;
    }

    private void reviewOneTask(Long baseId, Long id, String action, String reason,
            Long actorId, boolean canFallback, LocalDateTime now) {
        BasePortalTaskClaimEntity claim = claimMapper.selectById(id);
        if (claim == null || Boolean.TRUE.equals(claim.getDeleted())
                || !Boolean.TRUE.equals(claim.getActiveFlag())
                || !Objects.equals(claim.getZone(), BaseOperatingConstants.PORTAL_ZONE)
                || !Objects.equals(claim.getBaseId(), baseId)) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_RECORD_NOT_FOUND.of();
        }
        if (!"pending".equals(claim.getClaimStatus())) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_NOT_PENDING.of();
        }
        assertCanReviewTask(baseId, claim.getTaskId(), actorId, canFallback);
        boolean approved = "approve".equals(action);
        claim.setClaimStatus(approved ? "approved" : "rejected");
        claim.setRejectReason(approved ? null : reason);
        claim.setApprovedBy(actorId);
        claim.setApprovedAt(now);
        claimMapper.updateById(claim);
    }

    private boolean requireReviewerFallback(Long baseId) {
        String portalRole = requireBaseAndRole(baseId);
        if (BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE.equals(portalRole)) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_FORBIDDEN.of();
        }
        return isManagerOrHq(portalRole);
    }

    private String requireBaseAndRole(Long baseId) {
        if (baseId == null) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_RECORD_NOT_FOUND.of();
        }
        accessScope.requireBaseAccess(baseId);
        return contextService.context(baseId).portalRole();
    }

    private void assertCanReviewTask(Long baseId, Long taskId, Long actorId, boolean canFallback) {
        if (canFallback) {
            return;
        }
        PortalTaskRow task = taskId == null ? null : taskReadMapper.findByBaseAndId(baseId, taskId);
        Long ownerId = task == null ? null : task.ownerUserId();
        if (actorId == null || !Objects.equals(actorId, ownerId)) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_FORBIDDEN.of();
        }
    }

    private static YieldApprovalView toYieldView(YieldApprovalRow row, String entryDate) {
        return new YieldApprovalView(
                row.id(), row.baseId(), row.userId(), row.userName(),
                row.projectId(), row.projectCode(), row.projectName(), row.projectStatus(),
                row.pricingDetailId(), row.pricingDetailLabel(), row.unit(),
                row.taskId(), row.taskTitle(), row.ownerUserId(), row.ownerName(),
                entryDate, row.hours(), row.yieldQty(), row.approvalStatus(),
                row.rejectReason(), row.postedAt() == null ? "" : row.postedAt().toString());
    }

    private static TaskApprovalView toTaskView(TaskApprovalRow row, String claimDate) {
        return new TaskApprovalView(
                row.id(), row.baseId(), row.claimerUserId(), row.userName(),
                row.projectId(), row.projectCode(), row.projectName(), row.projectStatus(),
                row.pricingDetailId(), row.pricingDetailLabel(), row.unit(),
                row.taskId(), row.taskTitle(), row.ownerUserId(), row.ownerName(),
                claimDate, row.claimStatus(), row.rejectReason());
    }

    private static boolean matchesCommon(boolean canViewAll, Long currentUserId, Long ownerUserId,
            String date, String startDate, String endDate, Long projectId, long rowProjectId,
            String status, String rowStatus, String kw, String... fields) {
        if (!canViewAll && (currentUserId == null || !Objects.equals(currentUserId, ownerUserId))) {
            return false;
        }
        if (!inDateRange(date, startDate, endDate)) {
            return false;
        }
        if (projectId != null && !Objects.equals(projectId, rowProjectId)) {
            return false;
        }
        if (status != null && !status.isBlank() && !"all".equals(status) && !status.equals(rowStatus)) {
            return false;
        }
        return matchKw(kw, fields);
    }

    private static String validateBatchRequest(BasePortalApprovalBatchRequest req) {
        if (req == null || req.ids() == null || req.ids().isEmpty()) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_EMPTY.of();
        }
        String action = req.action() == null ? "" : req.action().trim().toLowerCase(Locale.ROOT);
        if (!"approve".equals(action) && !"reject".equals(action)) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_ACTION_INVALID.of();
        }
        if ("reject".equals(action) && (req.reason() == null || req.reason().trim().isEmpty())) {
            throw BaseOperatingErrorCode.PORTAL_APPROVAL_REASON_REQUIRED.of();
        }
        return action;
    }

    private static boolean isManagerOrHq(String portalRole) {
        return BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER.equals(portalRole)
                || BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI.equals(portalRole);
    }

    private static boolean inDateRange(String date, String startDate, String endDate) {
        if (startDate != null && !startDate.isBlank() && date.compareTo(startDate) < 0) {
            return false;
        }
        return endDate == null || endDate.isBlank() || date.compareTo(endDate) <= 0;
    }

    private static String normalizeKw(String kw) {
        return kw == null ? "" : kw.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean matchKw(String normalizedKw, String... fields) {
        if (normalizedKw.isEmpty()) {
            return true;
        }
        StringBuilder sb = new StringBuilder();
        for (String f : fields) {
            if (f != null) {
                sb.append(f).append(' ');
            }
        }
        return sb.toString().toLowerCase(Locale.ROOT).contains(normalizedKw);
    }
}
