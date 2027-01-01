package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.mapper.BasePortalInternalSettleRefMapper;
import com.jc.oa.baseoperating.mapper.BasePortalInternalSettleRefMapper.ApprovedYieldEntryRow;
import com.jc.oa.baseoperating.service.BasePortalInternalSettleService.ApprovedYieldRefView;
import com.jc.oa.common.web.BizException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地门户内部结算审批参考完成量聚合服务单测（08 号工单）：
 * - 按 (zone=2, base_id) 强制基地隔离，跨基地或空 baseId 直接拦截
 * - 按项目 × 执行计价明细聚合当月审批通过产量并去重统计执行人数
 * - 显式标记 personalOverrunExcluded=true（不把个人超量替代基地核准量）
 * - 校验自然月格式必填且合法
 */
@Tag("data-safety")
class BasePortalInternalSettleServiceTest {

    private BaseAccessScopeService accessScope;
    private BasePortalInternalSettleRefMapper refMapper;
    private BasePortalInternalSettleService service;

    @BeforeEach
    void setUp() {
        accessScope = mock(BaseAccessScopeService.class);
        refMapper = mock(BasePortalInternalSettleRefMapper.class);
        service = new BasePortalInternalSettleService(accessScope, refMapper);
    }

    @Test
    void listApprovedYieldRefs_aggregatesByProjectAndPricingDetail() {
        when(refMapper.listApprovedYieldEntries(
                10L, null, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(
                        new ApprovedYieldEntryRow(1L, 10L, 101L, 50L, 501L, LocalDate.of(2026, 12, 2), new BigDecimal("120.5")),
                        new ApprovedYieldEntryRow(2L, 10L, 101L, 50L, 501L, LocalDate.of(2026, 12, 3), new BigDecimal("79.5")),
                        new ApprovedYieldEntryRow(3L, 10L, 102L, 50L, 501L, LocalDate.of(2026, 12, 3), new BigDecimal("50")),
                        new ApprovedYieldEntryRow(4L, 10L, 103L, 60L, 601L, LocalDate.of(2026, 12, 4), new BigDecimal("30"))
                ));

        List<ApprovedYieldRefView> rows = service.listApprovedYieldRefs(10L, null, "2026-12");

        verify(accessScope).requireBaseAccess(10L);
        assertEquals(2, rows.size());

        ApprovedYieldRefView first = rows.get(0);
        assertEquals(50L, first.projectId());
        assertEquals(501L, first.pricingDetailId());
        assertEquals("2026-12", first.ym());
        assertEquals(0, new BigDecimal("250.0").compareTo(first.approvedYieldQty()));
        assertEquals(3, first.approvedEntryCount());
        assertEquals(2, first.employeeCount());
        assertTrue(first.personalOverrunExcluded());

        ApprovedYieldRefView second = rows.get(1);
        assertEquals(60L, second.projectId());
        assertEquals(601L, second.pricingDetailId());
        assertEquals(0, new BigDecimal("30").compareTo(second.approvedYieldQty()));
        assertEquals(1, second.approvedEntryCount());
        assertEquals(1, second.employeeCount());
        assertTrue(second.personalOverrunExcluded());
    }

    @Test
    void listApprovedYieldRefs_enforcesBaseIsolation() {
        doThrow(new BizException(BaseOperatingErrorCode.NO_BASE_ACCESS))
                .when(accessScope).requireBaseAccess(99L);

        BizException ex = assertThrows(
                BizException.class,
                () -> service.listApprovedYieldRefs(99L, null, "2026-12"));
        assertEquals(BaseOperatingErrorCode.NO_BASE_ACCESS.code(), ex.getErrorCode().code());
    }

    @Test
    void listApprovedYieldRefs_requiresValidYearMonth() {
        BizException blankEx = assertThrows(
                BizException.class,
                () -> service.listApprovedYieldRefs(10L, null, "  "));
        assertEquals(BaseOperatingErrorCode.PORTAL_INTERNAL_SETTLE_MONTH_REQUIRED.code(), blankEx.getErrorCode().code());

        BizException invalidEx = assertThrows(
                BizException.class,
                () -> service.listApprovedYieldRefs(10L, null, "2026/12"));
        assertEquals(BaseOperatingErrorCode.INTERNAL_SETTLE_MONTH_INVALID.code(), invalidEx.getErrorCode().code());
    }
}
