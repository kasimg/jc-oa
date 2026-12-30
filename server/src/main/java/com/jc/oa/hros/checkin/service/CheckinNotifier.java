package com.jc.oa.hros.checkin.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.dto.CheckinJudgeResult;
import com.jc.oa.hros.checkin.entity.CheckinRecordEntity;
import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import com.jc.oa.hros.checkin.enums.CheckinTypeEnum;
import com.jc.oa.hros.checkin.mapper.CheckinConfigRefMapper;
import com.jc.oa.hros.checkin.mapper.CheckinOrgRefMapper;
import com.jc.oa.hros.checkin.notify.CheckinNotifyConstants;
import com.jc.oa.hros.checkin.notify.CheckinNotifyTemplateSource;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 可疑打卡通知出口 (V303): punch 落库后同事务经 {@link NotifyWriteService} 基座投递,
 * push 由 MsgRealtimeSource 扫已提交行异步触发 (回滚不发)。接收人两档:
 * sys_config checkin.suspicious_notify_users 配置名单 (过滤停用/已删/供应商) →
 * 空则回落 hr 基线角色启用账号; 两者皆空基座静默回 0, 不挡打卡。
 * 配置脏值降级回落 (记日志), 通知失败不拖业务回滚之外另立分支 (照 ApprovalNotifier 口径)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CheckinNotifier {

    private final NotifyWriteService notifyWriteService;
    private final CheckinConfigRefMapper configRefMapper;
    private final CheckinOrgRefMapper orgRefMapper;

    /** 可疑卡通知: 员工/上下班/时刻/可疑级原因/打卡点 五变量, 收件人现算进 scope */
    public void suspicious(AttendanceCheckinQuery.EmployeeIdentityRow row, CheckinRecordEntity record,
            CheckinJudgeResult verdict) {
        notifyWriteService.send(CheckinNotifyTemplateSource.SUSPICIOUS,
                new CheckinNotifyTemplateSource.SuspiciousVars(
                        OaTexts.text(row.employeeName()),
                        CheckinTypeEnum.textOf(record.getCheckinType()),
                        OaTime.DATE_TIME.format(record.getCheckinTime()),
                        reasonsText(verdict.reasons()),
                        pointText(verdict.pointName())),
                Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, receivers()));
    }

    /** 接收人: 配置名单过滤有效账号, 空 (未配置/全失效) 回落 hr 角色 */
    private List<Long> receivers() {
        List<Long> configured = configuredIds();
        List<Long> active = configured.isEmpty() ? List.of() : orgRefMapper.activeInternalIds(configured);
        return active.isEmpty() ? orgRefMapper.activeHrIds() : active;
    }

    /** 配置名单解析 (JSON 字符串数组 → id; 脏值记日志回落空集, 不挡打卡) */
    private List<Long> configuredIds() {
        String raw = configRefMapper.valueByKey(CheckinConstants.SUSPICIOUS_NOTIFY_USERS_KEY);
        List<String> rows;
        try {
            rows = OaJsonb.readStrList(raw);
        } catch (IllegalStateException e) {
            log.warn(CheckinNotifyConstants.LOG_BAD_CONFIG, raw);
            return List.of();
        }
        return rows.stream().map(OrgIdUtils::parseOrNull).filter(Objects::nonNull).toList();
    }

    /** 可疑级原因词面顿号连接 (留痕/拒绝级码不进正文) */
    private static String reasonsText(List<CheckinReasonEnum> reasons) {
        return reasons.stream()
                .filter(r -> r.severity() == CheckinConstants.RESULT_SUSPICIOUS)
                .map(CheckinReasonEnum::text)
                .collect(Collectors.joining(CheckinNotifyConstants.REASON_SEPARATOR));
    }

    /** 打卡点词面 (未匹配到点 = 兜底词面, 不出空段) */
    private static String pointText(String pointName) {
        return OaTexts.hasText(pointName) ? pointName : CheckinNotifyConstants.POINT_FALLBACK;
    }
}