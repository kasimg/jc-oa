package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/interview/cancel 请求体 (取消面试, 照原站 cancel 入参含 reason〔包 §2.4〕)。
 * 仅待面态可取消 (REC-1065); reason 折写 remark 列 (取消动因留痕, 空 = 原备注不动)。
 */
public record RecruitmentInterviewCancelRequest(
        @NotBlank(message = "面试 id 为必填") @Size(max = 20, message = "面试 id 过长")
        String id,
        @Size(max = 500, message = "取消原因过长") String reason) {
}
