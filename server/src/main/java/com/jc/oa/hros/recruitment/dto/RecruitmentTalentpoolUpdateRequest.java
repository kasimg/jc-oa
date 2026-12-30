package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/recruitment/talentpool/update 请求体 (池内标签/备注整新, 全量覆盖语义)。
 * id 查无 REC-1080; 不换候选人挂靠 (池位 = 沉淀位, 换人须出池重入〔自研定案〕);
 * tags/remark 闸同 add (标签单项 ≤20 字 REC-1083, 空数组 = 清标签)。
 */
public record RecruitmentTalentpoolUpdateRequest(
        @NotBlank(message = "id 为必填") @Size(max = 20, message = "id 过长") String id,
        @Size(max = 50, message = "标签数量过多") List<@Size(max = 20, message = "标签过长") String> tags,
        @Size(max = 500, message = "备注过长") String remark) {
}
