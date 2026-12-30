package com.jc.oa.kbfile.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * 公司资料下载分配 (kb_file.assign JSONB 载体
 * {"deptIds":[Long],"userIds":[Long],"roleIds":[Long]}, 任务计划 2026-12-15 / 2026-12-22)。
 * 三维全空 = 未分配 (仅上传人与 admin 可见); 已配置维度之间 AND (部门含子树);
 * 旧行缺 roleIds 反序列化后 compact 折空列表。
 *
 * <p>不带 @JsonFilter/@Masked: 无敏感键, fieldAcl[kbfiles] 零登记 (照 KbFileItemView 同口径);
 * Long id 出参走全局 Jackson 转字符串, JSONB 内保 JSON number 统一走 OaJsonb。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record KbFileAssignView(List<Long> deptIds, List<Long> userIds, List<Long> roleIds) {

    /** 未分配态 (三维全空) */
    public static KbFileAssignView empty() {
        return new KbFileAssignView(List.of(), List.of(), List.of());
    }

    /** 反序列化后折默认: null 组件 → 空列表 */
    public KbFileAssignView compact() {
        return new KbFileAssignView(deptIds == null ? List.of() : deptIds,
                userIds == null ? List.of() : userIds,
                roleIds == null ? List.of() : roleIds);
    }
}