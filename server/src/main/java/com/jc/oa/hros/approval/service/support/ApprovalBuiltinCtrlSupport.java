package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.util.List;
import java.util.Map;

/**
 * 内置型 (1~103) 发起 ext 组装 (控件化刀: 内置型加通用控件): 模板行配了 controls → 与自定义型
 * 同链权威化 (合并式, 内置顶层键 place/workDate/punchedAt/originFormId/asset 等原样保留);
 * 未配 = 存量形状校验 + 原样透传 (逐字不变)。组件字段键剔掉 —— 由顶层列承载, 进 ctrls 就是
 * 同一值双轨重复, 快照消费侧会认错源。
 */
public final class ApprovalBuiltinCtrlSupport {

    private ApprovalBuiltinCtrlSupport() {
    }

    /**
     * @param row 模板行 (CustomTypeWriteService.byType 产物; null = 无行, 走存量透传)
     * @param formType 内置审批类型码
     * @param rawExt 请求 ext 原文 (可空)
     * @param binding 绑定控件存在性闸
     * @return 落库 ext 原文 (空 = null, 不写空对象)
     */
    public static String builtinExt(ApprovalCustomTypeEntity row, int formType, String rawExt,
            ApprovalCustomCtrlSupport.BindingChecker binding) {
        List<String> controls = row == null ? List.of()
                : componentFreeControls(ApprovalCustomTypeMapping.controlsOf(row.getExt()), formType);
        if (controls.isEmpty()) {
            if (OaTexts.hasText(rawExt)) {
                OaJsonb.readMap(rawExt);
                return OaTexts.text(rawExt);
            }
            return null;
        }
        Map<String, ApprovalCtrlProps> meta = ApprovalCustomTypeMapping.metaOf(row.getExt(), controls);
        return ApprovalCustomCtrlSupport.mergeInstanceExt(rawExt, controls, meta, binding);
    }

    /** 剔掉组件字段键 (按类型比, 覆盖 text#2 这类实例 id) */
    private static List<String> componentFreeControls(List<String> controls, int formType) {
        ApprovalComponentEnum component = ApprovalComponentEnum.ofCode(formType);
        if (component == null) {
            return controls;
        }
        List<String> fieldKeys = component.fields().stream()
                .map(ApprovalComponentEnum.ComponentField::key).toList();
        return controls.stream()
                .filter((k) -> !fieldKeys.contains(ApprovalCustomTypeMapping.typeOf(k)))
                .toList();
    }
}
