package com.jc.oa.hros.personnel.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/personnel/employee/confirm-entry 请求体 (确认入职: -1 → 1/2)。
 * probation 必填 0~6 (探测: 原站缺失即 800016); 0 = 无试用期直接转正式。
 * hireDate 晚于当天本接口显式报错 PER-1006 —— 有意偏离原站静默 no-op。
 * P2 办理入职岗位信息段 (全部可空 = 保持建档值): 传了才写回主档, 引用存在性闸 PER-1010/1011/1111/1112。
 */
public record ConfirmEntryRequest(
        @NotBlank(message = "id 为必填") String id,
        @NotBlank(message = "入职日期为必填") @Size(max = 20, message = "入职日期过长") String hireDate,
        @NotNull(message = "试用期月数为必填") Integer probationMonths,
        String departmentId,
        String positionId,
        String jobLevelId,
        String workPlaceId,
        Integer workType) {
}
