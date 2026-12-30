package com.jc.oa.hros.attendance.dto;

/**
 * 年假自动配给结果 (配给刀①): granted = 新发放人数; skipped = 跳过人数
 * (已有任何来源流水 / 无年资档 / 病假超档 0 天 / 非在职)。
 */
public record AttendanceAutoGrantResultView(
        int year,
        int granted,
        int skipped) {
}
