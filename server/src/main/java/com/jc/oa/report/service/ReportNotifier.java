package com.jc.oa.report.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.factory.ReportFactory;
import com.jc.oa.report.mapping.ReportMapping;
import com.jc.oa.report.notify.ReportNotifyTemplateSource;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 工作汇报发信单点: 两枚模板, 收件人一律现算 (不走角色/权限点解析)。
 *
 * <p>提醒发给当期未交者 (闹钟语义, 每天最多一声); 提交通知发给汇报对象快照里的人
 * (重复提交每次都通知 —— 汇报对象要知道「又交了一版」, 看内容去站内信点开)。
 * 模板/路由缺失由 NotifyWriteService 记日志跳过 (不拖回滚)。</p>
 */
@Component
@RequiredArgsConstructor
public class ReportNotifier {

    private final NotifyWriteService notify;

    /** 每日填写提醒 → 未交者 */
    public void remind(long userId, String periodText) {
        notify.send(ReportNotifyTemplateSource.REMIND,
                new ReportNotifyTemplateSource.RemindVars(periodText), receivers(List.of(userId)));
    }

    /** 提交通知 → 汇报对象快照 (无对象不发; 快照即当时口径, 改配置不回填历史) */
    public void submitted(WorkReportEntity row) {
        List<Long> ids = ReportFactory.receiverUserIds(row.getReceivers());
        if (ids.isEmpty()) {
            return;
        }
        notify.send(ReportNotifyTemplateSource.SUBMITTED,
                new ReportNotifyTemplateSource.SubmittedVars(
                        OaTexts.text(row.getReporterName()),
                        ReportMapping.dateText(row.getPeriodDate())),
                receivers(ids));
    }

    private Map<String, Object> receivers(List<Long> userIds) {
        return Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, userIds);
    }
}
