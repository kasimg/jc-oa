package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery;
import com.jc.oa.hros.attendance.service.AttendanceReportCalendarQuery.MemberRow;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.entity.WorkReportRemindEntity;
import com.jc.oa.report.entity.WorkReportWhitelistEntity;
import com.jc.oa.report.mapper.WorkReportRemindMapper;
import com.jc.oa.report.mapper.WorkReportWhitelistMapper;
import com.jc.oa.report.mapping.ReportMapping;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 每日提醒写服务 (D22): 截止日 09:00 起每天扫一次, 只发「截止日就是今天、且那一篇还没交」的
 * 考勤组成员 (已交判法与判定算法同源, 顺延场景跟着截止日走; 窗口刚开 17:50 不催)。
 *
 * <p>台账唯一键 = (period_date = 应交日 X, user_id), 复用 work_report_remind (V203);
 * 发信幂等仍靠 {@code update ... where sent_at is null} 认领。扫描每日一次 (内存日闸),
 * 重启后当日再扫一次由台账兜住「一天一声」。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportReminderWriteService {

    /** 一轮扫描结果 (截止日未交 / 补建台账 / 实际发出; 差额 = 已交或被别轮认领) */
    public record ScanResult(int missing, int created, int fired) {
    }

    private final WorkReportRemindMapper remindMapper;
    private final WorkReportWhitelistMapper whitelistMapper;
    private final AttendanceReportCalendarQuery calendarQuery;
    private final ReportComposeWindowQuery composeWindowQuery;
    private final ReportNotifier notifier;

    /** 每日扫描日闸 (单实例; 重启丢值也只由台账兜一次重复扫) */
    private volatile LocalDate lastScanDate;

    /** 扫描一轮 (09:00 起每天一次; 扫描器每分钟调一次) */
    @Transactional
    public ScanResult fireDue() {
        LocalDateTime now = OaTime.now();
        if (now.toLocalTime().isBefore(LocalTime.parse(ReportConstants.REMIND_LINE))) {
            return empty();
        }
        LocalDate today = now.toLocalDate();
        if (today.equals(lastScanDate)) {
            return empty();
        }
        ScanResult result = scan(now);
        lastScanDate = today;
        return result;
    }

    /** 候选 = 截止日今天且 [X,D) 无提交行的人 (未挂组/未绑账号/白名单不进) */
    private ScanResult scan(LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        Set<Long> whitelisted = whitelistEmployeeIds();
        List<Candidate> candidates = new ArrayList<>();
        for (MemberRow member : calendarQuery.members()) {
            if (member.sysUserId() == null || whitelisted.contains(member.employeeId())) {
                continue;
            }
            ReportComposeWindowQuery.WindowState state =
                    composeWindowQuery.stateOf(member.sysUserId(), now);
            if (state.deadline() != null && state.deadline().equals(today) && !state.submitted()) {
                candidates.add(new Candidate(state.dueDate(), member.sysUserId()));
            }
        }
        int created = ensureRows(candidates);
        int fired = fireUnsent(candidates, now);
        return new ScanResult(candidates.size(), created, fired);
    }

    /** 当前白名单员工 id 集 (长期开关现态; 加入/移出即时影响后续扫描) */
    private Set<Long> whitelistEmployeeIds() {
        Set<Long> ids = new HashSet<>();
        for (WorkReportWhitelistEntity row : whitelistMapper.selectList(
                Wrappers.<WorkReportWhitelistEntity>lambdaQuery())) {
            ids.add(row.getEmployeeId());
        }
        return ids;
    }

    /** 补台账 (按应交日 X 分组; 缺行才建, 唯一索引兜底) */
    private int ensureRows(List<Candidate> candidates) {
        Map<LocalDate, List<Candidate>> byDate = candidates.stream()
                .collect(Collectors.groupingBy(Candidate::dueDate));
        int created = 0;
        for (Map.Entry<LocalDate, List<Candidate>> entry : byDate.entrySet()) {
            Set<Long> users = new HashSet<>(remindMapper.userIdsFor(entry.getKey()));
            for (Candidate candidate : entry.getValue()) {
                if (!users.add(candidate.userId())) {
                    continue;
                }
                WorkReportRemindEntity row = new WorkReportRemindEntity();
                row.setPeriodDate(candidate.dueDate());
                row.setUserId(candidate.userId());
                remindMapper.insert(row);
                created++;
            }
        }
        return created;
    }

    /** 认领发信 (抢不到 = 已发过) */
    private int fireUnsent(List<Candidate> candidates, LocalDateTime now) {
        Set<LocalDate> dates = new LinkedHashSet<>();
        for (Candidate candidate : candidates) {
            dates.add(candidate.dueDate());
        }
        int fired = 0;
        for (LocalDate date : dates) {
            for (WorkReportRemindEntity row : remindMapper.unsentFor(date,
                    ReportConstants.SCAN_LIMIT)) {
                if (remindMapper.claim(row.getId(), now) == 0) {
                    continue;
                }
                notifier.remind(row.getUserId(), ReportMapping.dateText(date));
                fired++;
            }
        }
        return fired;
    }

    private static ScanResult empty() {
        return new ScanResult(0, 0, 0);
    }

    /** 候选行 (应交日 + 人) */
    private record Candidate(LocalDate dueDate, long userId) {
    }
}