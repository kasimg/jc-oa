package com.jc.oa.hros.attendance.dto;

import java.util.List;

/** 周期计划列表出参 (V148; 分页不做〔自研定案: 每组一至数版演示量级〕)。 */
public record AttendanceSchedulePlansView(List<AttendanceSchedulePlanView> rows) {
}
