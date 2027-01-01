package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.common.web.BizException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地门户排班与出勤月报改判纯逻辑单元测试（06 号工单）。
 */
@Tag("data-safety")
class BasePortalSchedulingServiceTest {

    @Test
    void assertManageRoleAllowedRejectsTaskLeaderAndEmployee() {
        assertDoesNotThrow(() ->
                BasePortalSchedulingWriteService.assertManageRoleAllowed(BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER));
        assertDoesNotThrow(() ->
                BasePortalSchedulingWriteService.assertManageRoleAllowed(BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI));

        BizException leaderEx = assertThrows(BizException.class, () ->
                BasePortalSchedulingWriteService.assertManageRoleAllowed(BaseOperatingConstants.PORTAL_ROLE_TASK_LEADER));
        assertEquals(BaseOperatingErrorCode.PORTAL_SCHEDULE_FORBIDDEN.code(), leaderEx.getErrorCode().code());

        BizException empEx = assertThrows(BizException.class, () ->
                BasePortalSchedulingWriteService.assertManageRoleAllowed(BaseOperatingConstants.PORTAL_ROLE_EMPLOYEE));
        assertEquals(BaseOperatingErrorCode.PORTAL_SCHEDULE_FORBIDDEN.code(), empEx.getErrorCode().code());
    }

    @Test
    void resolveShiftForTemplateSupportsStdSingleAndShift() {
        assertEquals("day", BasePortalSchedulingWriteService.resolveShiftForTemplate("std", DayOfWeek.FRIDAY));
        assertEquals("rest", BasePortalSchedulingWriteService.resolveShiftForTemplate("std", DayOfWeek.SATURDAY));
        assertEquals("day", BasePortalSchedulingWriteService.resolveShiftForTemplate("single", DayOfWeek.SATURDAY));
        assertEquals("rest", BasePortalSchedulingWriteService.resolveShiftForTemplate("single", DayOfWeek.SUNDAY));
        assertEquals("early", BasePortalSchedulingWriteService.resolveShiftForTemplate("shift", DayOfWeek.WEDNESDAY));
        assertEquals("late", BasePortalSchedulingWriteService.resolveShiftForTemplate("shift", DayOfWeek.THURSDAY));
        assertEquals("rest", BasePortalSchedulingWriteService.resolveShiftForTemplate("shift", DayOfWeek.SUNDAY));
    }

    @Test
    void validateOverrideEnforcesReasonStatusAndHalfHourStep() {
        assertDoesNotThrow(() -> BasePortalAttendanceMonthlyWriteService.validateOverride(
                "normal", new BigDecimal("8.0"), "核对门禁记录正常出勤"));

        BizException reasonEx = assertThrows(BizException.class, () ->
                BasePortalAttendanceMonthlyWriteService.validateOverride("normal", new BigDecimal("8.0"), "  "));
        assertEquals(BaseOperatingErrorCode.PORTAL_OVERRIDE_REASON_REQUIRED.code(), reasonEx.getErrorCode().code());

        BizException statusEx = assertThrows(BizException.class, () ->
                BasePortalAttendanceMonthlyWriteService.validateOverride("unknown", new BigDecimal("8.0"), "原因"));
        assertEquals(BaseOperatingErrorCode.PORTAL_ATT_STATUS_INVALID.code(), statusEx.getErrorCode().code());

        BizException stepEx = assertThrows(BizException.class, () ->
                BasePortalAttendanceMonthlyWriteService.validateOverride("late", new BigDecimal("7.3"), "原因"));
        assertEquals(BaseOperatingErrorCode.PORTAL_ENTRY_HOUR_STEP_INVALID.code(), stepEx.getErrorCode().code());
    }
}
