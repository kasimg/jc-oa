package com.jc.oa.system.config.dto;

/**
 * 标签值 (系统配置-标签管理抽屉一行): v=标识符, t=名称。
 * 项目/供应商身上挂的是 t; v 一经正式保存不可改 (前端抽屉已拦, 服务端只覆写整组)。
 */
public record TagValueView(String v, String t) {
}
