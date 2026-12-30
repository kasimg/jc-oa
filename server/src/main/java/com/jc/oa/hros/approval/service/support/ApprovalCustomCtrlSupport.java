package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.CollectionUtils;

/**
 * 自定义型发起 ext 单源 (服务端权威): ext 顶层许 ctrls + lines (段 B 放开, 未知键仍拒),
 * ctrls 快照 {k,n,t,v} 权威重写 (k=实例 id / t=类型, 存量 k==t==裸键天然合法); 值格式/
 * 绑定件值闸拆 {@link ApprovalCtrlValueGate}, lines 行结构拆 {@link ApprovalLinesCtrlSupport}。
 * 合并式入口 {@link #mergeInstanceExt} 只给内置型 (内置顶层键保留, 不做根键白名单拒)。
 */
public final class ApprovalCustomCtrlSupport {

    private ApprovalCustomCtrlSupport() {
    }

    /** 绑定控件闸接口 (随段 B 拆件迁 ApprovalCtrlValueGate; 旧名引用保存量 import) */
    public interface BindingChecker extends ApprovalCtrlValueGate.BindingChecker {
    }

    /**
     * @param rawExt 请求 ext 原文 (可空)
     * @param controls 类型启用控件清单 (照存储序)
     * @param meta 归一后控件设置 (ApprovalCustomTypeMapping.metaOf 产物)
     * @param binding 绑定控件存在性闸 (可 null = 跳过, 仅测试口径)
     * @return 落库 ext 原文 (无有效填写 = null, 不写空对象)
     */
    public static String writeInstanceExt(String rawExt, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, BindingChecker binding) {
        return write(rawExt, controls, meta, binding, false);
    }

    /**
     * 合并式写侧 (只服务内置型, 本刀): 内置顶层键 (place/workDate/punchedAt/originFormId/asset
     * 等) 本就是落库事实, 不做根键白名单拒; 这些键原样保留, ctrls/lines 换服务端权威快照。
     * 自定义型/领用 40 仍走严格单键闸 {@link #writeInstanceExt}。
     */
    public static String mergeInstanceExt(String rawExt, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, BindingChecker binding) {
        return write(rawExt, controls, meta, binding, true);
    }

    /** 写侧公共实现 (merge = 合并式: 跳过根键白名单并对保留键原样回填) */
    private static String write(String rawExt, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, BindingChecker binding, boolean merge) {
        Map<String, Object> root = OaTexts.hasText(rawExt) ? readRoot(rawExt) : Map.of();
        if (!merge) {
            requireRootKeys(root);
        }
        Object ctrls = root.get(ApprovalConstants.FORM_EXT_KEY_CTRLS);
        Map<String, String> filled = new LinkedHashMap<>();
        if (ctrls != null) {
            if (!(ctrls instanceof List<?> list)) {
                throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalConstants.TEXT_CTRL_EXT_INVALID);
            }
            for (Object item : list) {
                collect(filled, item, controls, meta, binding);
            }
        }
        // 必填兜底 (与 web buildCustomCtrlsPayload 同判据): 值控件没传 = 缺填, 同拒
        for (String key : controls) {
            if (isValueControl(key) && !filled.containsKey(key)) {
                ApprovalCtrlProps m = meta.get(key);
                if (m != null && Boolean.TRUE.equals(m.required())) {
                    throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                            ApprovalConstants.TEXT_CTRL_REQUIRED, displayName(key, meta)));
                }
            }
        }
        Map<String, Object> ext = merge ? preservedOf(root) : new LinkedHashMap<>();
        ext.putAll(snapshotOf(filled, meta));
        ApprovalLinesCtrlSupport.putLines(ext,
                root.get(ApprovalCtrlConstants.FORM_EXT_KEY_LINES), controls, meta, binding);
        return CollectionUtils.isEmpty(ext) ? null : OaJsonb.write(ext);
    }

    /** 顶层金额控件必填闸 (勾必填而未带金额 → APR-1099 同族文案; 值走 amount 列不进 ctrls)。
     *  @param linesAmountOn 明细金额列在 = amount 由行合计权威回填, 闸跳过 */
    public static void requireAmount(BigDecimal amount, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, boolean linesAmountOn) {
        if (amount != null || linesAmountOn) {
            return;
        }
        for (String key : controls) {
            if (!ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(
                    ApprovalCustomTypeMapping.typeOf(key))) {
                continue;
            }
            ApprovalCtrlProps m = meta.get(key);
            if (m != null && Boolean.TRUE.equals(m.required())) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalConstants.TEXT_CTRL_REQUIRED, displayName(key, meta)));
            }
        }
    }

    /** 合并式保留键 (ctrls/lines 之外的顶层键原样; 键序照请求) */
    private static Map<String, Object> preservedOf(Map<String, Object> root) {
        Map<String, Object> kept = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : root.entrySet()) {
            if (!isRootKey(entry.getKey())) {
                kept.put(entry.getKey(), entry.getValue());
            }
        }
        return kept;
    }

    /** 严格根键闸 (自定义型/领用: 只许 ctrls + lines) */
    private static void requireRootKeys(Map<String, Object> root) {
        for (String key : root.keySet()) {
            if (!isRootKey(key)) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalConstants.TEXT_CUSTOM_EXT_KEY_UNKNOWN, key));
            }
        }
    }

    /** ext 顶层合法键 (ctrls + 段 B lines; 其余仍拒) */
    private static boolean isRootKey(String key) {
        return ApprovalConstants.FORM_EXT_KEY_CTRLS.equals(key)
                || ApprovalCtrlConstants.FORM_EXT_KEY_LINES.equals(key);
    }

    /**
     * 单键取值 (条件维刀, 求值折算用): ext.ctrls 快照里 k=key 条目的 v; 未填/形状不识别/
     * 脏 ext = null (求值不炸链)。写入侧单源 {@link #writeInstanceExt}。
     */
    public static String ctrlValue(String ext, String key) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        try {
            Object ctrls = readRoot(ext).get(ApprovalConstants.FORM_EXT_KEY_CTRLS);
            if (!(ctrls instanceof List<?> list)) {
                return null;
            }
            for (Object item : list) {
                if (item instanceof Map<?, ?> row
                        && key.equals(row.get(ApprovalConstants.CTRL_SNAPSHOT_KEY_K))
                        && row.get(ApprovalConstants.CTRL_SNAPSHOT_KEY_V) instanceof String v
                        && OaTexts.hasText(v)) {
                    return v;
                }
            }
            return null;
        } catch (RuntimeException e) {
            // swallow-ok: ext 快照形状容错, 脏 JSON/异常形状折 null, 求值链不炸
            return null;
        }
    }

    /** lines 金额合计 (服务端权威, Factory 回填 amount 列用): 落库 ext 里全部明细行
     *  amount 子键求和; 无 lines/无金额列/脏值 = null (落库已过写侧闸, 读侧容错不炸链) */
    public static BigDecimal linesAmountTotal(String ext) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        try {
            Object lines = OaJsonb.readMap(ext).get(ApprovalCtrlConstants.FORM_EXT_KEY_LINES);
            if (!(lines instanceof List<?> list)) {
                return null;
            }
            BigDecimal total = null;
            for (Object item : list) {
                total = sumRowAmounts(total, item);
            }
            return total;
        } catch (RuntimeException e) {
            // swallow-ok: 落库 ext 已过写侧闸, 读侧形状容错折 null 不炸链
            return null;
        }
    }

    /** 单实例行金额格累加 (rows 形状不识别跳过); 返回累计值 */
    private static BigDecimal sumRowAmounts(BigDecimal total, Object item) {
        if (!(item instanceof Map<?, ?> entry)
                || !(entry.get(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_ROWS)
                        instanceof List<?> rows)) {
            return total;
        }
        for (Object r : rows) {
            if (r instanceof Map<?, ?> cells
                    && cells.get(ApprovalConstants.CUSTOM_CONTROL_AMOUNT) instanceof String s
                    && OaTexts.hasText(s)) {
                total = addCellAmount(total, s);
            }
        }
        return total;
    }

    /** 单格金额累加 (脏值折 null 整体放弃 —— 与调用方容错口径一致) */
    private static BigDecimal addCellAmount(BigDecimal total, String raw) {
        try {
            BigDecimal v = new BigDecimal(OaTexts.trim(raw));
            return total == null ? v : total.add(v);
        } catch (NumberFormatException e) {
            // swallow-ok: 落库值写侧已过数字闸, 防御脏数据折 null
            return null;
        }
    }

    /** 值控件判 (金额走金额列 / 说明为管理员配置 / 附件走 attachments 列 / 明细走 lines 键,
     *  均非 ctrls 填写项; 按实例 id 取类型) */
    private static boolean isValueControl(String key) {
        String type = ApprovalCustomTypeMapping.typeOf(key);
        return !ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(type)
                && !ApprovalConstants.CUSTOM_CONTROL_NOTE.equals(type)
                && !ApprovalCtrlConstants.CUSTOM_CONTROL_ATTACH.equals(type)
                && !ApprovalCtrlConstants.CUSTOM_CONTROL_LINES.equals(type);
    }

    /** ctrls 快照组装 (服务端权威: n/t 取类型设置; 无填写 = 空根, 调用方折 null 不写空对象) */
    private static Map<String, Object> snapshotOf(Map<String, String> filled,
            Map<String, ApprovalCtrlProps> meta) {
        Map<String, Object> ext = new LinkedHashMap<>();
        if (!filled.isEmpty()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map.Entry<String, String> entry : filled.entrySet()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put(ApprovalConstants.CTRL_SNAPSHOT_KEY_K, entry.getKey());
                row.put(ApprovalConstants.CTRL_SNAPSHOT_KEY_N, displayName(entry.getKey(), meta));
                row.put(ApprovalConstants.CTRL_SNAPSHOT_KEY_T,
                        ApprovalCustomTypeMapping.typeOf(entry.getKey()));
                row.put(ApprovalConstants.CTRL_SNAPSHOT_KEY_V, entry.getValue());
                rows.add(row);
            }
            ext.put(ApprovalConstants.FORM_EXT_KEY_CTRLS, rows);
        }
        return ext;
    }

    /** 单条目收集: k 形状/值域/重复闸 → 值必填与格式闸 → 填了才进快照 */
    private static void collect(Map<String, String> filled, Object item, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, BindingChecker binding) {
        if (!(item instanceof Map<?, ?> entry)
                || !(entry.get(ApprovalConstants.CTRL_SNAPSHOT_KEY_K) instanceof String k)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalConstants.TEXT_CTRL_EXT_INVALID);
        }
        if (!controls.contains(k)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_UNKNOWN_OFF, k));
        }
        if (!isValueControl(k)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_NOT_DATA, displayName(k, meta)));
        }
        if (filled.containsKey(k)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_DUPLICATED, displayName(k, meta)));
        }
        String value = ApprovalCtrlValueGate.valueOf(
                entry.get(ApprovalConstants.CTRL_SNAPSHOT_KEY_V));
        ApprovalCtrlProps m = meta.get(k);
        if (!OaTexts.hasText(value)) {
            if (m != null && Boolean.TRUE.equals(m.required())) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalConstants.TEXT_CTRL_REQUIRED, displayName(k, meta)));
            }
            return;
        }
        // 实体控件 (project/coAccount) 先权威化再进快照; 其余值控件走通用格式闸
        String type = ApprovalCustomTypeMapping.typeOf(k);
        if (ApprovalCtrlValueGate.isEntityControl(type)) {
            filled.put(k, ApprovalCtrlValueGate.resolveEntity(type, value,
                    displayName(k, meta), binding));
            return;
        }
        ApprovalCtrlValueGate.validateValue(k, displayName(k, meta), value, m, binding);
        filled.put(k, value);
    }

    /** 控件名 (快照/拒因共用; 缺设置折默认名, 单源 mapping.defaultName) */
    private static String displayName(String k, Map<String, ApprovalCtrlProps> meta) {
        ApprovalCtrlProps m = meta.get(k);
        return m == null ? ApprovalCustomTypeMapping.defaultName(k) : m.name();
    }

    /** 根对象解析 (失败统一 APR-1099 格式文案) */
    private static Map<String, Object> readRoot(String rawExt) {
        try {
            return OaJsonb.readMap(rawExt);
        } catch (RuntimeException e) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalConstants.TEXT_CTRL_EXT_INVALID);
        }
    }
}
