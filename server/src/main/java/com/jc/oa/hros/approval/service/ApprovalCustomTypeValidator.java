package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.dto.ApprovalMetaNormalizeProps;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.mapper.ApprovalCustomTypeMapper;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 自定义审批类型规则闸 (红线 I 节 24: 多行规则判断外置): id 定位/删除位/控件键/meta
 * 归一闸/组件绑定闸。meta 归一簇已拆入 ApprovalCustomTypeMetaNormalizer (PMD 类级
 * CC 82>80 拆件, 行为不变), 本类保留委托入口。错误出口全走 ApprovalErrorCode, 闸序
 * 与原 service 方法体内判断顺序一致。
 */
@Component
@RequiredArgsConstructor
public class ApprovalCustomTypeValidator {

    private final ApprovalCustomTypeMapper mapper;
    private final ApprovalCustomTypeMetaNormalizer metaNormalizer;

    /** id 定位闸 (rename/toggle/delete 共用): 解析失败或行不存在一律 CUSTOM_TYPE_INVALID */
    public ApprovalCustomTypeEntity requireById(String id) {
        Long pk = OrgIdUtils.parseOrNull(OaTexts.text(OaTexts.trim(id)));
        ApprovalCustomTypeEntity entity = pk == null ? null : mapper.selectById(pk);
        if (entity == null) {
            throw ApprovalErrorCode.CUSTOM_TYPE_INVALID.of();
        }
        return entity;
    }

    /** form_type 定位闸 (刀3 排序口): 无未删行拒 APR-1133 (幽灵行/已删行) */
    public ApprovalCustomTypeEntity requireByType(Integer formType) {
        ApprovalCustomTypeEntity entity = mapper.byType(formType);
        if (entity == null) {
            throw ApprovalErrorCode.CUSTOM_TYPE_SORT_ROW_MISSING.of(formType);
        }
        return entity;
    }

    /**
     * 发起停发闸 (审批发起单源化刀 V269): 类型行 apply_hidden=true 一律拒 —— 内置码与
     * 2000+ 统一一处判 (隐藏不按码表排除, 查同表行; 缺行/存量库 = 视作可发起不拦)。
     * 只由「用户直投」口 (HTTP apply / 重提) 调用; 业务模块受控发起 (跨域窄门面
     * ApprovalApplyWriteService) 不过本闸 —— 薪酬三型 100/101/103 发起入口在薪酬模块。
     */
    public void checkApplyHidden(Integer formType) {
        ApprovalCustomTypeEntity row = formType == null ? null : mapper.byType(formType);
        if (row != null && Boolean.TRUE.equals(row.getApplyHidden())) {
            throw ApprovalErrorCode.TYPE_APPLY_HIDDEN.of();
        }
    }

    /** 删除闸: 预设组件行拒 (APR-1101, 只可停用); 该型已有审批单拒 (APR-1096, 含历史/已删单据) */
    public void checkDeletable(ApprovalCustomTypeEntity entity) {
        if (Boolean.TRUE.equals(entity.getPreset())) {
            throw ApprovalErrorCode.PRESET_UNDELETABLE.of();
        }
        if (mapper.formCountOfType(entity.getFormType()) > 0) {
            throw ApprovalErrorCode.CUSTOM_TYPE_HAS_FORMS.of();
        }
    }

    /**
     * 控件实例键闸 (多实例刀): # 前段类型须在控件池 (未知显式拒), 形状须合法 (裸键或
     * <type>#2..99 规范序号); 恒单实例型 (金额走列 / 条件维按键 / 段 B 新五件) 续例即拒
     * 带人话; 组件字段同键禁并存 (leaveType/note 裸键双身份, 读侧折叠会串)。
     */
    public void checkControlKey(ApprovalComponentEnum component, String control) {
        String type = ApprovalCustomTypeMapping.typeOf(control);
        if (!ApprovalConstants.CUSTOM_CONTROL_POOL.contains(type)
                || !ApprovalCustomTypeMapping.validInstance(control)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CUSTOM_CONTROL_UNKNOWN, control));
        }
        if (!control.equals(type) && ApprovalCtrlConstants.singleInstance(type)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_CTRL_SINGLE_INSTANCE,
                    ApprovalCustomTypeMapping.defaultName(type)));
        }
        if (ApprovalCustomTypeMetaNormalizer.isFieldKey(component, control)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_COMPONENT_DUP_FIELD, control));
        }
    }

    /** meta 整体闸+归一 (writeForm 委托, 逐条目保序), 闸细节见 ApprovalCustomTypeMetaNormalizer */
    public ApprovalMetaNormalizeProps normalizeMetaMap(Set<String> controls,
            ApprovalComponentEnum component, Map<String, ApprovalCtrlProps> meta) {
        return metaNormalizer.normalizeMetaMap(controls, component, meta);
    }

    /** note 闸 (说明内容必配, 长度闸在归一内), 闸细节见 ApprovalCustomTypeMetaNormalizer */
    public void requireNoteContent(Set<String> controls, Map<String, ApprovalCtrlProps> meta) {
        metaNormalizer.requireNoteContent(controls, meta);
    }

    /** 控件区位置闸 (控件排序刀): true 须有控件区 (无 = 移无可移) 且绑着业务字段组
     *  (纯自定义型没有字段组可越); false/null 恒放行 (存量形状) */
    public void checkControlsFirst(Boolean controlsFirst, boolean hasControls,
            ApprovalComponentEnum component) {
        if (!Boolean.TRUE.equals(controlsFirst)) {
            return;
        }
        if (!hasControls) {
            throw ApprovalErrorCode.CTRL_INVALID.of(ApprovalConstants.TEXT_CONTROLS_FIRST_EMPTY);
        }
        if (component == null) {
            throw ApprovalErrorCode.CTRL_INVALID.of(
                    ApprovalConstants.TEXT_CONTROLS_FIRST_NO_COMPONENT);
        }
    }

    /** 解绑闸 (component 传空串): 预设行解绑拒 (APR-1102, 绑定恒定) */
    public void checkUnbindAllowed(boolean preset) {
        if (preset) {
            throw ApprovalErrorCode.COMPONENT_LOCKED.of();
        }
    }

    /** 组件键闸: 须在 19 组件注册表, 回解析枚举 */
    public ApprovalComponentEnum checkComponentKey(String key) {
        ApprovalComponentEnum next = ApprovalComponentEnum.ofKey(key);
        if (next == null) {
            throw ApprovalErrorCode.COMPONENT_INVALID.of(String.format(
                    ApprovalConstants.TEXT_COMPONENT_INVALID, key));
        }
        return next;
    }

    /** 预设行绑定闸: 绑定恒定, 换绑/解绑一律拒 (APR-1102) */
    public void checkPresetBindKept(ApprovalComponentEnum bound, ApprovalComponentEnum next) {
        if (bound == null || !bound.key().equals(next.key())) {
            throw ApprovalErrorCode.COMPONENT_LOCKED.of();
        }
    }

    /** 自定义行重绑闸: 已绑时不支持直换 (先解后绑) */
    public void checkRebindBlocked(ApprovalComponentEnum bound, ApprovalComponentEnum next) {
        if (bound != null && !bound.key().equals(next.key())) {
            throw ApprovalErrorCode.COMPONENT_LOCKED.of();
        }
    }

    /**
     * 预设行类型名锁死闸 (D6/APR-1148): 归一后新名 ≠ 行现有名即拒 —— 名称以代码枚举为准
     * (库行同名同步); 字段名/required/提示与通用控件增删照旧放行, 本闸只管类型 name。
     */
    public void checkPresetNameKept(boolean preset, String currentName, String rawName) {
        if (!preset) {
            return;
        }
        String next = OaTexts.text(OaTexts.trim(rawName));
        if (!next.equals(OaTexts.text(currentName))) {
            throw ApprovalErrorCode.PRESET_NAME_LOCKED.of();
        }
    }
}
