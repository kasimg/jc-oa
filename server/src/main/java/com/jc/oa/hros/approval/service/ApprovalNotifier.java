package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.notify.ApprovalNotifyTemplateSource;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审批站内信通知 (V190 收编): 预设流程与自定义工作流共用的唯一通知出口,
 * 经 {@link NotifyWriteService} 基座投递 —— 文案进 sys_msg_template 管理端可改,
 * push 由管理端配路由; 直投时代的 Constants 拼装与 notifyReceivers 直调退役。
 * 五时机: 发起→首节点审批人 / 轮转→下一节点审批人 / 通过·驳回→发起人 /
 * 跨节点抄送→cc 成员 / 催办→当前节点审批人; 交接通知在
 * ApprovalHandoverWriteService 同走基座。
 * 空收件集基座静默回 0 —— 通知失败不让业务回滚之外另立分支。
 */
@Component
@RequiredArgsConstructor
public class ApprovalNotifier {

    private final NotifyWriteService notifyWriteService;
    private final ApprovalQueryService queryService;

    /** 发起: 通知首节点审批人 ({类型}审批 · 发起人) */
    public void submitted(ApprovalFormEntity form, List<Long> approverIds) {
        if (silent(form)) {
            return;
        }
        notifyWriteService.send(ApprovalNotifyTemplateSource.TODO, formVarsOf(form),
                scopeOf(approverIds));
    }

    /** 轮转: 通知下一节点审批人 (同待办形状; 待办页即处理入口) */
    public void advanced(ApprovalFormEntity form, List<Long> nextApproverIds) {
        submitted(form, nextApproverIds);
    }

    /** 终局: 通知发起人 (通过 / 驳回) */
    public void finished(ApprovalFormEntity form, boolean approved) {
        if (silent(form)) {
            return;
        }
        notifyWriteService.send(ApprovalNotifyTemplateSource.DONE,
                new ApprovalNotifyTemplateSource.DoneVars(formTypeOf(form),
                        approved ? ApprovalConstants.VERB_APPROVED : ApprovalConstants.VERB_REJECTED,
                        OaTexts.text(form.getReason())),
                scopeOf(List.of(form.getApplicantUserId())));
    }

    /** 跨节点抄送: 通知 cc 行成员 (「抄送」前缀, 只读不办) */
    public void crossed(ApprovalFormEntity form, List<Long> ccIds) {
        if (silent(form)) {
            return;
        }
        notifyWriteService.send(ApprovalNotifyTemplateSource.CC, formVarsOf(form),
                scopeOf(ccIds));
    }

    /** 催办 (V162): 当前节点未处理审批人每人一条 (「催办」前缀, 跳待办页即处理入口) */
    public void urged(ApprovalFormEntity form, List<Long> receiverIds) {
        if (silent(form)) {
            return;
        }
        notifyWriteService.send(ApprovalNotifyTemplateSource.URGE, formVarsOf(form),
                scopeOf(receiverIds));
    }

    /** 导入批次单全链静默 (V277 D4): 仅补录/导入单不发站内信, 真实业务通知不受影响 */
    private static boolean silent(ApprovalFormEntity form) {
        return OaTexts.hasText(form.getImportBatch());
    }

    /** 待办/抄送/催办共用变量 (三模板同契约: 类型 · 发起人 · 事由) */
    private ApprovalNotifyTemplateSource.FormVars formVarsOf(ApprovalFormEntity form) {
        return new ApprovalNotifyTemplateSource.FormVars(formTypeOf(form),
                OaTexts.text(applicantNameOf(form)), OaTexts.text(form.getReason()));
    }

    /** RECEIVERS 受众: 收件人由审批链现算 (节点审批人/cc 成员/发起人), null 折空集 */
    private Map<String, Object> scopeOf(List<Long> receiverIds) {
        return Map.of(NotifyConstants.SCOPE_RECEIVER_IDS,
                receiverIds == null ? List.of() : receiverIds);
    }

    /** 发起人显示名 (QueryService 人名全量映射的单值门面; 缺失折空串不炸通知) */
    private String applicantNameOf(ApprovalFormEntity form) {
        return queryService.nicknameOf(form.getApplicantUserId());
    }

    /** 审批类型名 (D6 单源: 内置读枚举 / 自建读库行, 自建型通知不再无名) */
    private String formTypeOf(ApprovalFormEntity form) {
        return OaTexts.text(queryService.typeTextOf(form.getFormType()));
    }
}
