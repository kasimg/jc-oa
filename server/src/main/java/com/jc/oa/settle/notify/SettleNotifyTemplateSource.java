package com.jc.oa.settle.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import com.jc.oa.settle.SettleNotifyConstants;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 结算流转模板登记: 五个正向节点 + 驳回。变量集类型化, 调用方只能按
 * {@link ApplyVars}/{@link RejectVars} 提供值; 正文在库 (sys_msg_template), 契约在此。
 */
@Component
public class SettleNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_APPLY_CODE = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_APPLY_CODE, SettleNotifyConstants.LABEL_APPLY_CODE,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_APPLY_CODE);
    private static final NotifyCatalog.Var V_PROJECT = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_PROJECT_NAME, SettleNotifyConstants.LABEL_PROJECT_NAME,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_PROJECT_NAME);
    private static final NotifyCatalog.Var V_SUPPLIER = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_SUPPLIER_NAME, SettleNotifyConstants.LABEL_SUPPLIER_NAME,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_SUPPLIER_NAME);
    private static final NotifyCatalog.Var V_MONTH = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_MONTH, SettleNotifyConstants.LABEL_MONTH,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_MONTH);
    private static final NotifyCatalog.Var V_AMOUNT = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_AMOUNT, SettleNotifyConstants.LABEL_AMOUNT,
            NotifyConstants.VAR_TYPE_AMOUNT, SettleNotifyConstants.SAMPLE_AMOUNT);
    private static final NotifyCatalog.Var V_INITIATOR = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_INITIATOR, SettleNotifyConstants.LABEL_INITIATOR,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_INITIATOR);
    private static final NotifyCatalog.Var V_NODE = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_NODE, SettleNotifyConstants.LABEL_NODE,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_NODE);
    private static final NotifyCatalog.Var V_REASON = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_REASON, SettleNotifyConstants.LABEL_REASON,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_REASON);

    private static final List<NotifyCatalog.Var> APPLY_VARS = List.of(
            V_APPLY_CODE, V_PROJECT, V_SUPPLIER, V_MONTH, V_AMOUNT, V_INITIATOR);
    private static final List<NotifyCatalog.Var> CORE_VARS = List.of(
            V_APPLY_CODE, V_PROJECT, V_SUPPLIER, V_AMOUNT);
    private static final List<NotifyCatalog.Var> REJECT_VARS = List.of(
            V_APPLY_CODE, V_NODE, V_REASON);

    public static final NotifyCatalog.Template<ApplyVars> SUBMITTED =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_SUBMITTED, APPLY_VARS);
    public static final NotifyCatalog.Template<ApplyVars> SUPPLIER_CONFIRM =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_SUPPLIER_CONFIRM, APPLY_VARS);
    public static final NotifyCatalog.Template<ApplyVars> GM =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_GM, CORE_VARS);
    public static final NotifyCatalog.Template<ApplyVars> FIN =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_FIN, CORE_VARS);
    public static final NotifyCatalog.Template<ApplyVars> DONE =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_DONE, CORE_VARS);
    public static final NotifyCatalog.Template<RejectVars> REJECTED =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_REJECTED, REJECT_VARS);
    public static final NotifyCatalog.Template<RejectVars> BIZ_RETURNED =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BIZ_RETURNED, REJECT_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(SUBMITTED, SUPPLIER_CONFIRM, GM, FIN, DONE, REJECTED, BIZ_RETURNED);
    }

    /** 结算申请正向通知变量 (amount = 金额合计, 已千分位格式化) */
    public record ApplyVars(String applyCode, String projectName, String supplierName, String month,
            String amount, String initiator) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(SettleNotifyConstants.VAR_APPLY_CODE, applyCode,
                    SettleNotifyConstants.VAR_PROJECT_NAME, projectName,
                    SettleNotifyConstants.VAR_SUPPLIER_NAME, supplierName,
                    SettleNotifyConstants.VAR_MONTH, month,
                    SettleNotifyConstants.VAR_AMOUNT, amount,
                    SettleNotifyConstants.VAR_INITIATOR, initiator);
        }
    }

    /** 驳回通知变量 (node = 驳回发生的节点) */
    public record RejectVars(String applyCode, String node, String reason)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(SettleNotifyConstants.VAR_APPLY_CODE, applyCode,
                    SettleNotifyConstants.VAR_NODE, node,
                    SettleNotifyConstants.VAR_REASON, reason);
        }
    }
}
