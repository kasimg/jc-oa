package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.util.Map;
import java.util.Set;

/**
 * 内置型组件描述字段必填闸 (审批表单与流程整理 v5 切片 C, D6 范围收敛): 设计器给组件
 * 描述字段勾必填 (模板行 ext.meta.required) 时, 发起口拦空值 —— 白名单按 form_type 圈定
 * (请假类型 / 原单号 / 归还说明 / 送修厂商 / 费用预估), 只收「用户实际填写且当前无业务
 * 必填闸」字段: 离职 leaveType/leaveReason 由服务端定值、requiredLocked 字段由既有业务
 * 校验负责, 均不进闸; 租借 41 use 也不进 (发起页无该输入, 入闸会把租借提交全堵死)。
 * 未填 = 与控件必填同句 APR-1099「请填写「字段名」」(改名上屏)。只读、无注入、纯静态。
 */
public final class ApprovalComponentFieldGate {

    /** 各型收闸字段键 (白名单 = 防误闸离职/日期等由业务或服务端定值的字段) */
    private static final Map<Integer, Set<String>> FIELD_KEYS = Map.of(
            ApprovalTypeEnum.LEAVE.code(),
                    Set.of(ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE),
            ApprovalTypeEnum.CANCEL_LEAVE.code(),
                    Set.of(ApprovalCtrlConstants.COMPONENT_FIELD_ORIGIN_FORM_ID),
            ApprovalTypeEnum.ASSET_RETURN.code(),
                    Set.of(ApprovalCtrlConstants.COMPONENT_FIELD_NOTE),
            ApprovalTypeEnum.ASSET_REPAIR.code(),
                    Set.of(ApprovalCtrlConstants.COMPONENT_FIELD_VENDOR,
                            ApprovalCtrlConstants.COMPONENT_FIELD_FEE));

    private ApprovalComponentFieldGate() {
    }

    /**
     * @param row 模板行 (CustomTypeWriteService.byType 产物; null = 无行, 不拦)
     * @param formType 内置审批类型码
     * @param req 发起载荷 (请假类型走顶层列)
     * @param mergedExt builtinExt 落好的 ext 原文 (其余字段键取同名键)
     */
    public static void check(ApprovalCustomTypeEntity row, int formType, ApprovalApplyRequest req,
            String mergedExt) {
        ApprovalComponentEnum component = ApprovalComponentEnum.ofCode(formType);
        Set<String> keys = FIELD_KEYS.get(formType);
        if (row == null || component == null || keys == null) {
            return;
        }
        Map<String, ApprovalCtrlProps> meta =
                ApprovalCustomTypeMapping.componentMetaOf(row.getExt(), component);
        for (String key : keys) {
            ApprovalCtrlProps ctrl = meta.get(key);
            if (ctrl == null || !Boolean.TRUE.equals(ctrl.required())
                    || filled(key, req, mergedExt)) {
                continue;
            }
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalConstants.TEXT_CTRL_REQUIRED, ctrl.name()));
        }
    }

    /** 字段已填判: 请假类型 = 顶层列非 null 且非 0 (0 = 不归假种哨兵); 其余 = ext 同名键非空白 */
    private static boolean filled(String key, ApprovalApplyRequest req, String mergedExt) {
        if (ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE.equals(key)) {
            return req.leaveType() != null && req.leaveType() != 0;
        }
        if (!OaTexts.hasText(mergedExt)) {
            return false;
        }
        Object value = OaJsonb.readMap(mergedExt).get(key);
        return value != null && OaTexts.hasText(String.valueOf(value));
    }
}