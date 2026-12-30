package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/member/unbind 请求体 (细粒度摘组)。
 * 任一员工不在本组即整次拒绝 ATT-1012 (入口防御: 半摘不幂等, 防列表脏了静默漏摘)。
 * confirmUnsettled = 摘人待确认闸 (方案 v2 D7): 名单中有人当月/上月工资单缺失或未封账时,
 * 未确认标志抛 ATT-1106 点名, 前端确认后带 true 重提。
 */
public record AttendanceMemberUnbindRequest(
        @NotBlank(message = "考勤组 id 为必填") @Size(max = 20, message = "考勤组 id 过长")
        String groupId,
        @NotEmpty(message = "员工列表为必填") List<String> employeeIds,
        Boolean confirmUnsettled) {
}
