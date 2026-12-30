package com.jc.oa.hros.attendance.dto;

/**
 * 月度考勤确认状态行 (全局确认状态读端点投影, V117; 员工名由调用方维表拼列带入, 缺失折空串)。
 * 一员工×一自然月一行, 出确认态 (confirmStatus 0/1 + 文案) 与 V292 组封账态 (sealed,
 * hros_att_group_month 单源), 数值档不重复带 (明细走 /monthly)。
 */
public record AttendanceMonthlyConfirmRowView(
        Long employeeId,
        String employeeName,
        Integer statYear,
        Integer statMonth,
        Integer confirmStatus,
        String confirmStatusText,
        boolean sealed) {
}