package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeSortRequest;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.mapper.ApprovalCustomTypeMapper;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 自定义审批类型写服务 (V170 建; V172 扩 controls; 刀3 扩 meta 控件设置): 新建
 * (form_type 服务端 2000 起发号, 含软删行占位防码复用) / 改名备注 / 启停 (停用 = 不可再
 * 发起) / 删除 (该型已有审批单拒删 APR-1096, 引导走停用)。表单 ext = {"controls":[...],
 * "meta":{...}} 整体替换式保存 (controls null = 表单不动); controlsFirst 仅 true 时落键
 * (控件区排在业务字段组之前, false/缺省省略保形状稳定)。类型名是列表 formTypeText
 * 的动态源 (ApprovalMapping.formView 带 customNames 消费)。
 */
@Service
@RequiredArgsConstructor
public class ApprovalCustomTypeWriteService {

    private final ApprovalCustomTypeMapper mapper;
    private final ApprovalQueryService queryService;
    private final ApprovalCustomTypeValidator customTypeValidator;
    private final ApprovalCtrlPropsValidator ctrlPropsValidator;

    /** 全量行 (启用+停用; 画布 chips/发起下拉消费, 停用型展示态由调用方闸) */
    @Transactional(readOnly = true)
    public List<ApprovalCustomTypeEntity> listAll() {
        return mapper.listAll();
    }

    /** 按 form_type 取未删行 (flowdef 保存口放行 / 发起闸共用) */
    @Transactional(readOnly = true)
    public ApprovalCustomTypeEntity byType(Integer formType) {
        return mapper.byType(formType);
    }

    /** 新建: 发号 + 落行, 回库行 (controls null = 空表单 —— 不预置金额控件, 免得与明细金额列
     *  一加就撞保存口互斥闸; component 三态同 rename —— 新建即可绑定组件, null = 纯自定义;
     *  controlsFirst 同 rename (仅 true 落键, 空控件区/无组件时拒); preset 恒否, DB 缺省不回读
     *  防误折) */
    @Transactional
    public ApprovalCustomTypeEntity create(String name, String remark, List<String> controls,
            Map<String, ApprovalCtrlProps> meta, Boolean controlsFirst, String component) {
        ApprovalCustomTypeEntity entity = new ApprovalCustomTypeEntity();
        entity.setFormType(mapper.nextFormType());
        applyName(entity, name, remark);
        applyComponent(entity, false, null, component);
        entity.setExt(writeForm(controls == null ? List.of() : controls, meta,
                ApprovalComponentEnum.ofKey(entity.getComponent()), entity.getFormType(),
                controlsFirst));
        entity.setEnabled(true);
        entity.setPreset(false);
        mapper.insert(entity);
        return entity;
    }

    /** 改名/备注/表单/组件绑定: id 定位, 回库行。controls null = 表单不动 (只动名字备注/
     *  绑定, controlsFirst 一并忽略); 控件化刀2 开预设行表单闸 —— 预设行可改组件字段名
     *  (能力表白名单) 与增删通用控件, 组件身份与删除仍锁 (APR-1102 / APR-1101); v4 D6 预设行
     *  类型 name 锁死 (APR-1148, 名称以企微为准), 字段名/控件编辑照旧放行。component
     *  三态见 SaveRequest: null 不动 / 空串解绑 (仅自定义行) / 键绑定 (已绑即拒换)。 */
    @Transactional
    public ApprovalCustomTypeEntity rename(String id, String name, String remark,
            List<String> controls, Map<String, ApprovalCtrlProps> meta, Boolean controlsFirst,
            String component) {
        ApprovalCustomTypeEntity entity = customTypeValidator.requireById(id);
        boolean preset = Boolean.TRUE.equals(entity.getPreset());
        applyComponent(entity, preset, ApprovalComponentEnum.ofKey(entity.getComponent()), component);
        customTypeValidator.checkPresetNameKept(preset, entity.getName(), name);
        applyName(entity, name, remark);
        if (controls != null) {
            entity.setExt(writeForm(controls, meta,
                    ApprovalComponentEnum.ofKey(entity.getComponent()), entity.getFormType(),
                    controlsFirst));
        }
        mapper.updateById(entity);
        return entity;
    }

    /** 启停: 停用只闸新发起 (发起闸 ApprovalFactory), 存量单与流程定义不受影响 */
    @Transactional
    public ApprovalCustomTypeEntity toggle(String id, boolean enabled) {
        ApprovalCustomTypeEntity entity = customTypeValidator.requireById(id);
        entity.setEnabled(enabled);
        mapper.updateById(entity);
        return entity;
    }

    /** 删除: 预设组件行拒 (APR-1101, 只可停用); 有单拒 (含历史/已删单据 —— 码位被引用即
     *  不可删); 软删后码不复用 */
    @Transactional
    public ApprovalCustomTypeEntity delete(String id) {
        ApprovalCustomTypeEntity entity = customTypeValidator.requireById(id);
        customTypeValidator.checkDeletable(entity);
        mapper.deleteById(entity.getId());
        return entity;
    }

    /** 重排 (刀3): {formType, sort} 数组一次性落库 (同事务, 拖拽端全量 1..n); 行存在闸
     *  APR-1133 外置 Validator; 单列 updateSortByType 防 ALWAYS 策略误抹 component */
    @Transactional
    public void reorder(ApprovalCustomTypeSortRequest req) {
        for (ApprovalCustomTypeSortRequest.Item item : req.items()) {
            customTypeValidator.requireByType(item.formType());
            mapper.updateSortByType(item.formType(), item.sort());
        }
    }

    /** 发起闸 (ApprovalFactory 消费): 未删且启用才可发起 */
    @Transactional(readOnly = true)
    public boolean enabledExists(Integer formType) {
        ApprovalCustomTypeEntity entity = mapper.byType(formType);
        return entity != null && !Boolean.FALSE.equals(entity.getEnabled());
    }

    /** 该型表单是否启用金额控件 (发起闸 ApprovalFactory 消费; 缺行/缺 ext = 存量口径 true;
     *  折出单源 = ApprovalCustomTypeMapping.controlsOf) */
    @Transactional(readOnly = true)
    public boolean amountEnabled(Integer formType) {
        ApprovalCustomTypeEntity entity = mapper.byType(formType);
        return entity == null || ApprovalCustomTypeMapping.controlsOf(entity.getExt())
                .contains(ApprovalConstants.CUSTOM_CONTROL_AMOUNT);
    }

    /** 该型表单是否配了明细金额列 (段 B: lines 实例 children 含 amount; 发起金额闸放行
     *  与 lines 合计覆盖判据, 缺行 = false) */
    @Transactional(readOnly = true)
    public boolean linesAmountOn(Integer formType) {
        ApprovalCustomTypeEntity entity = mapper.byType(formType);
        return entity != null && ApprovalCustomTypeMapping.linesAmountOn(entity.getExt());
    }

    /** 名称/备注落列 (必填与长度闸单源 DTO @Valid: @NotBlank/@Size; 这里只收敛修剪) */
    private void applyName(ApprovalCustomTypeEntity entity, String name, String remark) {
        entity.setName(OaTexts.text(OaTexts.trim(name)));
        entity.setRemark(OaTexts.text(OaTexts.trim(remark)));
    }

    /**
     * 表单落 ext (刀3 单源, 保存与读回显共用映射; 控件化刀2 扩组件字段条目): controls
     * 去空去重保序, 值域闸九件控件池 (未知显式拒); meta 键二分 —— 组件字段键走能力闸
     * (锁名字段提交改名即拒 APR-1099 族), 其余须 ⊆ controls; 名称/提示/说明长度闸, 缺名
     * 折默认名 (读侧折), note 须配说明内容。controlsFirst 仅 true 落键 (false/缺省省略 =
     * 字段组在上, 存量形状稳定), true 时闸在 ApprovalCustomTypeValidator.checkControlsFirst (空控件区 / 纯自定义型)。
     * 重写整份 ext = 顺带剪掉已不在提交里的残键。
     */
    private String writeForm(List<String> controls, Map<String, ApprovalCtrlProps> meta,
            ApprovalComponentEnum component, int formType, Boolean controlsFirst) {
        Set<String> normalized = new LinkedHashSet<>();
        for (String raw : controls) {
            String control = OaTexts.text(OaTexts.trim(raw));
            if (control.isEmpty()) {
                continue;
            }
            customTypeValidator.checkControlKey(component, control);
            normalized.add(control);
        }
        customTypeValidator.checkControlsFirst(controlsFirst, !normalized.isEmpty(), component);
        Map<String, ApprovalCtrlProps> metaOut = customTypeValidator.normalizeMetaMap(
                normalized, component, meta).values();
        customTypeValidator.requireNoteContent(normalized, metaOut);
        ctrlPropsValidator.check(normalized, metaOut, formType);
        Map<String, Object> ext = new LinkedHashMap<>();
        ext.put(ApprovalConstants.CUSTOM_EXT_KEY_CONTROLS, List.copyOf(normalized));
        ext.put(ApprovalConstants.CUSTOM_EXT_KEY_META, metaOut);
        if (Boolean.TRUE.equals(controlsFirst)) {
            ext.put(ApprovalConstants.CUSTOM_EXT_KEY_CONTROLS_FIRST, Boolean.TRUE);
        }
        return OaJsonb.write(ext);
    }

    /**
     * 组件绑定落列 (component 三态): null = 不动; 空串 = 解绑 (组整体可移除, 仅自定义行);
     * 键 = 绑定 (须在 19 组件注册表)。预设行绑定恒定, 换绑/解绑一律拒 APR-1102; 自定义行
     * 已绑时不支持直换 (先解后绑)。解绑后 ext.meta 残留字段条目无害 —— 读侧仅按当前
     * 绑定折叠。
     */
    private void applyComponent(ApprovalCustomTypeEntity entity, boolean preset,
            ApprovalComponentEnum bound, String raw) {
        if (raw == null) {
            return;
        }
        String key = OaTexts.text(OaTexts.trim(raw));
        if (key.isEmpty()) {
            customTypeValidator.checkUnbindAllowed(preset);
            entity.setComponent(null);
            return;
        }
        ApprovalComponentEnum next = customTypeValidator.checkComponentKey(key);
        if (preset) {
            customTypeValidator.checkPresetBindKept(bound, next);
            return;
        }
        customTypeValidator.checkRebindBlocked(bound, next);
        entity.setComponent(next.key());
    }
}
