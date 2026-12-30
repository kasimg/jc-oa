package com.jc.oa.hros.approval.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * POST /api/approval/customtype/save 请求体 (V170, V172 扩 controls, 刀3 扩 meta, 控件化
 * 刀2 扩 component): id 空 = 新建 (form_type 服务端 2000 起发号), id 非空 = 改名/备注/表单。
 * 表单相关 = controls 与 meta 成对: controls null = 不改 (meta 一并忽略), 非 null = 整体
 * 替换 (值域闸九件控件池, 未知拒; meta 键须 ⊆ controls ∪ 组件字段, 缺名折默认名)。
 * component 三态: null/缺省 = 绑定不动, 空串 = 解绑 (组整体可移除, 仅自定义行), 组件键 =
 * 绑定 (一模板仅一组件, 已绑即拒换 APR-1102; 预设行绑定恒定)。controlsFirst 三态:
 * null/缺省 = 不落键 (存量形状, 字段组在上), true = 控件区排在业务字段组之前, false =
 * 显式现状 (仅 true 落 ext 键); 仅随 controls 整体替换生效 (controls null = 表单不动则该键
 * 忽略)。写点 approval.flowdef.edit (与流程定义同点 —— 都是「流程设计」页签的配置面, 不另
 * 开权限点)。
 */
public record ApprovalCustomTypeSaveRequest(
        @Size(max = 20, message = "类型 id 过长") String id,
        @NotBlank(message = "类型名称不能为空")
        @Size(max = 100, message = "类型名称过长") String name,
        @Size(max = 500, message = "备注过长") String remark,
        @Size(max = 40, message = "组件键过长") String component,
        List<String> controls,
        Map<String, ApprovalCtrlProps> meta,
        Boolean controlsFirst) {
}
