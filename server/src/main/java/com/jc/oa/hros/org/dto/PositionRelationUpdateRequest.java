package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/org/position/relation 请求体 (原站 job_title/relation/update, §7.3 seq=152~155)。
 * parentJobTitle / childrenJobTitle 必须是数组 (单值原站报 "value is not a valid list", 不复刻缺陷);
 * 从子岗设父或从父岗设子都会在另一侧回填 —— 由汇报关系边表天然保证双向一致。
 * 两个 *Text 是「其他(自由文本)」模式: 对应数组为空且文本非空时按文本快照保存。
 */
public record PositionRelationUpdateRequest(
        @NotBlank(message = "岗位 id 为必填") String id,
        @NotNull(message = "parentJobTitle 必须为数组") List<String> parentJobTitle,
        @NotNull(message = "childrenJobTitle 必须为数组") List<String> childrenJobTitle,
        @Size(max = 1000, message = "上级文本过长") String parentJobTitleText,
        @Size(max = 1000, message = "下级文本过长") String childrenJobTitleText) {
}
