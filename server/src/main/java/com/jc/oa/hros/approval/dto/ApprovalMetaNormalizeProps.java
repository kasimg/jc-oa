package com.jc.oa.hros.approval.dto;

import java.util.Map;

/**
 * 自定义审批控件 meta 归一结果 (写路径内部协作值, 非 controller 读出参;
 * 住 dto 包使 ArchUnit「service 包 public 方法禁 Map 出参」不误伤 accessor)。
 */
public record ApprovalMetaNormalizeProps(Map<String, ApprovalCtrlProps> values) {
}
