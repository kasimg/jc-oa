package com.jc.oa.hros.attendance.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 考勤月度确认通知模板登记 (两枚): 确认邀请 / 未确认提醒。
 *
 * <p>收件人由月行员工 × 账号桥现算 (调用方), 走 RECEIVERS 受众;
 * 正文在库 (V190), 契约在此。</p>
 */
@Component
public class AttendanceNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_YEAR = new NotifyCatalog.Var(
            AttendanceNotifyConstants.VAR_YEAR, AttendanceNotifyConstants.LABEL_YEAR,
            NotifyConstants.VAR_TYPE_TEXT, AttendanceNotifyConstants.SAMPLE_YEAR);
    private static final NotifyCatalog.Var V_MONTH = new NotifyCatalog.Var(
            AttendanceNotifyConstants.VAR_MONTH, AttendanceNotifyConstants.LABEL_MONTH,
            NotifyConstants.VAR_TYPE_TEXT, AttendanceNotifyConstants.SAMPLE_MONTH);

    private static final List<NotifyCatalog.Var> CONFIRM_VARS = List.of(V_YEAR, V_MONTH);

    public static final NotifyCatalog.Template<ConfirmVars> INVITE =
            new NotifyCatalog.Template<>(AttendanceNotifyConstants.TPL_CONFIRM_INVITE, CONFIRM_VARS);
    public static final NotifyCatalog.Template<ConfirmVars> REMIND =
            new NotifyCatalog.Template<>(AttendanceNotifyConstants.TPL_CONFIRM_REMIND, CONFIRM_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(INVITE, REMIND);
    }

    /** 月度确认通知变量 (year/month = 统计年月) */
    public record ConfirmVars(String year, String month) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(AttendanceNotifyConstants.VAR_YEAR, year,
                    AttendanceNotifyConstants.VAR_MONTH, month);
        }
    }
}
