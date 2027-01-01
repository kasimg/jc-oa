package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalDailyEntryBatchSaveRequest.EntryLine;
import com.jc.oa.common.web.BizException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地门户考勤与统一录入纯逻辑单元测试（03 号工单）。
 */
@Tag("data-safety")
class BasePortalAttendanceServiceTest {

    @Test
    void validateEntryLinesAcceptsHalfHourStepsWithin24Hours() {
        List<EntryLine> lines = List.of(
                new EntryLine(1L, new BigDecimal("4.5"), new BigDecimal("120")),
                new EntryLine(2L, new BigDecimal("3.5"), null));
        BigDecimal total = BasePortalAttendanceWriteService.validateEntryLines(lines);
        assertEquals(0, new BigDecimal("8.0").compareTo(total));
    }

    @Test
    void validateEntryLinesRejectsNonHalfHourStep() {
        List<EntryLine> lines = List.of(new EntryLine(1L, new BigDecimal("1.3"), null));
        BizException ex = assertThrows(BizException.class,
                () -> BasePortalAttendanceWriteService.validateEntryLines(lines));
        assertEquals(BaseOperatingErrorCode.PORTAL_ENTRY_HOUR_STEP_INVALID.code(), ex.getErrorCode().code());
    }

    @Test
    void validateEntryLinesRejectsOver24HoursPerDay() {
        List<EntryLine> lines = List.of(
                new EntryLine(1L, new BigDecimal("16.0"), null),
                new EntryLine(2L, new BigDecimal("8.5"), null));
        BizException ex = assertThrows(BizException.class,
                () -> BasePortalAttendanceWriteService.validateEntryLines(lines));
        assertEquals(BaseOperatingErrorCode.PORTAL_ENTRY_DAILY_LIMIT_EXCEEDED.code(), ex.getErrorCode().code());
    }

    @Test
    void validateEntryLinesRejectsNegativeYield() {
        List<EntryLine> lines = List.of(
                new EntryLine(1L, new BigDecimal("4.0"), new BigDecimal("-1")));
        BizException ex = assertThrows(BizException.class,
                () -> BasePortalAttendanceWriteService.validateEntryLines(lines));
        assertEquals(BaseOperatingErrorCode.PORTAL_ENTRY_YIELD_NEGATIVE.code(), ex.getErrorCode().code());
    }
}
