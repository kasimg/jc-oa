package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
// weeks 值域闸在 AttendancePlanRunValidator (1~8, 缺省 2), Integer 不适用 @Size

/**
 * POST /api/attendance/schedule-plan/run 请求体 (铺排执行, V148 刀4)。
 * weeks 铺排周数 (1~8, 缺省 2); 组成员全员按计划序列铺排 (source=2, 重铺幂等覆盖)。
 */
public record AttendancePlanRunRequest(
        @NotBlank(message = "计划为必填") @Size(max = 20, message = "计划 id 过长")
        String id,
        Integer weeks) {
}
