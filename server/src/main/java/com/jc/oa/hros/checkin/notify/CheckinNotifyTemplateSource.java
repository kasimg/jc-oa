package com.jc.oa.hros.checkin.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 可疑打卡通知模板登记 (一枚): 可疑卡落库 → 配置的接收人 (空则人事 hr 角色)。
 *
 * <p>变量集类型化, 调用方只能按 {@link SuspiciousVars} 给值; 正文在库 (V303),
 * 契约在此 (照 ApprovalNotifyTemplateSource 形状)。</p>
 */
@Component
public class CheckinNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_EMPLOYEE_NAME = new NotifyCatalog.Var(
            CheckinNotifyConstants.VAR_EMPLOYEE_NAME, CheckinNotifyConstants.LABEL_EMPLOYEE_NAME,
            NotifyConstants.VAR_TYPE_TEXT, CheckinNotifyConstants.SAMPLE_EMPLOYEE_NAME);
    private static final NotifyCatalog.Var V_PUNCH_TYPE = new NotifyCatalog.Var(
            CheckinNotifyConstants.VAR_PUNCH_TYPE, CheckinNotifyConstants.LABEL_PUNCH_TYPE,
            NotifyConstants.VAR_TYPE_TEXT, CheckinNotifyConstants.SAMPLE_PUNCH_TYPE);
    private static final NotifyCatalog.Var V_TIME = new NotifyCatalog.Var(
            CheckinNotifyConstants.VAR_TIME, CheckinNotifyConstants.LABEL_TIME,
            NotifyConstants.VAR_TYPE_TEXT, CheckinNotifyConstants.SAMPLE_TIME);
    private static final NotifyCatalog.Var V_REASONS = new NotifyCatalog.Var(
            CheckinNotifyConstants.VAR_REASONS, CheckinNotifyConstants.LABEL_REASONS,
            NotifyConstants.VAR_TYPE_TEXT, CheckinNotifyConstants.SAMPLE_REASONS);
    private static final NotifyCatalog.Var V_POINT_NAME = new NotifyCatalog.Var(
            CheckinNotifyConstants.VAR_POINT_NAME, CheckinNotifyConstants.LABEL_POINT_NAME,
            NotifyConstants.VAR_TYPE_TEXT, CheckinNotifyConstants.SAMPLE_POINT_NAME);

    private static final List<NotifyCatalog.Var> SUSPICIOUS_VARS = List.of(
            V_EMPLOYEE_NAME, V_PUNCH_TYPE, V_TIME, V_REASONS, V_POINT_NAME);

    public static final NotifyCatalog.Template<SuspiciousVars> SUSPICIOUS =
            new NotifyCatalog.Template<>(CheckinNotifyConstants.TPL_SUSPICIOUS, SUSPICIOUS_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(SUSPICIOUS);
    }

    /** 可疑卡变量 (punchType = 上班/下班; reasons = 可疑级原因顿号连接; pointName 未匹配有兜底词面) */
    public record SuspiciousVars(String employeeName, String punchType, String time, String reasons,
            String pointName) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(CheckinNotifyConstants.VAR_EMPLOYEE_NAME, employeeName,
                    CheckinNotifyConstants.VAR_PUNCH_TYPE, punchType,
                    CheckinNotifyConstants.VAR_TIME, time,
                    CheckinNotifyConstants.VAR_REASONS, reasons,
                    CheckinNotifyConstants.VAR_POINT_NAME, pointName);
        }
    }
}