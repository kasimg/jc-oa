package com.jc.oa.settle.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import com.jc.oa.settle.SettleNotifyConstants;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 结算单链模板登记: 成单/审批/上传/确认/付款 五个正向节点 + 退回/驳回 + 失败重付待办。
 * 变量集类型化, 调用方只能按 {@link BillVars}/{@link BillRejectVars} 提供值;
 * 正文在库 (sys_msg_template), 契约在此。
 */
@Component
public class SettleBillNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_BILL_CODE = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_BILL_CODE, SettleNotifyConstants.LABEL_BILL_CODE,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_BILL_CODE);
    private static final NotifyCatalog.Var V_SUPPLIER = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_SUPPLIER_NAME, SettleNotifyConstants.LABEL_SUPPLIER_NAME,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_SUPPLIER_NAME);
    private static final NotifyCatalog.Var V_PAY_MONTH = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_PAY_MONTH, SettleNotifyConstants.LABEL_PAY_MONTH,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_PAY_MONTH);
    private static final NotifyCatalog.Var V_AMOUNT = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_AMOUNT, SettleNotifyConstants.LABEL_AMOUNT,
            NotifyConstants.VAR_TYPE_AMOUNT, SettleNotifyConstants.SAMPLE_AMOUNT);
    private static final NotifyCatalog.Var V_REASON = new NotifyCatalog.Var(
            SettleNotifyConstants.VAR_REASON, SettleNotifyConstants.LABEL_REASON,
            NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_REASON);

    private static final List<NotifyCatalog.Var> BILL_VARS = List.of(
            V_BILL_CODE, V_SUPPLIER, V_PAY_MONTH, V_AMOUNT);
    private static final List<NotifyCatalog.Var> REJECT_VARS = List.of(
            V_BILL_CODE, V_REASON);

    public static final NotifyCatalog.Template<BillVars> GEN =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_GEN, BILL_VARS);
    public static final NotifyCatalog.Template<BillVars> APPROVED =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_APPROVED, BILL_VARS);
    public static final NotifyCatalog.Template<BillVars> FIN_PENDING =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_FIN_PENDING, BILL_VARS);
    public static final NotifyCatalog.Template<BillVars> PAY_PENDING =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_PAY_PENDING, BILL_VARS);
    public static final NotifyCatalog.Template<BillVars> PAID =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_PAID, BILL_VARS);
    public static final NotifyCatalog.Template<BillVars> PAY_FAILED =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_PAY_FAILED, BILL_VARS);
    public static final NotifyCatalog.Template<BillVars> REPAY_PENDING =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_REPAY_PENDING, BILL_VARS);
    public static final NotifyCatalog.Template<BillRejectVars> RETURNED =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_RETURNED, REJECT_VARS);
    public static final NotifyCatalog.Template<BillRejectVars> REJECTED =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_BILL_REJECTED, REJECT_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(GEN, APPROVED, FIN_PENDING, PAY_PENDING, PAID, PAY_FAILED,
                REPAY_PENDING, RETURNED, REJECTED);
    }

    /** 结算单正向通知变量 (amount = 结算金额, 已千分位格式化) */
    public record BillVars(String billCode, String supplierName, String payMonth, String amount)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(SettleNotifyConstants.VAR_BILL_CODE, billCode,
                    SettleNotifyConstants.VAR_SUPPLIER_NAME, supplierName,
                    SettleNotifyConstants.VAR_PAY_MONTH, payMonth,
                    SettleNotifyConstants.VAR_AMOUNT, amount);
        }
    }

    /** 退回/驳回通知变量 (reason = 退回或驳回意见) */
    public record BillRejectVars(String billCode, String reason) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(SettleNotifyConstants.VAR_BILL_CODE, billCode,
                    SettleNotifyConstants.VAR_REASON, reason);
        }
    }
}
