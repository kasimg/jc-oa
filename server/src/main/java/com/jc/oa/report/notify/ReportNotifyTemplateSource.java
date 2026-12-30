package com.jc.oa.report.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 工作汇报模板登记 (两枚): 每日填写提醒 / 收到工作汇报。
 *
 * <p>变量集类型化, 调用方只能按下面的 Vars 形状给值; 正文在库 (V203),
 * 受众一律 RECEIVERS (提醒发给当期未交者、提交通知发给汇报对象, 都由事件方现算收件人
 * 写进 scope, 不走角色/权限点解析)。</p>
 */
@Component
public class ReportNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_PERIOD = new NotifyCatalog.Var(
            ReportNotifyConstants.VAR_PERIOD_TEXT, ReportNotifyConstants.LABEL_PERIOD_TEXT,
            NotifyConstants.VAR_TYPE_TEXT, ReportNotifyConstants.SAMPLE_PERIOD_TEXT);
    private static final NotifyCatalog.Var V_REPORTER = new NotifyCatalog.Var(
            ReportNotifyConstants.VAR_REPORTER_NAME, ReportNotifyConstants.LABEL_REPORTER_NAME,
            NotifyConstants.VAR_TYPE_TEXT, ReportNotifyConstants.SAMPLE_REPORTER_NAME);

    private static final List<NotifyCatalog.Var> REMIND_VARS = List.of(V_PERIOD);
    private static final List<NotifyCatalog.Var> SUBMITTED_VARS = List.of(V_REPORTER, V_PERIOD);

    public static final NotifyCatalog.Template<RemindVars> REMIND =
            new NotifyCatalog.Template<>(ReportNotifyConstants.TPL_REMIND, REMIND_VARS);
    public static final NotifyCatalog.Template<SubmittedVars> SUBMITTED =
            new NotifyCatalog.Template<>(ReportNotifyConstants.TPL_SUBMITTED, SUBMITTED_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(REMIND, SUBMITTED);
    }

    /** 提醒变量 (发给未交者) */
    public record RemindVars(String periodText) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(ReportNotifyConstants.VAR_PERIOD_TEXT, periodText);
        }
    }

    /** 提交通知变量 (发给汇报对象) */
    public record SubmittedVars(String reporterName, String periodText)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(ReportNotifyConstants.VAR_REPORTER_NAME, reporterName,
                    ReportNotifyConstants.VAR_PERIOD_TEXT, periodText);
        }
    }
}
