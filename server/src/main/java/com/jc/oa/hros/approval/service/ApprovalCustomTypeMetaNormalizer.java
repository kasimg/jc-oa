package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.dto.ApprovalMetaNormalizeProps;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

/**
 * 自定义审批类型 meta 归一簇 (从 ApprovalCustomTypeValidator 拆件, PMD 类级 CC 82>80:
 * 语义零改动): 组件字段键走字段条目闸, 其余键须 ⊆ 已启用控件; 名称/提示/说明长度闸,
 * 缺名折默认名 (读侧折), note 须配说明内容。错误出口全走 ApprovalErrorCode。
 */
@Component
public class ApprovalCustomTypeMetaNormalizer {

    /**
     * meta 整体闸+归一 (writeForm 委托, 逐条目保序): 组件字段键走字段条目闸, 其余键须
     * ⊆ 已启用控件 (未知/未启用同文案拒 —— 防设置悄悄失效); 名称/提示/说明长度闸,
     * 缺名折默认名 (读侧折), note 须配说明内容由调用方在归一后闸。
     */
    public ApprovalMetaNormalizeProps normalizeMetaMap(Set<String> controls,
            ApprovalComponentEnum component, Map<String, ApprovalCtrlProps> meta) {
        Map<String, ApprovalCtrlProps> metaOut = new LinkedHashMap<>();
        if (!CollectionUtils.isEmpty(meta)) {
            for (Map.Entry<String, ApprovalCtrlProps> entry : meta.entrySet()) {
                String key = OaTexts.text(OaTexts.trim(entry.getKey()));
                metaOut.put(isFieldKey(component, key)
                        ? key
                        : normalizeMetaKey(controls, key),
                        isFieldKey(component, key)
                                ? normalizeFieldMeta(component, key, entry.getValue())
                                : normalizeMeta(entry.getValue()));
            }
        }
        return new ApprovalMetaNormalizeProps(metaOut);
    }

    /** note 闸 (多实例刀: 说明文字可放多个, 每个实例启用即须各自配说明内容 —— 空文案控件
     *  无意义, 保存口拦; 长度闸已在 normalizeMeta) */
    public void requireNoteContent(Set<String> controls, Map<String, ApprovalCtrlProps> meta) {
        for (String control : controls) {
            if (!ApprovalConstants.CUSTOM_CONTROL_NOTE.equals(
                    ApprovalCustomTypeMapping.typeOf(control))) {
                continue;
            }
            ApprovalCtrlProps note = meta.get(control);
            if (note == null || !OaTexts.hasText(note.content())) {
                throw ApprovalErrorCode.CTRL_INVALID.of(
                        ApprovalConstants.TEXT_CTRL_NOTE_CONTENT_REQUIRED);
            }
        }
    }

    /** 键是否当前组件字段 (无组件恒否; meta 键二分依据) */
    static boolean isFieldKey(ApprovalComponentEnum component, String key) {
        if (component == null) {
            return false;
        }
        return component.fields().stream().anyMatch((f) -> f.key().equals(key));
    }

    /** meta 键闸: 须是已启用控件 (未知/未启用同文案拒) */
    private String normalizeMetaKey(Set<String> controls, String rawKey) {
        String key = OaTexts.text(OaTexts.trim(rawKey));
        if (!controls.contains(key)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CUSTOM_CONTROL_UNKNOWN, key));
        }
        return key;
    }

    /** 单条设置归一: 名修剪+长度闸+缺折默认名; 提示/说明长度闸 (content 非 note 不存);
     *  段 B: dictType 修剪透传 (存在性在 checkControlProps 查库), maxFiles 越界显式拒 */
    private ApprovalCtrlProps normalizeMeta(ApprovalCtrlProps m) {
        ApprovalCtrlProps src = m == null
                ? new ApprovalCtrlProps(null, null, null, null, null, null, null) : m;
        String name = OaTexts.text(OaTexts.trim(src.name()));
        if (name.length() > ApprovalConstants.CTRL_NAME_MAX) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_NAME_OVER, ApprovalConstants.CTRL_NAME_MAX));
        }
        String hint = OaTexts.text(OaTexts.trim(src.hint()));
        if (hint.length() > ApprovalConstants.CTRL_HINT_MAX) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_HINT_OVER, ApprovalConstants.CTRL_HINT_MAX));
        }
        String content = OaTexts.text(OaTexts.trim(src.content()));
        if (content.length() > ApprovalConstants.CTRL_CONTENT_MAX) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_CONTENT_OVER, ApprovalConstants.CTRL_CONTENT_MAX));
        }
        return new ApprovalCtrlProps(name, src.required(), hint, content,
                OaTexts.blankToNull(src.dictType()), normalizeMaxFiles(src.maxFiles()),
                normalizeChildren(src.children()));
    }

    /** attach 上限归一 (null = 读侧折默认; 非空须 1..全局天花板) */
    private Integer normalizeMaxFiles(Integer maxFiles) {
        if (maxFiles == null) {
            return null;
        }
        if (maxFiles < 1 || maxFiles > ApprovalConstants.ATTACH_MAX_FILES) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_ATTACH_OVER_RANGE,
                    ApprovalConstants.ATTACH_MAX_FILES));
        }
        return maxFiles;
    }

    /** lines children 逐条归一 (t/name/dictType 修剪, maxFiles 复用顶层同闸; 白名单与
     *  去重/必配闸在 checkControlProps —— 与 dictPick 存在性查库同口) */
    private List<ApprovalCtrlProps.Child> normalizeChildren(List<ApprovalCtrlProps.Child> src) {
        if (src == null) {
            return null;
        }
        List<ApprovalCtrlProps.Child> out = new ArrayList<>();
        for (ApprovalCtrlProps.Child c : src) {
            out.add(new ApprovalCtrlProps.Child(
                    OaTexts.blankToNull(c.t()), OaTexts.text(OaTexts.trim(c.name())),
                    c.required(), OaTexts.blankToNull(c.dictType()),
                    normalizeMaxFiles(c.maxFiles())));
        }
        return out;
    }

    /**
     * 组件字段条目归一: 长度闸与通用条目同规; 锁名字段 (renameable = false) 提交非空名
     * 即拒 —— 读侧折名时 raw 名优先, 不闸则能力表形同虚设。必填/提示宽松 (读侧锁死折算)。
     */
    private ApprovalCtrlProps normalizeFieldMeta(ApprovalComponentEnum component, String key,
            ApprovalCtrlProps m) {
        ApprovalComponentEnum.ComponentField field = component.fields().stream()
                .filter((f) -> f.key().equals(key)).findFirst().orElseThrow();
        ApprovalCtrlProps normalized = normalizeMeta(m);
        if (!field.renameable() && OaTexts.hasText(normalized.name())) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_COMPONENT_FIELD_NAME_LOCKED, field.name()));
        }
        return normalized;
    }
}