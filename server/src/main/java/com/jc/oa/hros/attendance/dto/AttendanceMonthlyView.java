package com.jc.oa.hros.attendance.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 月汇总行视图 (报表分页/单人明细/重算回显共用; 员工名由调用方维表拼列带入, 缺失折空串)。
 * 列口径与 hros_att_monthly 一致 (逐档对账锚点见 AttendanceMonthlyEntity 类注释);
 * 无「单一状态」列 —— 迟到/早退/缺卡/旷工/请假为并列计数档, 状态筛选在报表端走
 * hasException 组合谓词〔自研定案, attendance.md 回填〕。
 * leaveDays V117 半天粒度出小数 (BigDecimal); attendDays V332 半天假/小时假折天出小数; confirmStatus/confirmStatusText V117 月度确认态。
 * V199 契约列: 事假/病假 min 与折天、总请假 min (不含年假)、入账加班 min、封账折钱 min、公差 min。
 * sealed/sealedAt (V292): 员工当前考勤组该月封账态 (hros_att_group_month 单源, 行级 archive_status 停用)。
 * leaveBreakdown (V254 刀 A): 全假种聚合, 含年假, 供列表「请假」列与明细头部 tip 展示。
 * nextActions (V292): 未封账 = detail/recalc/adjust (+ confirm 未确认时); 已封账 = detail,
 * 前端据此渲染按钮、外部系统据此判可用性。
 * hasException: 迟到/早退/缺卡/旷工四项任一 >0 (请假不计异常), 筛选/导出/网页徽标共用此单源。
 */
public record AttendanceMonthlyView(
        Long id,
        Long employeeId,
        String employeeName,
        Integer statYear,
        Integer statMonth,
        Integer shouldDays,
        BigDecimal attendDays,
        Integer lateCount,
        Integer lateMinutes,
        Integer earlyCount,
        Integer earlyMinutes,
        Integer missCardCount,
        Integer absentDays,
        BigDecimal leaveDays,
        Integer overtimeCount,
        Integer confirmStatus,
        String confirmStatusText,
        Integer personalLeaveMinutes,
        BigDecimal personalLeaveDays,
        Integer sickLeaveMinutes,
        BigDecimal sickLeaveDays,
        Integer leaveMinutes,
        Integer overtimeMinutes,
        Integer overtimePayMinutes,
        Integer tripMinutes,
        boolean sealed,
        String sealedAt,
        List<AttendanceLeaveBreakdownView> leaveBreakdown,
        List<String> nextActions,
        boolean hasException,
        Long confirmedBy,
        String confirmedByName,
        String confirmedAt) {
}