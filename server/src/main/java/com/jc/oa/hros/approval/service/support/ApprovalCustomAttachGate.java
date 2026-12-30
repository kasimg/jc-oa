package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.ApprovalProps;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审批单附件落地闸 (从 ApprovalFactory 拆件, 300 行闸; 段 B 控件驱动):
 * 内置 19 型走 applyBuiltin (全局个数上限 + path 首段闸, 行为不变); 自定义型走
 * applyCustom —— 模板配了 attach 控件才收附件 (必填拦截与数量上限按控件配置, 服务端
 * 权威), 模板没有 = 附件区不存在, 请求带的附件静默忽略 (存量在途单重提 UI 不出附件区,
 * 旧附件不再随单落库)。
 */
@Component
@RequiredArgsConstructor
public class ApprovalCustomAttachGate {

    /** 结构上限 (全局附件数; oa.approval.*) */
    private final ApprovalProps approvalProps;

    /** 内置型 (与历史行为逐字节一致) */
    public void applyBuiltin(ApprovalFormEntity f,
            List<ApprovalApplyRequest.AttachmentInput> attachments) {
        List<ApprovalApplyRequest.AttachmentInput> list =
                attachments == null ? List.of() : attachments;
        if (list.size() > approvalProps.attachMaxFiles()) {
            throw ApprovalErrorCode.ATTACH_INVALID.of(String.format(
                    ApprovalConstants.TEXT_ATTACH_OVER, approvalProps.attachMaxFiles()));
        }
        for (ApprovalApplyRequest.AttachmentInput a : list) {
            if (a == null || !OaTexts.hasText(a.name()) || !OaTexts.hasText(a.path())
                    || !a.path().startsWith(ApprovalConstants.ATTACH_PATH_PREFIX)) {
                throw ApprovalErrorCode.ATTACH_INVALID.of(String.format(
                        ApprovalConstants.TEXT_ATTACH_PATH_INVALID,
                        OaTexts.text(a == null ? OaConstants.EMPTY : a.name())));
            }
        }
        if (!list.isEmpty()) {
            f.setAttachments(OaJsonb.write(list));
        }
    }

    /** 自定义型 (controls/meta = 归一产物; ctrl = 该型 attach 控件设置, null = 未配) */
    public void applyCustom(ApprovalFormEntity f, List<String> controls,
            Map<String, ApprovalCtrlProps> meta,
            List<ApprovalApplyRequest.AttachmentInput> attachments) {
        ApprovalCtrlProps ctrl = attachCtrlOf(controls, meta);
        if (ctrl == null) {
            return;
        }
        // meta = metaOf 归一产物, 缺名已折默认名 (非空); name 直接取设置
        String name = OaTexts.text(ctrl.name());
        List<ApprovalApplyRequest.AttachmentInput> list =
                attachments == null ? List.of() : attachments;
        if (Boolean.TRUE.equals(ctrl.required()) && list.isEmpty()) {
            throw ApprovalErrorCode.ATTACH_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_ATTACH_CTRL_REQUIRED, name));
        }
        int maxFiles = ctrl.maxFiles() == null
                ? ApprovalCtrlConstants.ATTACH_CTRL_MAX_DEFAULT : ctrl.maxFiles();
        if (list.size() > maxFiles) {
            throw ApprovalErrorCode.ATTACH_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_ATTACH_CTRL_OVER, name, maxFiles));
        }
        // 过了控件闸才走通用附件落地 (全局 10 个 + path 首段闸)
        applyBuiltin(f, attachments);
    }

    /** controls 里首个 attach 实例的设置 (无 = null; 段 B 单实例制) */
    private ApprovalCtrlProps attachCtrlOf(List<String> controls,
            Map<String, ApprovalCtrlProps> meta) {
        for (String key : controls) {
            if (ApprovalCtrlConstants.CUSTOM_CONTROL_ATTACH.equals(
                    ApprovalCustomTypeMapping.typeOf(key))) {
                return meta.get(key);
            }
        }
        return null;
    }
}
