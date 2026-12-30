package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/interview/finish 请求体 (面试结果登记)。
 * result 只许 2 完成 / 3 爽约 (REC-1063); 仅待面态可登记 (REC-1065);
 * opinion = 结果意见留痕位 (可空; 〔自研定案〕原站评价模板/打分族〔待探测〕不做)。
 */
public record RecruitmentInterviewFinishRequest(
        @NotBlank(message = "面试 id 为必填") @Size(max = 20, message = "面试 id 过长")
        String id,
        @NotNull(message = "面试结果为必填") Integer result,
        @Size(max = 500, message = "结果意见过长") String opinion) {
}
