package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 月度考勤确认状态全量行出参 (分页不做〔自研定案: 某月在册月行量级=人数, 照余额全量档口径〕)。
 */
public record AttendanceMonthlyConfirmsView(List<AttendanceMonthlyConfirmRowView> rows) {
}
