package com.jc.oa.hros.approval.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeView;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 审批域读映射 (流程模板段; 红线 E20: 纯函数单向 entity→view)。
 */
public final class ApprovalCustomTypeMapping {

    private ApprovalCustomTypeMapping() {
    }

    /**
     * 模板行视图 (列表/写端点回显共用): 通用控件走 controls/meta; 组件行 (预设行与绑定了
     * 组件的自定义行, 控件化刀2 起) fields 注入组件字段能力表 (ApprovalComponentEnum 单源,
     * DB 不存), meta = 组件字段设置 (改名回显; 锁死字段 required 恒 true) + 通用控件设置
     * 合并 —— 刀2 开预设行表单闸后组件行也能挂通用控件。
     */
    public static ApprovalCustomTypeView customTypeView(ApprovalCustomTypeEntity e) {
        ApprovalComponentEnum component = ApprovalComponentEnum.ofKey(e.getComponent());
        boolean preset = Boolean.TRUE.equals(e.getPreset());
        boolean enabled = !Boolean.FALSE.equals(e.getEnabled());
        boolean retired = Boolean.TRUE.equals(e.getRetired());
        List<String> controls = controlsOf(e.getExt());
        Map<String, ApprovalCtrlProps> meta = new LinkedHashMap<>();
        if (component != null) {
            meta.putAll(componentMetaOf(e.getExt(), component));
        }
        meta.putAll(metaOf(e.getExt(), controls));
        return new ApprovalCustomTypeView(e.getId(), e.getFormType(),
                e.getName() == null ? OaConstants.EMPTY : e.getName(),
                e.getRemark() == null ? OaConstants.EMPTY : e.getRemark(),
                enabled,
                controls, meta, component == null ? null : component.key(), preset, e.getSort(),
                component == null ? List.of() : fieldViews(component),
                controlsFirstOf(e.getExt()),
                launchableOf(e.getFormType(), enabled, e.getApplyHidden(), retired),
                retired,
                endRequiredOf(e.getFormType()));
    }

    /** 发起清单判据 (V269 单源 + V279 退役): 退役恒 false (visible-only 闸, 与提交口无关);
     *  自建型 (2000+) = 行启用; 预设型 = 未停发 (apply_hidden 取反, 缺列/存量行 FALSE = 可发起)。
     *  停用 enabled 对预设行只是设计器展示态, 不进此式 */
    public static boolean launchableOf(Integer formType, boolean enabled, Boolean applyHidden,
            boolean retired) {
        if (retired) {
            return false;
        }
        return formType != null && formType >= ApprovalConstants.CUSTOM_TYPE_BASE
                ? enabled && !Boolean.TRUE.equals(applyHidden)
                : !Boolean.TRUE.equals(applyHidden);
    }

    /** 结束日期必填 (ApprovalTypeEnum 单源; 纯自定义型/未登记码恒 false = 起止不自带) */
    public static boolean endRequiredOf(Integer formType) {
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(formType);
        return type != null && type.endDateRequired();
    }

    /** ext.controlsFirst 折出 (控件区在业务字段组之前; 只有显式 true 才 true, 缺 ext/缺键/
     *  形状不识别/存量行 = false —— 宽容折默认与 controlsOf 缺键同风格) */
    public static boolean controlsFirstOf(String ext) {
        if (!OaTexts.hasText(ext)) {
            return false;
        }
        return Boolean.TRUE.equals(
                OaJsonb.readMap(ext).get(ApprovalConstants.CUSTOM_EXT_KEY_CONTROLS_FIRST));
    }

    /** ext.controls 折出 (缺 ext/缺键/形状不识别 = 存量口径 [amount]; 未知控件值原样透传,
     *  值域闸在保存口)。维度预设推导 (FlowDefWriteService.presetOf) 与发起金额控件闸
     *  (CustomTypeWriteService.amountEnabled) 共用此单源; 预设行走 componentMetaOf 不经此 */
    public static List<String> controlsOf(String ext) {
        if (!OaTexts.hasText(ext)) {
            return List.of(ApprovalConstants.CUSTOM_CONTROL_AMOUNT);
        }
        Object controls = OaJsonb.readMap(ext).get(ApprovalConstants.CUSTOM_EXT_KEY_CONTROLS);
        if (!(controls instanceof List<?> list)) {
            return List.of(ApprovalConstants.CUSTOM_CONTROL_AMOUNT);
        }
        return list.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }

    /** ext.controls 里 lines 实例 children 是否含金额列 (段 B: 发起金额闸放行与合计覆盖
     *  判据; 无 lines/children 形状不识别 = false) */
    public static boolean linesAmountOn(String ext) {
        if (!OaTexts.hasText(ext)) {
            return false;
        }
        List<String> controls = controlsOf(ext);
        for (String key : controls) {
            if (!ApprovalCtrlConstants.CUSTOM_CONTROL_LINES.equals(typeOf(key))) {
                continue;
            }
            ApprovalCtrlProps m = metaOf(ext, controls).get(key);
            if (m != null && m.children() != null) {
                for (ApprovalCtrlProps.Child c : m.children()) {
                    if (ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(typeOf(OaTexts.text(c.t())))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * ext.meta 折出并归一 (只出 controls 内的键; 缺名折默认名, required 缺省 false,
     * hint/content 缺折空串)。发起弹窗词表与设计器回显共用; 服务端快照命名 (ctrls.n) 同源。
     */
    public static Map<String, ApprovalCtrlProps> metaOf(String ext, List<String> controls) {
        Map<String, ApprovalCtrlProps> raw = rawMetaOf(ext);
        Map<String, ApprovalCtrlProps> normalized = new LinkedHashMap<>();
        for (String key : controls) {
            ApprovalCtrlProps m = raw.get(key);
            String name = m == null || !OaTexts.hasText(m.name())
                    ? defaultName(key) : OaTexts.text(OaTexts.trim(m.name()));
            normalized.put(key, new ApprovalCtrlProps(name,
                    m != null && Boolean.TRUE.equals(m.required()),
                    m == null || m.hint() == null ? OaConstants.EMPTY : OaTexts.text(m.hint()),
                    m == null || m.content() == null ? OaConstants.EMPTY : OaTexts.text(m.content()),
                    m == null ? null : m.dictType(),
                    m == null ? null : m.maxFiles(),
                    m == null ? null : m.children()));
        }
        return normalized;
    }

    /**
     * 预设组件行 meta 折出 (控件化刀1): 只出枚举字段键, 缺名折枚举默认名 (非 defaultName ——
     * 组件字段默认名单源在枚举), 锁死字段 required 恒 true, 其余可勾 (raw 缺省 false)。
     */
    public static Map<String, ApprovalCtrlProps> componentMetaOf(String ext,
            ApprovalComponentEnum component) {
        Map<String, ApprovalCtrlProps> raw = rawMetaOf(ext);
        Map<String, ApprovalCtrlProps> normalized = new LinkedHashMap<>();
        for (ApprovalComponentEnum.ComponentField f : component.fields()) {
            ApprovalCtrlProps m = raw.get(f.key());
            String name = m == null || !OaTexts.hasText(m.name())
                    ? f.name() : OaTexts.text(OaTexts.trim(m.name()));
            normalized.put(f.key(), new ApprovalCtrlProps(name,
                    f.requiredLocked() || (m != null && Boolean.TRUE.equals(m.required())),
                    m == null || m.hint() == null ? OaConstants.EMPTY : OaTexts.text(m.hint()),
                    m == null || m.content() == null ? OaConstants.EMPTY : OaTexts.text(m.content()),
                    m == null ? null : m.dictType(),
                    m == null ? null : m.maxFiles(),
                    m == null ? null : m.children()));
        }
        return normalized;
    }

    /** raw ext.meta 折 Map (形状不识别 = 空; 值非对象条目丢弃, 归一时按缺省补) */
    private static Map<String, ApprovalCtrlProps> rawMetaOf(String ext) {
        if (!OaTexts.hasText(ext)) {
            return Map.of();
        }
        return metaMapOf(OaJsonb.readMap(ext).get(ApprovalConstants.CUSTOM_EXT_KEY_META));
    }

    private static Map<String, ApprovalCtrlProps> metaMapOf(Object meta) {
        if (!(meta instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, ApprovalCtrlProps> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() instanceof String key && entry.getValue() instanceof Map<?, ?> value) {
                out.put(key, new ApprovalCtrlProps(
                        value.get(ApprovalConstants.CTRL_META_KEY_NAME) instanceof String n ? n : null,
                        value.get(ApprovalConstants.CTRL_META_KEY_REQUIRED) instanceof Boolean r ? r : null,
                        value.get(ApprovalConstants.CTRL_META_KEY_HINT) instanceof String h ? h : null,
                        value.get(ApprovalConstants.CTRL_META_KEY_CONTENT) instanceof String c ? c : null,
                        value.get(ApprovalCtrlConstants.CTRL_META_KEY_DICT_TYPE) instanceof String d ? d : null,
                        value.get(ApprovalCtrlConstants.CTRL_META_KEY_MAX_FILES) instanceof Number f
                                ? f.intValue() : null,
                        childrenOf(value.get(ApprovalCtrlConstants.CTRL_META_KEY_CHILDREN))));
            }
        }
        return out;
    }

    /** ext.meta 条目 children 折列表 (形状不识别 = null; 条目子形状闸在保存口) */
    private static List<ApprovalCtrlProps.Child> childrenOf(Object raw) {
        if (!(raw instanceof List<?> rows)) {
            return null;
        }
        List<ApprovalCtrlProps.Child> out = new ArrayList<>();
        for (Object row : rows) {
            if (row instanceof Map<?, ?> c) {
                out.add(childOf(c));
            }
        }
        return out;
    }

    private static ApprovalCtrlProps.Child childOf(Map<?, ?> c) {
        return new ApprovalCtrlProps.Child(
                c.get(ApprovalCtrlConstants.CTRL_META_KEY_CHILD_TYPE) instanceof String t ? t : null,
                c.get(ApprovalConstants.CTRL_META_KEY_NAME) instanceof String n ? n : null,
                c.get(ApprovalConstants.CTRL_META_KEY_REQUIRED) instanceof Boolean r ? r : null,
                c.get(ApprovalCtrlConstants.CTRL_META_KEY_DICT_TYPE) instanceof String d ? d : null,
                c.get(ApprovalCtrlConstants.CTRL_META_KEY_MAX_FILES) instanceof Number f
                        ? f.intValue() : null);
    }

    /** 组件字段能力表 → 视图条目 (存储序保持) */
    private static List<ApprovalCustomTypeView.ComponentFieldView> fieldViews(
            ApprovalComponentEnum component) {
        return component.fields().stream()
                .map(f -> new ApprovalCustomTypeView.ComponentFieldView(f.key(), f.name(),
                        f.renameable(), f.requiredLocked(), f.input()))
                .toList();
    }

    /** 控件实例 id → 类型键 (# 前段; 裸键 = 首例与存量键一致)。保存闸/发起闸/快照 t
     *  共用的类型分派单源; web 词表 ctrlTypeId 同式镜像。 */
    public static String typeOf(String instanceId) {
        int at = instanceId.indexOf(ApprovalCtrlConstants.INSTANCE_SEP);
        return at < 0 ? instanceId : instanceId.substring(0, at);
    }

    /** 控件实例 id 序号 (裸键 = 1; 非规范整数 = 0 防御, 形状闸在保存口) */
    private static int seqOf(String instanceId) {
        int at = instanceId.indexOf(ApprovalCtrlConstants.INSTANCE_SEP);
        if (at < 0) {
            return 1;
        }
        String suffix = instanceId.substring(at + 1);
        Integer n = OaTexts.intOr(OaTexts.text(OaTexts.trim(suffix)), null);
        return n != null && n >= 2 && n <= ApprovalCtrlConstants.INSTANCE_SEQ_MAX
                && String.valueOf(n).equals(suffix) ? n : 0;
    }

    /** 控件实例 id 形状闸 (保存口; 裸键合法, 序号须 2..99 规范十进制) */
    public static boolean validInstance(String instanceId) {
        return seqOf(instanceId) > 0;
    }

    /** 控件实例 id → 默认控件名 (类型查表; 序号 ≥2 尾号区分同型多实例; web 词表同值镜像) */
    public static String defaultName(String instanceId) {
        String base = switch (typeOf(instanceId)) {
            case ApprovalConstants.CUSTOM_CONTROL_AMOUNT -> ApprovalConstants.TEXT_CTRL_NAME_AMOUNT;
            case ApprovalConstants.CUSTOM_CONTROL_TEXT -> ApprovalConstants.TEXT_CTRL_NAME_TEXT;
            case ApprovalConstants.CUSTOM_CONTROL_TEXTAREA -> ApprovalConstants.TEXT_CTRL_NAME_TEXTAREA;
            case ApprovalConstants.CUSTOM_CONTROL_NUMBER -> ApprovalConstants.TEXT_CTRL_NAME_NUMBER;
            case ApprovalConstants.CUSTOM_CONTROL_DATE -> ApprovalConstants.TEXT_CTRL_NAME_DATE;
            case ApprovalConstants.CUSTOM_CONTROL_NOTE -> ApprovalConstants.TEXT_CTRL_NAME_NOTE;
            case ApprovalConstants.CUSTOM_CONTROL_MEMBER -> ApprovalConstants.TEXT_CTRL_NAME_MEMBER;
            case ApprovalConstants.CUSTOM_CONTROL_DEPT -> ApprovalConstants.TEXT_CTRL_NAME_DEPT;
            case ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE -> ApprovalConstants.TEXT_CTRL_NAME_LEAVE_TYPE;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK -> ApprovalCtrlConstants.TEXT_CTRL_NAME_DICT_PICK;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_ATTACH -> ApprovalCtrlConstants.TEXT_CTRL_NAME_ATTACH;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_LINES -> ApprovalCtrlConstants.TEXT_CTRL_NAME_LINES;
            case ApprovalCtrlConstants.LINES_CHILD_ASSET -> ApprovalCtrlConstants.TEXT_CTRL_NAME_ASSET;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_PROJECT -> ApprovalCtrlConstants.TEXT_CTRL_NAME_PROJECT;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_CO_ACCOUNT -> ApprovalCtrlConstants.TEXT_CTRL_NAME_CO_ACCOUNT;
            case ApprovalCtrlConstants.CUSTOM_CONTROL_BASE -> ApprovalCtrlConstants.TEXT_CTRL_NAME_BASE;
            default -> instanceId;
        };
        int seq = seqOf(instanceId);
        return seq > 1 ? base + seq : base;
    }
}
