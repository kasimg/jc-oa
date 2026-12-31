package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.notify.AttendanceNotifyTemplateSource;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import java.util.stream.Collectors;

/**
 * 月度考勤确认通知 (V149, Q11 轻单据化定案): 「发送」= 对某月全员发确认邀请站内信
 * (jump_url 指门户我的考勤, 员工在 5214 自助确认); 「提醒」= 只对未确认者催。
 * V190 收编: 经 NotifyWriteService 基座投递, 邀请/提醒两枚模板文案在库可改;
 * 员工→账号桥接缺失的跳过 (不入收件集)。
 * 刀 B 短窗幂等: 同 (年月 × 动作) 在 NOTIFY_IDEMPOTENT_SECONDS 内重复触发 = 返回 0 不再发
 * (防连点刷屏; 窗口过后可正常重发)。
 * 薪酬批量能力切片 3 按人下发: employeeIds 非空 = 只发这些人 (**hros_employee 档案 id**, 收件前经桥接换 sys_user);
 * 空/null = 整月全量。名单指纹并入幂等键, 同月不同批次互不吞, 同批重复仍被短窗挡住。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceMonthlyNotifyWriteService {

    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceMonthLockValidator monthLock;
    private final NotifyWriteService notifyWriteService;

    /**
     * 短窗幂等登记 (键 = 年月×动作〔×名单指纹〕; 值是上次投递时刻毫秒)。
     * shortcut: 进程内登记, 单实例部署下成立 (重启清零 / 多实例各算各的), 转多实例部署或需跨重启去重时
     * 换 sys_message 上的显式动作标记表。
     */
    private final Map<String, Long> deliveredAt = new ConcurrentHashMap<>();
    private LongSupplier clock = System::currentTimeMillis;

    void useClock(LongSupplier clock) {
        this.clock = clock;
    }

    int deliveredKeyCount() {
        return deliveredAt.size();
    }

    /** 发送确认邀请: 指定名单 (null/空 = 该月全部月行员工; groupId 非空 = 只取该考勤组当月月行) */
    @Transactional
    public int sendConfirm(int year, int month, Long groupId, List<Long> employeeIds) {
        return deliverOnce(year, month, groupId, AttendanceNotifyTemplateSource.INVITE, false,
                employeeIds);
    }

    /** 提醒未确认: 该月 confirm_status=0 的员工 (可按组/名单收窄), title「X月考勤待确认提醒」 */
    @Transactional
    public int remindUnconfirmed(int year, int month, Long groupId, List<Long> employeeIds) {
        return deliverOnce(year, month, groupId, AttendanceNotifyTemplateSource.REMIND, true,
                employeeIds);
    }

    /** 短窗幂等包装: 封账月拒 (ATT-1082) 先于幂等窗口; 窗口内重复触发直接返回 0 (留痕) */
    private int deliverOnce(int year, int month, Long groupId,
            NotifyCatalog.Template<AttendanceNotifyTemplateSource.ConfirmVars> template,
            boolean onlyUnconfirmed, List<Long> employeeIds) {
        List<AttendanceMonthlyEntity> monthlies = monthlyRows(year, month, groupId, employeeIds);
        monthLock.requireMonthOpen(year, month, monthlies);
        String key = idempotentKey(year, month, template, groupId, employeeIds);
        long now = clock.getAsLong();
        pruneExpired(now);
        Long last = deliveredAt.get(key);
        if (last != null && now - last < AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_SECONDS * 1000L) {
            log.info(AttendanceArchiveConstants.LOG_NOTIFY_IDEMPOTENT, year, month, template.key(),
                    last);
            return 0;
        }
        int sent = deliver(receiversOf(monthlies, onlyUnconfirmed), template, year, month);
        deliveredAt.put(key, now);
        return sent;
    }

    private void pruneExpired(long now) {
        long expireBefore = now - AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_SECONDS * 1000L;
        deliveredAt.entrySet().removeIf(entry -> entry.getValue() <= expireBefore);
    }

    /**
     * 幂等键: 整月全量沿用刀 B 键形 (向后兼容); 组收窄或按人批追加指纹
     * (groupId 收窄群发与整月全量互不吞; 同组合不同顺序视为同一批)。
     */
    private static String idempotentKey(int year, int month,
            NotifyCatalog.Template<AttendanceNotifyTemplateSource.ConfirmVars> template,
            Long groupId, List<Long> employeeIds) {
        if (groupId == null && CollectionUtils.isEmpty(employeeIds)) {
            return String.format(AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_KEY, year, month,
                    template.key());
        }
        List<String> tokens = new ArrayList<>();
        if (groupId != null) {
            tokens.add(String.format(AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_GROUP, groupId));
        }
        if (!CollectionUtils.isEmpty(employeeIds)) {
            tokens.add(employeeIds.stream().distinct().sorted().map(String::valueOf)
                    .collect(Collectors.joining(AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_ID_SEP)));
        }
        String fingerprint = String.join(AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_ID_SEP, tokens);
        return String.format(AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_KEY_BATCH, year, month,
                template.key(), fingerprint);
    }

    /** 基座投递 (空收件集静默 0; 文案/路由在库 V190) */
    private int deliver(List<Long> receivers,
            NotifyCatalog.Template<AttendanceNotifyTemplateSource.ConfirmVars> template,
            int year, int month) {
        return notifyWriteService.send(template,
                new AttendanceNotifyTemplateSource.ConfirmVars(String.valueOf(year),
                        String.valueOf(month)),
                Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, receivers));
    }

    /**
     * 收件人解析: 月行员工 → sys_user 桥接 (缺失跳过); onlyUnconfirmed 过滤已确认;
     * 组/名单收窄在 {@link #monthlyRows} (groupId / employeeIds 空 = 对应维度全量)。
     */
    private List<Long> receiversOf(List<AttendanceMonthlyEntity> monthlies, boolean onlyUnconfirmed) {
        Map<Long, Long> employeeToUser = queryService.allEmployeeRows().stream()
                .filter(r -> r.sysUserId() != null)
                .collect(Collectors.toMap(
                        AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                        AttendanceEmployeeRefMapper.EmployeeRow::sysUserId, (a, b) -> a));
        List<Long> receivers = new ArrayList<>();
        for (AttendanceMonthlyEntity row : monthlies) {
            if (onlyUnconfirmed && !Integer.valueOf(AttendanceConstants.CONFIRM_UNCONFIRMED)
                    .equals(row.getConfirmStatus())) {
                continue;
            }
            Long sysUserId = employeeToUser.get(row.getEmployeeId());
            if (sysUserId != null) {
                receivers.add(sysUserId);
            }
        }
        return receivers;
    }

    /** 目标月行 (按组/人收窄; 封账闸与收件人过滤共用一次取数; groupId 未传 = 不收窄) */
    private List<AttendanceMonthlyEntity> monthlyRows(int year, int month, Long groupId,
            List<Long> employeeIds) {
        List<Long> scoped = employeeIds == null ? List.of() : employeeIds;
        List<Long> groupMembers = groupId == null ? null : queryService.membersOf(groupId).stream()
                .map(AttendanceGroupMemberEntity::getEmployeeId).toList();
        if (groupMembers != null && groupMembers.isEmpty()) {
            return List.of();
        }
        return monthlyMapper.selectList(Wrappers.<AttendanceMonthlyEntity>lambdaQuery()
                .eq(AttendanceMonthlyEntity::getStatYear, year)
                .eq(AttendanceMonthlyEntity::getStatMonth, month)
                .in(!scoped.isEmpty(), AttendanceMonthlyEntity::getEmployeeId, scoped)
                .in(groupMembers != null, AttendanceMonthlyEntity::getEmployeeId, groupMembers));
    }
}
