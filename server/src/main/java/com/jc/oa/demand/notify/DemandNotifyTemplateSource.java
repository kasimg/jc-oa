package com.jc.oa.demand.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 需求管理模板登记 (八枚): 提交 / 受理 / 驳回 / 完成 / 验收 / 退回 / 改派 / 留言。
 *
 * <p>变量集类型化, 调用方只能按下面的 Vars 形状给值; 正文在库 (V274), 受众一律 RECEIVERS
 * (事件方现算收件人写进 scope, 不走角色/权限点解析)。每个 Vars 另带正文契约之外的
 * {@code demandId}: 正文无单 id 可写, 它只喂路由 jump_url 渲染 ({@code /demand/{demandId}});
 * 契约校验只比对标题+正文占位符集合与声明变量集合, 多出的键不影响。</p>
 */
@Component
public class DemandNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_CODE = new NotifyCatalog.Var(
            DemandNotifyConstants.VAR_CODE, DemandNotifyConstants.LABEL_CODE,
            NotifyConstants.VAR_TYPE_TEXT, DemandNotifyConstants.SAMPLE_CODE);
    private static final NotifyCatalog.Var V_TITLE = new NotifyCatalog.Var(
            DemandNotifyConstants.VAR_TITLE, DemandNotifyConstants.LABEL_TITLE,
            NotifyConstants.VAR_TYPE_TEXT, DemandNotifyConstants.SAMPLE_TITLE);
    private static final NotifyCatalog.Var V_SUBMITTER = new NotifyCatalog.Var(
            DemandNotifyConstants.VAR_SUBMITTER, DemandNotifyConstants.LABEL_SUBMITTER,
            NotifyConstants.VAR_TYPE_TEXT, DemandNotifyConstants.SAMPLE_SUBMITTER);
    private static final NotifyCatalog.Var V_HANDLER = new NotifyCatalog.Var(
            DemandNotifyConstants.VAR_HANDLER, DemandNotifyConstants.LABEL_HANDLER,
            NotifyConstants.VAR_TYPE_TEXT, DemandNotifyConstants.SAMPLE_HANDLER);
    private static final NotifyCatalog.Var V_REASON = new NotifyCatalog.Var(
            DemandNotifyConstants.VAR_REASON, DemandNotifyConstants.LABEL_REASON,
            NotifyConstants.VAR_TYPE_TEXT, DemandNotifyConstants.SAMPLE_REASON);
    private static final NotifyCatalog.Var V_COMMENTER = new NotifyCatalog.Var(
            DemandNotifyConstants.VAR_COMMENTER, DemandNotifyConstants.LABEL_COMMENTER,
            NotifyConstants.VAR_TYPE_TEXT, DemandNotifyConstants.SAMPLE_COMMENTER);

    private static final List<NotifyCatalog.Var> SUBMITTED_VARS = List.of(V_CODE, V_TITLE, V_SUBMITTER);
    private static final List<NotifyCatalog.Var> HANDLED_VARS = List.of(V_CODE, V_TITLE, V_HANDLER);
    private static final List<NotifyCatalog.Var> REJECTED_VARS =
            List.of(V_CODE, V_TITLE, V_HANDLER, V_REASON);
    private static final List<NotifyCatalog.Var> VERIFIED_VARS = List.of(V_CODE, V_TITLE, V_SUBMITTER);
    private static final List<NotifyCatalog.Var> RETURNED_VARS =
            List.of(V_CODE, V_TITLE, V_SUBMITTER, V_REASON);
    private static final List<NotifyCatalog.Var> COMMENTED_VARS =
            List.of(V_CODE, V_TITLE, V_COMMENTER);

    public static final NotifyCatalog.Template<SubmittedVars> SUBMITTED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_SUBMITTED, SUBMITTED_VARS);
    public static final NotifyCatalog.Template<HandledVars> ACCEPTED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_ACCEPTED, HANDLED_VARS);
    public static final NotifyCatalog.Template<RejectedVars> REJECTED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_REJECTED, REJECTED_VARS);
    public static final NotifyCatalog.Template<HandledVars> FINISHED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_FINISHED, HANDLED_VARS);
    public static final NotifyCatalog.Template<VerifiedVars> VERIFIED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_VERIFIED, VERIFIED_VARS);
    public static final NotifyCatalog.Template<ReturnedVars> RETURNED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_RETURNED, RETURNED_VARS);
    public static final NotifyCatalog.Template<SubmittedVars> REASSIGNED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_REASSIGNED, SUBMITTED_VARS);
    public static final NotifyCatalog.Template<CommentedVars> COMMENTED =
            new NotifyCatalog.Template<>(DemandNotifyConstants.TPL_COMMENTED, COMMENTED_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(SUBMITTED, ACCEPTED, REJECTED, FINISHED, VERIFIED, RETURNED, REASSIGNED,
                COMMENTED);
    }

    /** 提交/改派变量 (同一 {code,title,submitter} 形; 收件人 = 受理人/新受理人) */
    public record SubmittedVars(long demandId, String code, String title, String submitter)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(DemandNotifyConstants.VAR_CODE, code,
                    DemandNotifyConstants.VAR_TITLE, title,
                    DemandNotifyConstants.VAR_SUBMITTER, submitter,
                    DemandNotifyConstants.VAR_DEMAND_ID, String.valueOf(demandId));
        }
    }

    /** 受理/完成变量 (同一 {code,title,handler} 形; 收件人 = 提交人) */
    public record HandledVars(long demandId, String code, String title, String handler)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(DemandNotifyConstants.VAR_CODE, code,
                    DemandNotifyConstants.VAR_TITLE, title,
                    DemandNotifyConstants.VAR_HANDLER, handler,
                    DemandNotifyConstants.VAR_DEMAND_ID, String.valueOf(demandId));
        }
    }

    /** 驳回变量 (reason 必填) */
    public record RejectedVars(long demandId, String code, String title, String handler, String reason)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(DemandNotifyConstants.VAR_CODE, code,
                    DemandNotifyConstants.VAR_TITLE, title,
                    DemandNotifyConstants.VAR_HANDLER, handler,
                    DemandNotifyConstants.VAR_REASON, reason,
                    DemandNotifyConstants.VAR_DEMAND_ID, String.valueOf(demandId));
        }
    }

    /** 验收通过变量 (收件人 = 受理人; 强制完成把 submitter 位填操作人) */
    public record VerifiedVars(long demandId, String code, String title, String submitter)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(DemandNotifyConstants.VAR_CODE, code,
                    DemandNotifyConstants.VAR_TITLE, title,
                    DemandNotifyConstants.VAR_SUBMITTER, submitter,
                    DemandNotifyConstants.VAR_DEMAND_ID, String.valueOf(demandId));
        }
    }

    /** 退回变量 (reason 必填; 收件人 = 受理人) */
    public record ReturnedVars(long demandId, String code, String title, String submitter, String reason)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(DemandNotifyConstants.VAR_CODE, code,
                    DemandNotifyConstants.VAR_TITLE, title,
                    DemandNotifyConstants.VAR_SUBMITTER, submitter,
                    DemandNotifyConstants.VAR_REASON, reason,
                    DemandNotifyConstants.VAR_DEMAND_ID, String.valueOf(demandId));
        }
    }

    /** 留言变量 (收件人 = 对方) */
    public record CommentedVars(long demandId, String code, String title, String commenter)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(DemandNotifyConstants.VAR_CODE, code,
                    DemandNotifyConstants.VAR_TITLE, title,
                    DemandNotifyConstants.VAR_COMMENTER, commenter,
                    DemandNotifyConstants.VAR_DEMAND_ID, String.valueOf(demandId));
        }
    }
}