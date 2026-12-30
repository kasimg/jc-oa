package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/daily/recalc-group 请求体 (组维度批量重算)。
 * employeeIds 空 = 全组在册成员; 传值 = 组内指定子集 (非本组成员整次拒绝 ATT-1012)。
 * 停用组同样可重算 (enabled 只作组维度列表开关展示, 不做重算闸〔自研定案, 注释登记〕)。
 */
public record AttendanceGroupRecalcRequest(
        @NotBlank(message = "考勤组 id 为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotBlank(message = "开始日期为必填") @Size(max = 20, message = "开始日期过长")
        String startDate,
        @NotBlank(message = "结束日期为必填") @Size(max = 20, message = "结束日期过长")
        String endDate,
        List<String> employeeIds) {
}
