package com.jc.oa.hros.payroll.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 工资条通知模板登记 (两枚: 发放 / 解封)。收件人由批行员工 × 账号桥现算 (调用方),
 * 走 RECEIVERS 受众; 正文在库 (V190 发放 / V293 解封), 契约在此。
 */
@Component
public class PayrollNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_YEAR = new NotifyCatalog.Var(
            PayrollNotifyConstants.VAR_YEAR, PayrollNotifyConstants.LABEL_YEAR,
            NotifyConstants.VAR_TYPE_TEXT, PayrollNotifyConstants.SAMPLE_YEAR);
    private static final NotifyCatalog.Var V_MONTH = new NotifyCatalog.Var(
            PayrollNotifyConstants.VAR_MONTH, PayrollNotifyConstants.LABEL_MONTH,
            NotifyConstants.VAR_TYPE_TEXT, PayrollNotifyConstants.SAMPLE_MONTH);

    private static final List<NotifyCatalog.Var> SLIP_VARS = List.of(V_YEAR, V_MONTH);

    public static final NotifyCatalog.Template<SlipVars> SEND =
            new NotifyCatalog.Template<>(PayrollNotifyConstants.TPL_PAYSLIP_SEND, SLIP_VARS);

    public static final NotifyCatalog.Template<SlipVars> UNSEAL =
            new NotifyCatalog.Template<>(PayrollNotifyConstants.TPL_PAYSLIP_UNSEAL, SLIP_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(SEND, UNSEAL);
    }

    /** 工资条通知变量 (year/month = 工资所属年月) */
    public record SlipVars(String year, String month) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(PayrollNotifyConstants.VAR_YEAR, year,
                    PayrollNotifyConstants.VAR_MONTH, month);
        }
    }
}
