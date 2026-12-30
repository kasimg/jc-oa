package com.jc.oa.hros.attendance.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 年假方案适用范围 (hros_leave_schema.assign JSONB 载体
 * {"deptIds":[Long],"userIds":[Long],"roleIds":[Long]}, 2026-12-24)。
 * 三维全空 = 全员适用 (旧行 NULL 同口径); 已配置维度之间 AND:
 * 部门 (hros_department.id, 含子树)、角色 (sys_role.id, 用户直接启用角色)、
 * 员工 (sys_user.id)。仅年假方案生效, 其他假种方案落空。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AttendanceLeaveAssignView(List<Long> deptIds, List<Long> userIds, List<Long> roleIds) {

    /** 全员适用态 (三维全空) */
    public static AttendanceLeaveAssignView empty() {
        return new AttendanceLeaveAssignView(List.of(), List.of(), List.of());
    }

    /** 反序列化后折默认: null 组件 → 空列表 */
    public AttendanceLeaveAssignView compact() {
        return new AttendanceLeaveAssignView(deptIds == null ? List.of() : deptIds,
                userIds == null ? List.of() : userIds,
                roleIds == null ? List.of() : roleIds);
    }
}