package com.jc.oa.settle.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import com.jc.oa.settle.SettleNotifyConstants;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 结算申请催办模板登记 (V226): 财务在催促看板对某项目负责人手动发起, 收件人 = 该负责人当月未完成申请的
 * 发起账号。正文在库 (sys_msg_template, 管理端可改文案不可改变量), 契约在此; 弹窗预览与实发同走
 * {@code NotifyWriteService.render}, 一字不差。
 */
@Component
public class SettleUrgeNotifyTemplateSource implements NotifyTemplateSource {

    private static final List<NotifyCatalog.Var> URGE_VARS = List.of(
            new NotifyCatalog.Var(SettleNotifyConstants.VAR_MONTH, SettleNotifyConstants.LABEL_MONTH,
                    NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_MONTH),
            new NotifyCatalog.Var(SettleNotifyConstants.VAR_OPERATOR, SettleNotifyConstants.LABEL_OPERATOR,
                    NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_OPERATOR),
            new NotifyCatalog.Var(SettleNotifyConstants.VAR_UNDONE_COUNT, SettleNotifyConstants.LABEL_UNDONE_COUNT,
                    NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_UNDONE_COUNT),
            new NotifyCatalog.Var(SettleNotifyConstants.VAR_SUPPLIER_NAMES, SettleNotifyConstants.LABEL_SUPPLIER_NAMES,
                    NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_SUPPLIER_NAMES),
            new NotifyCatalog.Var(SettleNotifyConstants.VAR_NOTE, SettleNotifyConstants.LABEL_NOTE,
                    NotifyConstants.VAR_TYPE_TEXT, SettleNotifyConstants.SAMPLE_NOTE));

    public static final NotifyCatalog.Template<UrgeVars> URGE =
            new NotifyCatalog.Template<>(SettleNotifyConstants.TPL_URGE, URGE_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(URGE);
    }

    /** 催办变量 (undoneCount = 该负责人当月未完成申请张数; note = 催办说明, 可为空串) */
    public record UrgeVars(String month, String operator, String undoneCount, String supplierNames,
            String note) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(SettleNotifyConstants.VAR_MONTH, month,
                    SettleNotifyConstants.VAR_OPERATOR, operator,
                    SettleNotifyConstants.VAR_UNDONE_COUNT, undoneCount,
                    SettleNotifyConstants.VAR_SUPPLIER_NAMES, supplierNames,
                    SettleNotifyConstants.VAR_NOTE, note);
        }
    }
}
