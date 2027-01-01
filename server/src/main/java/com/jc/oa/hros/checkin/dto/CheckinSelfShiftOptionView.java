package com.jc.oa.hros.checkin.dto;

/**
 * 打卡页自助选班候选项 (GET /api/checkin/self 的 selfShiftOptions):
 * 仅当前排班制考勤组允许自选的工作班, 按班次 id 升序; span 为连写时段词面。
 */
public record CheckinSelfShiftOptionView(Long id, String name, String span) {
}