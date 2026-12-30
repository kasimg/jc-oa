package com.jc.oa.baseoperating.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 基地经营任务量结通知模板登记 (V475)。
 * 变量契约仅含本人产量 myQty，逐人发送，严禁泄露同组他人产量或全员合计。
 * taskId 只喂路由 jump_url (/base-daily?ym={ym}&taskId={taskId})。
 */
@Component
public class BaseOperatingNotifyTemplateSource implements NotifyTemplateSource {

    public static final String TPL_OP_SETTLE = "base_op_settle";
    public static final String VAR_TASK_TITLE = "taskTitle";
    public static final String VAR_YM = "ym";
    public static final String VAR_VERSION_NO = "versionNo";
    public static final String VAR_MY_QTY = "myQty";
    public static final String VAR_TASK_ID = "taskId";

    private static final NotifyCatalog.Var V_TASK_TITLE = new NotifyCatalog.Var(
            VAR_TASK_TITLE, "任务标题", NotifyConstants.VAR_TYPE_TEXT, "华东基地·标注");
    private static final NotifyCatalog.Var V_YM = new NotifyCatalog.Var(
            VAR_YM, "量结月份", NotifyConstants.VAR_TYPE_TEXT, "2026-12");
    private static final NotifyCatalog.Var V_VERSION_NO = new NotifyCatalog.Var(
            VAR_VERSION_NO, "量结版本", NotifyConstants.VAR_TYPE_TEXT, "1");
    private static final NotifyCatalog.Var V_MY_QTY = new NotifyCatalog.Var(
            VAR_MY_QTY, "本人产量", NotifyConstants.VAR_TYPE_AMOUNT, "320");

    public static final NotifyCatalog.Template<OpSettleVars> OP_SETTLE =
            new NotifyCatalog.Template<>(TPL_OP_SETTLE,
                    List.of(V_TASK_TITLE, V_YM, V_VERSION_NO, V_MY_QTY));

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(OP_SETTLE);
    }

    /** 基地经营任务量结个人变量 (严禁包含全任务合计或他人数据) */
    public record OpSettleVars(long taskId, String taskTitle, String ym,
            String versionNo, String myQty) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(
                    VAR_TASK_ID, String.valueOf(taskId),
                    VAR_TASK_TITLE, taskTitle,
                    VAR_YM, ym,
                    VAR_VERSION_NO, versionNo,
                    VAR_MY_QTY, myQty);
        }
    }
}
