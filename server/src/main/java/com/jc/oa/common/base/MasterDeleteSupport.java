package com.jc.oa.common.base;

import com.jc.oa.common.base.handler.OaJsonb;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 主数据删除审批协议单源 (客户/项目/供应商统一审批表单 2127 的载荷键 + 跨域待审探测串)。
 * 载荷形状 = 审批引擎自定义表单 ext 快照 {"ctrls":[{k,n,t,v}...]}: 本类只认 k/v 两键
 * (n/t 由审批引擎权威回填), 写侧造 rawExt 交引擎校验/快照, 读侧 ctrlValue 容错取 v。
 * 禁止把目标类型/主键挪到 ext 顶层 —— 自定义型 ext 顶层只许 ctrls/lines (APR-1099)。
 */
public final class MasterDeleteSupport {

    /** 统一「主数据删除申请」审批表单类型码 (V327 迁移种子; 2000+ 自定义段) */
    public static final int FORM_TYPE = 2130;

    /** 目标主档类型值域 (审批表单第 1 控件 + 事件过滤 + 待审探测共用) */
    public static final String TARGET_CUSTOMER = "customer";
    public static final String TARGET_PROJECT = "project";
    public static final String TARGET_SUPPLIER = "supplier";

    /** 自定义表单控件键 (与 V327 种子 ext.controls 逐字一致) */
    public static final String CTRL_TYPE = "text";
    public static final String CTRL_ID = "text#2";
    public static final String CTRL_NAME = "text#3";
    public static final String CTRL_REASON = "textarea";

    private static final String KEY_CTRLS = "ctrls";
    private static final String KEY_K = "k";
    private static final String KEY_V = "v";

    private MasterDeleteSupport() {
    }

    /** 申请提交用 ext 原文 (审批引擎按模板控件校验并重写快照) */
    public static String rawExt(String targetType, String targetId, String targetName, String reason) {
        return OaJsonb.write(root(ctrlsOf(targetType, targetId, targetName, reason)));
    }

    /** 在途待审探测串 (jsonb 包含判: type + id 两控件同时命中) */
    public static String probe(String targetType, String targetId) {
        return OaJsonb.write(root(List.of(ctrl(CTRL_TYPE, targetType), ctrl(CTRL_ID, targetId))));
    }

    /** 审批事件 ext 快照取控件值; 脏 ext / 无该键 = null (读侧容错不炸事件分发) */
    public static String ctrlValue(String ext, String key) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        try {
            Object ctrls = OaJsonb.readMap(ext).get(KEY_CTRLS);
            if (!(ctrls instanceof List<?> list)) {
                return null;
            }
            for (Object item : list) {
                if (item instanceof Map<?, ?> row
                        && key.equals(row.get(KEY_K))
                        && row.get(KEY_V) instanceof String value
                        && OaTexts.hasText(value)) {
                    return value;
                }
            }
            return null;
        } catch (RuntimeException e) {
            // swallow-ok: 审批事件 ext 快照容错, 脏 JSON/异常形状折 null 不炸回写分发
            return null;
        }
    }

    public static String targetTypeOf(String ext) {
        return ctrlValue(ext, CTRL_TYPE);
    }

    public static String targetIdOf(String ext) {
        return ctrlValue(ext, CTRL_ID);
    }

    public static String reasonOf(String ext) {
        return ctrlValue(ext, CTRL_REASON);
    }

    private static Map<String, Object> root(List<Map<String, Object>> ctrls) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put(KEY_CTRLS, ctrls);
        return root;
    }

    private static Map<String, Object> ctrl(String key, String value) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(KEY_K, key);
        row.put(KEY_V, OaTexts.text(value));
        return row;
    }

    /** 供测试与语义显式构造 (避免 varargs 泛型告警) */
    static List<Map<String, Object>> ctrlsOf(String targetType, String targetId, String targetName,
            String reason) {
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(ctrl(CTRL_TYPE, targetType));
        if (targetId != null) {
            list.add(ctrl(CTRL_ID, targetId));
        }
        if (targetName != null) {
            list.add(ctrl(CTRL_NAME, targetName));
        }
        if (reason != null) {
            list.add(ctrl(CTRL_REASON, reason));
        }
        return list;
    }
}