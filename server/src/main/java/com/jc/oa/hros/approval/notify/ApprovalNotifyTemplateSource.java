package com.jc.oa.hros.approval.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 审批通知模板登记 (五枚): 待办 / 终局 / 抄送 / 催办 / 交接。
 *
 * <p>预设流程与自定义工作流共用同一通知出口 (ApprovalNotifier), 变量集类型化,
 * 调用方只能按 {@link FormVars}/{@link DoneVars}/{@link HandoverVars} 给值;
 * 正文在库 (V190; approval_todo 为 V6 种子行同批 UPDATE), 契约在此。</p>
 */
@Component
public class ApprovalNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_FORM_TYPE = new NotifyCatalog.Var(
            ApprovalNotifyConstants.VAR_FORM_TYPE, ApprovalNotifyConstants.LABEL_FORM_TYPE,
            NotifyConstants.VAR_TYPE_TEXT, ApprovalNotifyConstants.SAMPLE_FORM_TYPE);
    private static final NotifyCatalog.Var V_INITIATOR = new NotifyCatalog.Var(
            ApprovalNotifyConstants.VAR_INITIATOR_NAME, ApprovalNotifyConstants.LABEL_INITIATOR_NAME,
            NotifyConstants.VAR_TYPE_TEXT, ApprovalNotifyConstants.SAMPLE_INITIATOR_NAME);
    private static final NotifyCatalog.Var V_REASON = new NotifyCatalog.Var(
            ApprovalNotifyConstants.VAR_REASON, ApprovalNotifyConstants.LABEL_REASON,
            NotifyConstants.VAR_TYPE_TEXT, ApprovalNotifyConstants.SAMPLE_REASON);
    private static final NotifyCatalog.Var V_RESULT = new NotifyCatalog.Var(
            ApprovalNotifyConstants.VAR_RESULT, ApprovalNotifyConstants.LABEL_RESULT,
            NotifyConstants.VAR_TYPE_TEXT, ApprovalNotifyConstants.SAMPLE_RESULT);
    private static final NotifyCatalog.Var V_FROM_NAME = new NotifyCatalog.Var(
            ApprovalNotifyConstants.VAR_FROM_NAME, ApprovalNotifyConstants.LABEL_FROM_NAME,
            NotifyConstants.VAR_TYPE_TEXT, ApprovalNotifyConstants.SAMPLE_FROM_NAME);
    private static final NotifyCatalog.Var V_COUNT = new NotifyCatalog.Var(
            ApprovalNotifyConstants.VAR_COUNT, ApprovalNotifyConstants.LABEL_COUNT,
            NotifyConstants.VAR_TYPE_TEXT, ApprovalNotifyConstants.SAMPLE_COUNT);

    private static final List<NotifyCatalog.Var> FORM_VARS = List.of(
            V_FORM_TYPE, V_INITIATOR, V_REASON);
    private static final List<NotifyCatalog.Var> DONE_VARS = List.of(
            V_FORM_TYPE, V_RESULT, V_REASON);
    private static final List<NotifyCatalog.Var> HANDOVER_VARS = List.of(V_FROM_NAME, V_COUNT);

    public static final NotifyCatalog.Template<FormVars> TODO =
            new NotifyCatalog.Template<>(ApprovalNotifyConstants.TPL_TODO, FORM_VARS);
    public static final NotifyCatalog.Template<DoneVars> DONE =
            new NotifyCatalog.Template<>(ApprovalNotifyConstants.TPL_DONE, DONE_VARS);
    public static final NotifyCatalog.Template<FormVars> CC =
            new NotifyCatalog.Template<>(ApprovalNotifyConstants.TPL_CC, FORM_VARS);
    public static final NotifyCatalog.Template<FormVars> URGE =
            new NotifyCatalog.Template<>(ApprovalNotifyConstants.TPL_URGE, FORM_VARS);
    public static final NotifyCatalog.Template<HandoverVars> HANDOVER =
            new NotifyCatalog.Template<>(ApprovalNotifyConstants.TPL_HANDOVER, HANDOVER_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(TODO, DONE, CC, URGE, HANDOVER);
    }

    /** 待办/抄送/催办共用变量 (formType = 审批类型名, 如「请假」) */
    public record FormVars(String formType, String initiatorName, String reason)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(ApprovalNotifyConstants.VAR_FORM_TYPE, formType,
                    ApprovalNotifyConstants.VAR_INITIATOR_NAME, initiatorName,
                    ApprovalNotifyConstants.VAR_REASON, reason);
        }
    }

    /** 终局通知变量 (result = 已通过/已驳回, 值源 ApprovalConstants.VERB_*) */
    public record DoneVars(String formType, String result, String reason)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(ApprovalNotifyConstants.VAR_FORM_TYPE, formType,
                    ApprovalNotifyConstants.VAR_RESULT, result,
                    ApprovalNotifyConstants.VAR_REASON, reason);
        }
    }

    /** 交接通知变量 (count = 移交在途单数) */
    public record HandoverVars(String fromName, String count) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(ApprovalNotifyConstants.VAR_FROM_NAME, fromName,
                    ApprovalNotifyConstants.VAR_COUNT, count);
        }
    }
}
