package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/member/bind 请求体 (细粒度挂组)。
 * 已在组内员工幂等跳过〔自研定案: 不做重复报错也不做覆盖时间戳, 注释登记原站无此口径可比〕;
 * 已挂他组默认整次拒绝 ATT-1011。skipBound=true (按部门批量挂入口专用) 改跳过他组成员,
 * 回执 skipped 名单 (定案: 能挂的挂、挂不了的告诉你, 不推翻保守闸登记)。
 * bind 不改组 scope 快照列 —— scope 仅保存接口维护, 成员真值单源 member 表
 * (见 AttendanceGroupEntity 类注释)。
 */
public record AttendanceMemberBindRequest(
        @NotBlank(message = "考勤组 id 为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotEmpty(message = "员工列表为必填") List<String> employeeIds,
        Boolean skipBound) {
}
