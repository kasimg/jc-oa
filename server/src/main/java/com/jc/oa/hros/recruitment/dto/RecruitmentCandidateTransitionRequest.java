package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/candidate/transition 请求体 (漏斗状态逐级流转)。
 * targetStatus 非八档之一 REC-1020; 终局档 (32/43/53/54) 上的候选人不可再流转 REC-1022;
 * 其余非单链许可跃迁 (含同档自跃) REC-1021 —— 许可矩阵单源 RecruitmentStageEnum。
 * remark 可空 (淘汰/放弃动因留痕位), 每次成功流转落一行 stage_log。
 */
public record RecruitmentCandidateTransitionRequest(
        @NotBlank(message = "候选人 id 为必填") @Size(max = 20, message = "候选人 id 过长")
        String id,
        @NotNull(message = "目标状态为必填") Integer targetStatus,
        @Size(max = 500, message = "备注过长") String remark) {
}
