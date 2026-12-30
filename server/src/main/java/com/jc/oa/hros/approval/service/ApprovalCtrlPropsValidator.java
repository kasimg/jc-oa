package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.mapper.ApprovalSystemRefMapper;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.CollectionUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 段 B 控件 props 保存口闸 (从 ApprovalCustomTypeValidator 拆件, 300 行闸): dictPick
 * 须绑启用字典类型 (查库); lines children 白名单/去重/子名闸 + 子 dictPick 绑类型;
 * 互斥闸 —— lines 含金额列时不得并存顶层金额控件 (金额以明细合计回填 amount 列)。
 * 归一 (长度/上限夹取) 仍在类型 validator, 本组件只做带查库的规则闸。
 */
@Component
@RequiredArgsConstructor
public class ApprovalCtrlPropsValidator {

    private final ApprovalSystemRefMapper systemRefMapper;

    /** writeForm 委托入口 (meta = 归一后产物; formType = 落库目标型码, 判内置明细列锁) */
    public void check(Set<String> controls, Map<String, ApprovalCtrlProps> meta, int formType) {
        for (String control : controls) {
            checkOne(control, meta.get(control));
        }
        checkAmountConflict(controls, meta);
        if (formType == ApprovalCtrlConstants.PRESET_REIM_FORM_TYPE) {
            checkPresetReimLines(controls, meta);
        }
        if (formType == ApprovalCtrlConstants.PRESET_BASE_EXPENSE_FORM_TYPE) {
            checkPresetBaseExpenseControls(controls, meta);
        }
    }

    /** 单实例 props 闸 (dictPick/lines; 其余类型无查库 props) */
    private void checkOne(String control, ApprovalCtrlProps m) {
        String type = ApprovalCustomTypeMapping.typeOf(control);
        String name = m == null || !OaTexts.hasText(m.name())
                ? ApprovalCustomTypeMapping.defaultName(control) : m.name();
        if (ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK.equals(type)) {
            requireDictType(m == null ? null : m.dictType(), name);
        }
        if (ApprovalCtrlConstants.CUSTOM_CONTROL_LINES.equals(type)) {
            checkChildren(name, m == null ? null : m.children());
        }
    }

    /** dictPick 绑类型闸 (必配 + 启用类型存在, 顶层实例与 lines 子控件同口) */
    private void requireDictType(String dictType, String name) {
        if (!OaTexts.hasText(dictType)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalCtrlConstants.TEXT_CTRL_DICT_TYPE_REQUIRED);
        }
        if (!systemRefMapper.dictTypeEnabled(dictType)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_DICT_TYPE_INVALID, name));
        }
    }

    /** lines children 闸: 至少一个子控件 + 实例 key 形状/白名单 + 实例 key 唯一 + 名长度 +
     *  子 dictPick 绑类型 */
    private void checkChildren(String controlName, List<ApprovalCtrlProps.Child> children) {
        if (CollectionUtils.isEmpty(children)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_CHILD_EMPTY, controlName));
        }
        Set<String> seen = new HashSet<>();
        for (ApprovalCtrlProps.Child c : children) {
            checkChild(controlName, c, seen);
        }
    }

    /** 单子控件闸 (t = 实例 key: 首例裸键 / 续例 <type>#n; 类型分派一律 typeOf) */
    private void checkChild(String controlName, ApprovalCtrlProps.Child c, Set<String> seen) {
        String t = c.t();
        String type = t == null ? null : ApprovalCustomTypeMapping.typeOf(t);
        if (type == null || !ApprovalCtrlConstants.LINES_CHILD_POOL.contains(type)
                || !ApprovalCustomTypeMapping.validInstance(t)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_CHILD_UNKNOWN, controlName, OaTexts.text(t)));
        }
        // 单例三件 (金额/数字/资产) 只认裸键: 续例即拒
        if (!t.equals(type) && ApprovalCtrlConstants.LINES_CHILD_SINGLETON.contains(type)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_CHILD_SINGLETON,
                    ApprovalCustomTypeMapping.defaultName(type)));
        }
        String name = OaTexts.text(OaTexts.trim(c.name()));
        if (name.isEmpty()) {
            name = ApprovalCustomTypeMapping.defaultName(type);
        }
        if (!seen.add(t)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_CHILD_DUP, controlName, name));
        }
        if (name.length() > ApprovalConstants.CTRL_NAME_MAX) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_CHILD_NAME_OVER,
                    ApprovalConstants.CTRL_NAME_MAX));
        }
        if (ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK.equals(type)) {
            requireDictType(c.dictType(), name);
        }
    }

    /** 互斥闸: 顶层金额控件与任一明细金额列并存即拒 (保存口单点) */
    private void checkAmountConflict(Set<String> controls, Map<String, ApprovalCtrlProps> meta) {
        boolean topAmount = controls.stream().anyMatch((k) ->
                ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(ApprovalCustomTypeMapping.typeOf(k)));
        boolean linesAmount = controls.stream().anyMatch((k) ->
                ApprovalCtrlConstants.CUSTOM_CONTROL_LINES.equals(ApprovalCustomTypeMapping.typeOf(k))
                        && hasAmountColumn(meta.get(k)));
        if (topAmount && linesAmount) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalCtrlConstants.TEXT_CTRL_AMOUNT_CONFLICT);
        }
    }

    /** 该 lines 实例 children 是否含金额列 (按实例 key 类型判: 金额列单例, 裸键防御同式) */
    private boolean hasAmountColumn(ApprovalCtrlProps m) {
        if (m == null || m.children() == null) {
            return false;
        }
        return m.children().stream().anyMatch((c) ->
                ApprovalConstants.CUSTOM_CONTROL_AMOUNT.equals(
                        ApprovalCustomTypeMapping.typeOf(OaTexts.text(c.t()))));
    }

    /** 内置报销 (2100 preset) 明细列锁 (2026-11-13 拍板): 每个 lines 实例的 children 须与
     *  PRESET_REIM_LINES 逐列同形 (类型/列名/必填/字典绑定, 列序在内); 明细块整体缺失不在此
     *  闸 (块可整删再加回, 加回即固定结构)。 */
    private void checkPresetReimLines(Set<String> controls, Map<String, ApprovalCtrlProps> meta) {
        for (String control : controls) {
            if (!ApprovalCtrlConstants.CUSTOM_CONTROL_LINES.equals(
                    ApprovalCustomTypeMapping.typeOf(control))) {
                continue;
            }
            ApprovalCtrlProps m = meta.get(control);
            if (!samePresetChildren(m == null ? null : m.children())) {
                throw ApprovalErrorCode.CTRL_INVALID.of(
                        ApprovalCtrlConstants.TEXT_REIM_COLUMNS_LOCKED);
            }
        }
    }

    /** children 与内置列逐列同形 (空 = 不同形, 明细块至少一列由 checkChildren 另闸);
     *  比较用实例 key 原值 —— 内置五列均为首例裸键, 续例键 (如 date#2) 同判不同形;
     *  包级可见供单测直钉形状两向 */
    static boolean samePresetChildren(List<ApprovalCtrlProps.Child> children) {
        List<ApprovalCtrlConstants.PresetChild> preset = ApprovalCtrlConstants.PRESET_REIM_LINES;
        if (children == null || children.size() != preset.size()) {
            return false;
        }
        for (int i = 0; i < preset.size(); i++) {
            ApprovalCtrlProps.Child c = children.get(i);
            ApprovalCtrlConstants.PresetChild p = preset.get(i);
            String t = OaTexts.text(c.t());
            String type = ApprovalCustomTypeMapping.typeOf(t);
            String name = OaTexts.text(OaTexts.trim(c.name()));
            if (!p.t().equals(type)
                    || !t.equals(type)
                    || !p.name().equals(name)
                    || p.required() != Boolean.TRUE.equals(c.required())
                    || !OaTexts.text(OaTexts.trim(p.dictType()))
                            .equals(OaTexts.text(OaTexts.trim(c.dictType())))) {
                return false;
            }
        }
        return true;
    }

    /** 内置基地支出申请表 (2140 preset) 核心快照控件锁: 必需控件不可删, 分类字典绑定不可换 */
    private void checkPresetBaseExpenseControls(Set<String> controls, Map<String, ApprovalCtrlProps> meta) {
        if (!controls.containsAll(ApprovalCtrlConstants.PRESET_BASE_EXPENSE_CONTROLS)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(
                    ApprovalCtrlConstants.TEXT_BASE_EXPENSE_CONTROLS_LOCKED);
        }
        ApprovalCtrlProps catProps = meta.get(ApprovalCtrlConstants.CUSTOM_CONTROL_DICT_PICK);
        if (catProps == null || !ApprovalCtrlConstants.BASE_EXPENSE_CATEGORY_DICT_TYPE
                .equals(OaTexts.text(OaTexts.trim(catProps.dictType())))) {
            throw ApprovalErrorCode.CTRL_INVALID.of(
                    ApprovalCtrlConstants.TEXT_BASE_EXPENSE_CONTROLS_LOCKED);
        }
    }
}
