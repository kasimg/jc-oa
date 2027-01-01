package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalApprovalBatchRequest;
import com.jc.oa.baseoperating.entity.BasePortalDailyEntryEntity;
import com.jc.oa.baseoperating.entity.BasePortalTaskClaimEntity;
import com.jc.oa.baseoperating.mapper.BasePortalApprovalReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalDailyEntryMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskClaimMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper.PortalTaskRow;
import com.jc.oa.baseoperating.service.BasePortalApprovalWriteService.BatchReviewView;
import com.jc.oa.baseoperating.service.BasePortalContextService.BasePortalContextView;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.web.BizException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * 统一审批台核心规则单测（04 号工单）：
 * - 任务负责人仅审批名下任务；基地负责人兜底代审
 * - 驳回必填原因；通过即写入 posted_at 生效入账
 * - 强制 (zone=2, base_id) 隔离与仅 pending 可审
 * - 项目暂停/结束后仍允许审完在途 pending 记录
 */
@Tag("data-safety")
class BasePortalApprovalServiceTest {

    private BaseAccessScopeService accessScope;
    private BasePortalContextService contextService;
    private BasePortalApprovalReadMapper approvalReadMapper;
    private BasePortalDailyEntryMapper dailyEntryMapper;
    private BasePortalTaskClaimMapper claimMapper;
    private BasePortalTaskReadMapper taskReadMapper;
    private BasePortalMonthFreezeGuard freezeGuard;
    private BasePortalApprovalWriteService service;

    @BeforeEach
    void setUp() {
        accessScope = mock(BaseAccessScopeService.class);
        contextService = mock(BasePortalContextService.class);
        approvalReadMapper = mock(BasePortalApprovalReadMapper.class);
        dailyEntryMapper = mock(BasePortalDailyEntryMapper.class);
        claimMapper = mock(BasePortalTaskClaimMapper.class);
        taskReadMapper = mock(BasePortalTaskReadMapper.class);
        freezeGuard = mock(BasePortalMonthFreezeGuard.class);
        service = new BasePortalApprovalWriteService(
                accessScope, contextService, approvalReadMapper, dailyEntryMapper,
                claimMapper, taskReadMapper, freezeGuard);
    }

    private void mockRole(String role) {
        when(contextService.context(10L)).thenReturn(
                new BasePortalContextView("DEFAULT", false, 10L, role, List.of(), List.of(), 2));
    }

    @Test
    void approveYield_setsApprovedAndPostedAtImmediately() {
        mockRole(BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER);

        BasePortalDailyEntryEntity entry = new BasePortalDailyEntryEntity();
        entry.setId(101L);
        entry.setZone(2);
        entry.setBaseId(10L);
        entry.setTaskId(501L);
        entry.setEntryDate(LocalDate.of(2026, 12, 29));
        entry.setHours(new BigDecimal("4.0"));
        entry.setApprovalStatus("pending");
        entry.setDeleted(false);

        PortalTaskRow task = new PortalTaskRow(
                501L, 10L, 1L, "P1", "项目A", LocalDate.of(2026, 12, 1), 1,
                11L, "标注", "件", "任务A", 99L, "负责人", null);

        when(dailyEntryMapper.selectById(101L)).thenReturn(entry);
        when(taskReadMapper.findByBaseAndId(10L, 501L)).thenReturn(task);

        try (MockedStatic<ActorUtils> actor = mockStatic(ActorUtils.class)) {
            actor.when(ActorUtils::require).thenReturn(new LoginPrincipal(99L, "u99", "负责人", false));
            BatchReviewView res = service.batchReviewYield(
                    new BasePortalApprovalBatchRequest(10L, List.of(101L), "approve", ""));
            assertEquals(List.of(101L), res.processedIds());
            assertEquals(1, res.postedCount());
            assertEquals("approved", entry.getApprovalStatus());
            assertNotNull(entry.getPostedAt());
            assertNotNull(entry.getApprovedAt());
            assertEquals(99L, entry.getApprovedBy());
            assertNull(entry.getRejectReason());
            verify(dailyEntryMapper).updateById(any(BasePortalDailyEntryEntity.class));
        }
    }

    @Test
    void rejectWithoutReason_throwsBizException() {
        assertThrows(BizException.class, () -> service.batchReviewYield(
                new BasePortalApprovalBatchRequest(10L, List.of(101L), "reject", "   ")));
        assertThrows(BizException.class, () -> service.batchReviewTasks(
                new BasePortalApprovalBatchRequest(10L, List.of(201L), "reject", "")));
    }

    @Test
    void baseManager_canFallbackReviewTaskOwnedBySomeoneElse() {
        mockRole(BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER);

        BasePortalTaskClaimEntity claim = new BasePortalTaskClaimEntity();
        claim.setId(201L);
        claim.setZone(2);
        claim.setBaseId(10L);
        claim.setTaskId(501L);
        claim.setClaimStatus("pending");
        claim.setActiveFlag(true);
        claim.setDeleted(false);

        when(claimMapper.selectById(201L)).thenReturn(claim);

        try (MockedStatic<ActorUtils> actor = mockStatic(ActorUtils.class)) {
            actor.when(ActorUtils::require).thenReturn(new LoginPrincipal(777L, "u777", "经理", false));
            BatchReviewView res = service.batchReviewTasks(
                    new BasePortalApprovalBatchRequest(10L, List.of(201L), "reject", "岗位已满"));
            assertEquals(List.of(201L), res.processedIds());
            assertEquals("rejected", claim.getClaimStatus());
            assertEquals("岗位已满", claim.getRejectReason());
            assertEquals(777L, claim.getApprovedBy());
            verify(claimMapper).updateById(any(BasePortalTaskClaimEntity.class));
        }
    }

    @Test
    void crossBaseOrNonPending_throwsBizException() {
        mockRole(BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER);

        BasePortalDailyEntryEntity wrongBase = new BasePortalDailyEntryEntity();
        wrongBase.setId(102L);
        wrongBase.setZone(2);
        wrongBase.setBaseId(20L);
        wrongBase.setApprovalStatus("pending");
        wrongBase.setDeleted(false);
        when(dailyEntryMapper.selectById(102L)).thenReturn(wrongBase);

        assertThrows(BizException.class, () -> service.batchReviewYield(
                new BasePortalApprovalBatchRequest(10L, List.of(102L), "approve", "")));

        BasePortalDailyEntryEntity alreadyApproved = new BasePortalDailyEntryEntity();
        alreadyApproved.setId(103L);
        alreadyApproved.setZone(2);
        alreadyApproved.setBaseId(10L);
        alreadyApproved.setApprovalStatus("approved");
        alreadyApproved.setDeleted(false);
        when(dailyEntryMapper.selectById(103L)).thenReturn(alreadyApproved);

        assertThrows(BizException.class, () -> service.batchReviewYield(
                new BasePortalApprovalBatchRequest(10L, List.of(103L), "approve", "")));
    }
}
