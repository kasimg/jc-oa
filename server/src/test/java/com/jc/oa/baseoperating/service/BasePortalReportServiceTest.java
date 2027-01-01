package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.mapper.BasePortalReportReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalReportReadMapper.YieldReportRawRow;
import com.jc.oa.baseoperating.service.BasePortalReportService.EmployeeHomeView;
import com.jc.oa.baseoperating.service.BasePortalReportService.YieldReportView;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.security.LoginPrincipal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 05 号工单 BasePortalReportService 单元测试：
 * 覆盖绩效计算规则、三类角色数据域隔离、他人绩效金额屏蔽与基地看板越权拦截。
 */
@Tag("data-safety")
class BasePortalReportServiceTest {

    private BaseAccessScopeService scopeService;
    private BasePortalContextService contextService;
    private BasePortalReportReadMapper readMapper;
    private BasePortalReportService service;

    @BeforeEach
    void setUp() {
        scopeService = mock(BaseAccessScopeService.class);
        contextService = mock(BasePortalContextService.class);
        readMapper = mock(BasePortalReportReadMapper.class);
        service = new BasePortalReportService(scopeService, contextService, readMapper);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static void setUserId(long userId) {
        LoginPrincipal principal = new LoginPrincipal(userId, "u" + userId, "用户" + userId, false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }

    @Test
    void calcPerfAmount_zeroYieldReturnsZero_excessComputedCorrectly() {
        assertEquals(new BigDecimal("0.00"),
                BasePortalReportService.calcPerfAmount(BigDecimal.ZERO, new BigDecimal("50"),
                        new BigDecimal("30"), new BigDecimal("0.50")));
        assertEquals(new BigDecimal("30.00"),
                BasePortalReportService.calcPerfAmount(new BigDecimal("40"), new BigDecimal("50"),
                        new BigDecimal("30"), new BigDecimal("0.50")));
        assertEquals(new BigDecimal("65.00"),
                BasePortalReportService.calcPerfAmount(new BigDecimal("120"), new BigDecimal("50"),
                        new BigDecimal("30"), new BigDecimal("0.50")));
    }

    @Test
    void employeeHome_stripsPeerPerfAmountsAndReturnsYieldOnlyRanks() {
        setUserId(101L);
        when(contextService.context(10L)).thenReturn(new BasePortalContextService.BasePortalContextView(
                "DEFAULT", false, 10L, BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE,
                List.of(), List.of(), BaseOperatingConstants.PORTAL_ZONE));
        when(readMapper.listByBaseAndRange(eq(10L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(
                        new YieldReportRawRow(1L, 10L, 101L, "张三", 1L, "P1", "标注项目", 11L, "2D框", "框",
                                100L, "任务A", 201L, "王负责", LocalDate.of(2026, 12, 1),
                                new BigDecimal("8"), new BigDecimal("120"), "approved",
                                new BigDecimal("50"), new BigDecimal("30"), new BigDecimal("0.5")),
                        new YieldReportRawRow(2L, 10L, 102L, "李四", 1L, "P1", "标注项目", 11L, "2D框", "框",
                                100L, "任务A", 201L, "王负责", LocalDate.of(2026, 12, 1),
                                new BigDecimal("8"), new BigDecimal("200"), "approved",
                                new BigDecimal("50"), new BigDecimal("30"), new BigDecimal("0.5"))));
        when(readMapper.listClaimedTasksByUser(10L, 101L)).thenReturn(List.of());

        EmployeeHomeView home = service.getEmployeeHome(10L, "2026-12", 5);
        assertEquals(1, home.records().size());
        assertNotNull(home.records().get(0).perfAmount());
        assertEquals(1, home.peerYieldRecords().size());
        assertNull(home.peerYieldRecords().get(0).perfAmount());
        assertEquals(2, home.topRankings().size());
        assertEquals("李四", home.topRankings().get(0).userName());
        assertEquals(new BigDecimal("200.00"), home.topRankings().get(0).approvedYield());
    }

    @Test
    void dashboard_blocksRegularEmployee() {
        setUserId(101L);
        when(contextService.context(10L)).thenReturn(new BasePortalContextService.BasePortalContextView(
                "DEFAULT", false, 10L, BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE,
                List.of(), List.of(), BaseOperatingConstants.PORTAL_ZONE));

        BizException ex = assertThrows(BizException.class,
                () -> service.getDashboard(10L, "2026-12", null));
        assertEquals(BaseOperatingErrorCode.PORTAL_DASHBOARD_FORBIDDEN.code(), ex.getErrorCode().code());
    }

    @Test
    void yieldMonthly_taskLeaderSeesOnlyOwnedTasks() {
        setUserId(201L);
        when(contextService.context(10L)).thenReturn(new BasePortalContextService.BasePortalContextView(
                "DEFAULT", false, 10L, BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER,
                List.of(), List.of(), BaseOperatingConstants.PORTAL_ZONE));
        when(readMapper.listByBaseAndRange(eq(10L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of(
                        new YieldReportRawRow(1L, 10L, 101L, "张三", 1L, "P1", "标注", 11L, "2D", "框",
                                100L, "任务A", 201L, "王负责", LocalDate.of(2026, 12, 1),
                                new BigDecimal("8"), new BigDecimal("120"), "approved",
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE),
                        new YieldReportRawRow(2L, 10L, 102L, "李四", 2L, "P2", "质检", 12L, "句", "句",
                                101L, "任务B", 202L, "赵负责", LocalDate.of(2026, 12, 1),
                                new BigDecimal("8"), new BigDecimal("300"), "approved",
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE)));

        List<YieldReportView> rows = service.getYieldMonthly(10L, "2026-12", null, null, null);
        assertEquals(1, rows.size());
        assertEquals(1L, rows.get(0).id());
    }
}
