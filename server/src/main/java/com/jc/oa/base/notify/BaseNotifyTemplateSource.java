package com.jc.oa.base.notify;

import com.jc.oa.base.BaseNotifyConstants;
import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 基地域通知模板登记 (V238 一枚: 任务量点结, 定案 20④)。
 * 变量集类型化, 调用方只能按 {@link SettleVars} 形状给值; 正文在库 (V238),
 * 受众一律 RECEIVERS (收件人由点结现算写进 scope)。taskId 只喂路由 jump_url 渲染,
 * 不在正文契约占位符集合内 (多出的键不影响契约校验, 照 task 域先例)。
 */
@Component
public class BaseNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_TASK_TITLE = new NotifyCatalog.Var(
            BaseNotifyConstants.VAR_TASK_TITLE, BaseNotifyConstants.LABEL_TASK_TITLE,
            NotifyConstants.VAR_TYPE_TEXT, BaseNotifyConstants.SAMPLE_TASK_TITLE);
    private static final NotifyCatalog.Var V_YM = new NotifyCatalog.Var(
            BaseNotifyConstants.VAR_YM, BaseNotifyConstants.LABEL_YM,
            NotifyConstants.VAR_TYPE_TEXT, BaseNotifyConstants.SAMPLE_YM);
    private static final NotifyCatalog.Var V_TOTAL_QTY = new NotifyCatalog.Var(
            BaseNotifyConstants.VAR_TOTAL_QTY, BaseNotifyConstants.LABEL_TOTAL_QTY,
            NotifyConstants.VAR_TYPE_AMOUNT, BaseNotifyConstants.SAMPLE_TOTAL_QTY);
    private static final NotifyCatalog.Var V_OVER_QTY = new NotifyCatalog.Var(
            BaseNotifyConstants.VAR_OVER_QTY, BaseNotifyConstants.LABEL_OVER_QTY,
            NotifyConstants.VAR_TYPE_AMOUNT, BaseNotifyConstants.SAMPLE_OVER_QTY);

    public static final NotifyCatalog.Template<SettleVars> SETTLE =
            new NotifyCatalog.Template<>(BaseNotifyConstants.TPL_SETTLE,
                    List.of(V_TASK_TITLE, V_YM, V_TOTAL_QTY, V_OVER_QTY));

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(SETTLE);
    }

    /** 点结变量 (totalQty/overQty = 任务当月全员合计与超量合计, 数量文本) */
    public record SettleVars(long taskId, String taskTitle, String ym, String totalQty,
            String overQty) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(BaseNotifyConstants.VAR_TASK_TITLE, taskTitle,
                    BaseNotifyConstants.VAR_YM, ym,
                    BaseNotifyConstants.VAR_TOTAL_QTY, totalQty,
                    BaseNotifyConstants.VAR_OVER_QTY, overQty,
                    BaseNotifyConstants.VAR_TASK_ID, String.valueOf(taskId));
        }
    }
}
