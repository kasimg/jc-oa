package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/recruitment/talentpool/add 请求体 (终局档候选人入池)。
 * candidateId 查无 REC-1010, 档位非 32/43/54 拒 REC-1081, 已在池拒 REC-1082 (出池后可再入);
 * tags 元素级长度闸走 @Size (超 20 字参数级报错), trim 后空/重复由 Factory 归一,
 * trim 后越界业务码 REC-1083 兜非注解形态的脏值; remark = 入池备注 (原站「加入人才库原因」位〔包〕)。
 */
public record RecruitmentTalentpoolAddRequest(
        @NotBlank(message = "候选人 id 为必填") @Size(max = 20, message = "候选人 id 过长")
        String candidateId,
        @Size(max = 50, message = "标签数量过多") List<@Size(max = 20, message = "标签过长") String> tags,
        @Size(max = 500, message = "备注过长") String remark) {
}
