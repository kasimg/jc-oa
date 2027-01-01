package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BasePortalDailyEntryEntity;
import com.jc.oa.baseoperating.mapper.BasePortalDailyEntryMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper.PortalTaskRow;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户考勤看板只读查询服务（03 号工单 / ADR 0031）：
 * 强制 (zone=2, base_id) 硬隔离，通过本域 BasePortalTaskReadMapper 组装任务投影（总纲 19b）。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BasePortalAttendanceQueryService {

    public record AttendanceTaskSegmentView(
            String taskId, String taskTitle, String projectId, String projectName,
            String projectCode, String projectStatus, String unit, BigDecimal hours,
            BigDecimal yieldQty, String approvalStatus, String rejectReason) {
    }

    public record AttendanceDayView(
            String date, int weekday, String status, String clockInAt, String clockOutAt,
            String approvalStatus, String rejectReason, BigDecimal totalHours,
            List<AttendanceTaskSegmentView> taskSegments, boolean isRest,
            boolean isToday, boolean isFuture) {
    }

    private final BaseAccessScopeService scopeService;
    private final BasePortalDailyEntryMapper entryMapper;
    private final BasePortalTaskReadMapper taskReadMapper;

    public List<AttendanceDayView> listAttendanceBoard(Long baseId, String ym) {
        scopeService.requireBaseAccess(baseId);
        Long userId = ActorUtils.require().userId();
        YearMonth month = parseMonth(ym);
        LocalDate today = OaTime.today();
        List<BasePortalDailyEntryEntity> rows = entryMapper.selectList(
                Wrappers.<BasePortalDailyEntryEntity>lambdaQuery()
                        .eq(BasePortalDailyEntryEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalDailyEntryEntity::getBaseId, baseId)
                        .eq(BasePortalDailyEntryEntity::getUserId, userId)
                        .eq(BasePortalDailyEntryEntity::getDeleted, false)
                        .between(BasePortalDailyEntryEntity::getEntryDate, month.atDay(1), month.atEndOfMonth())
                        .orderByAsc(BasePortalDailyEntryEntity::getEntryDate, BasePortalDailyEntryEntity::getTaskId));
        Map<LocalDate, List<BasePortalDailyEntryEntity>> byDate = groupByDate(rows);
        Map<Long, PortalTaskRow> taskMap = loadTaskMap(baseId);
        List<AttendanceDayView> result = new ArrayList<>();
        for (int d = 1; d <= month.lengthOfMonth(); d++) {
            LocalDate date = month.atDay(d);
            result.add(buildDayView(date, byDate.getOrDefault(date, List.of()), taskMap, today));
        }
        return result;
    }

    private AttendanceDayView buildDayView(LocalDate date, List<BasePortalDailyEntryEntity> dayEntries,
            Map<Long, PortalTaskRow> taskMap, LocalDate today) {
        boolean isWeekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
        boolean isFuture = date.isAfter(today);
        LocalDateTime clockIn = null;
        LocalDateTime clockOut = null;
        BigDecimal totalHours = BigDecimal.ZERO;
        String approvalStatus = "draft";
        String rejectReason = "";
        String attStatus = isWeekend ? "rest" : (isFuture ? "normal" : "miss");
        List<AttendanceTaskSegmentView> segments = new ArrayList<>();
        for (BasePortalDailyEntryEntity e : dayEntries) {
            clockIn = earliest(clockIn, e.getClockInAt());
            clockOut = latest(clockOut, e.getClockOutAt());
            if (e.getAttendanceStatus() != null && !e.getAttendanceStatus().isBlank()) {
                attStatus = e.getAttendanceStatus();
            }
            approvalStatus = mergeApprovalStatus(approvalStatus, e.getApprovalStatus());
            if ("rejected".equals(e.getApprovalStatus()) && e.getRejectReason() != null) {
                rejectReason = e.getRejectReason();
            }
            if (e.getTaskId() != null && e.getTaskId() > 0) {
                BigDecimal hrs = e.getHours() == null ? BigDecimal.ZERO : e.getHours();
                totalHours = totalHours.add(hrs);
                segments.add(toSegment(e, taskMap.get(e.getTaskId()), hrs));
            }
        }
        if (dayEntries.isEmpty() && isWeekend) {
            attStatus = "rest";
        }
        return new AttendanceDayView(
                date.toString(), date.getDayOfWeek().getValue(), attStatus,
                clockIn != null ? clockIn.format(OaTime.ISO) : null,
                clockOut != null ? clockOut.format(OaTime.ISO) : null,
                approvalStatus, rejectReason, totalHours.setScale(1, RoundingMode.HALF_UP),
                segments, "rest".equals(attStatus), date.equals(today), isFuture);
    }

    private static AttendanceTaskSegmentView toSegment(BasePortalDailyEntryEntity e,
            PortalTaskRow task, BigDecimal hrs) {
        String pStatus = task != null
                ? BasePortalTaskWriteService.normalizeProjectStatus(task.projectStatus())
                : "in_progress";
        return new AttendanceTaskSegmentView(
                String.valueOf(e.getTaskId()),
                task != null ? task.title() : ("任务#" + e.getTaskId()),
                task != null ? String.valueOf(task.projectId()) : "",
                task != null ? task.projectName() : "",
                task != null ? task.projectCode() : "",
                pStatus,
                task != null ? task.unit() : "件",
                hrs, e.getYieldQty(),
                e.getApprovalStatus() != null ? e.getApprovalStatus() : "draft",
                e.getRejectReason() != null ? e.getRejectReason() : "");
    }

    private Map<Long, PortalTaskRow> loadTaskMap(Long baseId) {
        Map<Long, PortalTaskRow> map = new LinkedHashMap<>();
        for (PortalTaskRow row : taskReadMapper.listByBaseId(baseId)) {
            map.put(row.id(), row);
        }
        return map;
    }

    private static Map<LocalDate, List<BasePortalDailyEntryEntity>> groupByDate(
            List<BasePortalDailyEntryEntity> rows) {
        Map<LocalDate, List<BasePortalDailyEntryEntity>> byDate = new LinkedHashMap<>();
        for (BasePortalDailyEntryEntity row : rows) {
            byDate.computeIfAbsent(row.getEntryDate(), k -> new ArrayList<>()).add(row);
        }
        return byDate;
    }

    private static String mergeApprovalStatus(String current, String incoming) {
        if ("approved".equals(incoming)) {
            return "approved";
        }
        if ("rejected".equals(incoming) && !"approved".equals(current)) {
            return "rejected";
        }
        if ("pending".equals(incoming) && "draft".equals(current)) {
            return "pending";
        }
        return current;
    }

    private static LocalDateTime earliest(LocalDateTime a, LocalDateTime b) {
        if (b == null) {
            return a;
        }
        return a == null || b.isBefore(a) ? b : a;
    }

    private static LocalDateTime latest(LocalDateTime a, LocalDateTime b) {
        if (b == null) {
            return a;
        }
        return a == null || b.isAfter(a) ? b : a;
    }

    private static YearMonth parseMonth(String ym) {
        try {
            return YearMonth.parse(ym);
        } catch (DateTimeParseException | NullPointerException ex) {
            throw BaseOperatingErrorCode.TASK_YM_INVALID.of();
        }
    }
}
