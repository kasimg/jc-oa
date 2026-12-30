package com.jc.oa.hros.recruitment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/recruitment/channel/save 请求体 (新增/编辑渠道)。
 * id 空 = 新增; 渠道名未删行内唯一 (REC-1002); sortOrder 空 = 0, 值域 0~9999 (REC-1003);
 * enabled 未传默认启用。〔自研裁剪〕颜色列/外部站点对接一期不做, 见 V110 注释。
 */
public record RecruitmentChannelSaveRequest(
        String id,
        @NotBlank(message = "渠道名称为必填") @Size(max = 100, message = "渠道名称过长")
        String name,
        Boolean enabled,
        Integer sortOrder) {
}
