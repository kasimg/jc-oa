package com.jc.oa.hros.attendance.service;

/**
 * 考勤 → 薪酬判区窄咨询端口 (attendance 定义, payroll 薄适配实现, 保 hros 子域单向无环)。
 * 用途: 识别「保密区排班制考勤组」—— 保密区由组织架构「镇江保密区」部门子树判定
 * (zone=1), 考勤组不混区 (ATT-1117), 故按考勤组整组判区单值。
 */
public interface AttendanceGroupZoneQuery {

    /** 考勤组是否属于镇江保密区 (空组/混组/查无按 false) */
    boolean isConfidentialGroup(Long attendanceGroupId);
}