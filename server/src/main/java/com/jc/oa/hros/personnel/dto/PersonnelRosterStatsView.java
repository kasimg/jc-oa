package com.jc.oa.hros.personnel.dto;

/**
 * 员工统计卡 (企微人事「员工统计」口径): 全部计数限在册 (试用/正式/待离职),
 * 与花名册 tab 口径一致; 已离职/待入职不进任何一档。
 */
public record PersonnelRosterStatsView(
        long onDuty,
        long fullTime,
        long intern,
        long other,
        long formal,
        long probation,
        long preLeave) {
}
