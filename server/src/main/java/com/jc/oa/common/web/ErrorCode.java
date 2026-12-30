package com.jc.oa.common.web;

import java.util.Collection;

/**
 * 错误码契约 — 格式 &lt;模块前缀&gt;-&lt;4位序号&gt; (工程细化 §1.4)。
 * 注册表单源 = openspec/specs/_errors.md: 先登记再使用, 枚举与注册表同 change 提交。
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 业务异常出口照此 —— {@code of(args)} 只造异常必配 {@code throw};
 * {@code require/requireNonEmpty} 方法内自抛, 调用点不写 {@code throw}。</p>
 */
public interface ErrorCode {

    /** 错误码, 如 SETTLE-1001 / COMMON-0001 */
    String code();

    /** 默认提示语 (前端可直接展示) */
    String message();

    /** 带参出口 2026-10-11): message 里 {} 逐个吃 args, 固定文本仍在本枚举、调用点零拼接 */
    default BizException of(Object... args) {
        String text = message();
        for (Object arg : args) {
            int at = text.indexOf("{}");
            if (at < 0) {
                break;
            }
            text = String.format("%s%s%s", text.substring(0, at), arg, text.substring(at + 2));
        }
        return new BizException(this, text);
    }

    /** 带上下文前缀再抛 (批量动作点名出错行): 保留原错误码, 文案 = 前缀 + 原句 */
    default BizException withPrefix(String prefix, String message) {
        return new BizException(this, prefix + message);
    }

    /** 查单条判空单点 (方法词表 T2): found == null 即抛本码 (NOT_FOUND 语义, 挂哪个码抛哪个);
     * 用法 {@code XxxErrorCode.YYY.require(row)} 替「取行 + if null throw」样板 (刀2 批量归一) */
    default <T> T require(T found) {
        if (found == null) {
            throw of();
        }
        return found;
    }

    /** 集合判空单点 (require 同族「返回值或抛」): null 或空集合即抛本码, 非空原样返回 */
    default <T extends Collection<?>> T requireNonEmpty(T found) {
        if (found == null || found.isEmpty()) {
            throw of();
        }
        return found;
    }
}
