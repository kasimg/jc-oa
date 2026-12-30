package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/interview/save 请求体 (面试安排新增/编辑)。
 * id 空 = 新增 (状态恒 1 待面; 结果只经 finish、取消只经 cancel 改, 同档位只经 transition 的纪律);
 * candidateId 查无 REC-1010, 候选人档位须 31 初筛通过 或 40 面试中 (REC-1064, 40 档可追加多轮);
 * interviewAt 严格闸 yyyy-MM-dd HH:mm (REC-1061); way 非 1/2/3 拒 REC-1062;
 * 编辑只许改「时刻/形式/地点文案/备注」, 且仅限待面态 (REC-1065)。
 */
public record RecruitmentInterviewSaveRequest(
        String id,
        @NotBlank(message = "候选人 id 为必填") @Size(max = 20, message = "候选人 id 过长")
        String candidateId,
        @NotBlank(message = "面试时间为必填") @Size(max = 20, message = "面试时间过长")
        String interviewAt,
        @NotNull(message = "面试形式为必填") Integer way,
        @NotBlank(message = "面试地点或链接为必填") @Size(max = 200, message = "面试地点文案过长")
        String place,
        @Size(max = 500, message = "备注过长") String remark) {
}
