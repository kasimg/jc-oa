package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 通用单 id 请求体 (渠道/候选人删除; id 字符串全局口径, 非数字折「查无」)。 */
public record RecruitmentIdRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id) {
}
