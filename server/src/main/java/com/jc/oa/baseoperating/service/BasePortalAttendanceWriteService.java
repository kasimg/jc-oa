package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalClockInRequest;
import com.jc.oa.baseoperating.dto.BasePortalDailyEntryBatchSaveRequest;
import com.jc.oa.baseoperating.dto.BasePortalDailyEntryBatchSaveRequest.EntryLine;
import com.jc.oa.baseoperating.entity.BasePortalDailyEntryEntity;
import com.jc.oa.baseoperating.mapper.BasePortalDailyEntryMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper;
import com.jc.oa.baseoperating.mapper.BasePortalTaskReadMapper.PortalTaskRow;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户 Web 打卡与三合一统一录入写服务（03 号工单 / ADR 0031）：
 * 校验 (zone=2, base_id) 硬隔离、0.5h 步长、单日 <=24h、已审批只读锁及项目同步状态。
 */
@Service
@RequiredArgsConstructor
public class BasePortalAttendanceWriteService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal MAX_DAILY_HOURS = new BigDecimal("24");

    public record ClockInView(String entryDate, String clockInAt, String clockOutAt, String status) {
    }

    public record BatchSaveView(int savedCount, BigDecimal totalHours) {
    }

    private final BaseAccessScopeService scopeService;
    private final BasePortalDailyEntryMapper entryMapper;
    private final BasePortalTaskReadMapper taskReadMapper;
    private final BasePortalMonthFreezeGuard freezeGuard;

    @Transactional(rollbackFor = Exception.class)
    public ClockInView clockIn(BasePortalClockInRequest req) {
        scopeService.requireBaseAccess(req.baseId());
        Long userId = ActorUtils.require().userId();
        LocalDate entryDate = parseDate(req.entryDate());
        freezeGuard.assertWritable(req.baseId(), entryDate);
        String action = req.action().trim().toLowerCase(Locale.ROOT);
        if (!"in".equals(action) && !"out".equals(action)) {
            throw BaseOperatingErrorCode.PORTAL_PUNCH_ACTION_INVALID.of();
        }
        BasePortalDailyEntryEntity anchor = upsertClockAnchor(
                req.baseId(), userId, entryDate, action, OaTime.now().withNano(0));
        return new ClockInView(
                entryDate.toString(),
                anchor.getClockInAt() != null ? anchor.getClockInAt().format(OaTime.ISO) : null,
                anchor.getClockOutAt() != null ? anchor.getClockOutAt().format(OaTime.ISO) : null,
                anchor.getAttendanceStatus());
    }

    @Transactional(rollbackFor = Exception.class)
    public BatchSaveView batchSaveEntries(BasePortalDailyEntryBatchSaveRequest req) {
        scopeService.requireBaseAccess(req.baseId());
        Long userId = ActorUtils.require().userId();
        LocalDate entryDate = parseDate(req.entryDate());
        freezeGuard.assertWritable(req.baseId(), entryDate);
        List<BasePortalDailyEntryEntity> existingList = loadUserDayEntries(req.baseId(), userId, entryDate);
        assertNoneApproved(existingList);
        BigDecimal totalHours = validateEntryLines(req.lines());
        Map<Long, BasePortalDailyEntryEntity> existingByTask = indexByTask(existingList);
        String source = req.source() == null || req.source().isBlank() ? "batch" : req.source().trim();
        int savedCount = 0;
        for (EntryLine line : req.lines()) {
            if (saveOneLine(req.baseId(), userId, entryDate, source, line, existingByTask)) {
                savedCount++;
            }
        }
        return new BatchSaveView(savedCount, totalHours.setScale(1, RoundingMode.HALF_UP));
    }

    /** 纯静态校验：0.5h 步长、单日 <= 24h、产量非负 */
    public static BigDecimal validateEntryLines(List<EntryLine> lines) {
        BigDecimal total = ZERO;
        if (lines == null) {
            return total;
        }
        for (EntryLine line : lines) {
            BigDecimal hrs = line.hours() == null ? ZERO : line.hours();
            if (hrs.compareTo(ZERO) < 0 || hrs.compareTo(MAX_DAILY_HOURS) > 0
                    || hrs.remainder(HALF).compareTo(ZERO) != 0) {
                throw BaseOperatingErrorCode.PORTAL_ENTRY_HOUR_STEP_INVALID.of();
            }
            if (line.yieldQty() != null && line.yieldQty().compareTo(ZERO) < 0) {
                throw BaseOperatingErrorCode.PORTAL_ENTRY_YIELD_NEGATIVE.of();
            }
            total = total.add(hrs);
        }
        if (total.compareTo(MAX_DAILY_HOURS) > 0) {
            throw BaseOperatingErrorCode.PORTAL_ENTRY_DAILY_LIMIT_EXCEEDED.of();
        }
        return total;
    }

    private BasePortalDailyEntryEntity upsertClockAnchor(Long baseId, Long userId,
            LocalDate entryDate, String action, LocalDateTime now) {
        BasePortalDailyEntryEntity anchor = entryMapper.selectOne(
                Wrappers.<BasePortalDailyEntryEntity>lambdaQuery()
                        .eq(BasePortalDailyEntryEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalDailyEntryEntity::getBaseId, baseId)
                        .eq(BasePortalDailyEntryEntity::getUserId, userId)
                        .eq(BasePortalDailyEntryEntity::getEntryDate, entryDate)
                        .eq(BasePortalDailyEntryEntity::getTaskId, 0L)
                        .eq(BasePortalDailyEntryEntity::getDeleted, false)
                        .last("LIMIT 1"));
        if (anchor == null) {
            anchor = createAnchor(baseId, userId, entryDate, action, now);
            entryMapper.insert(anchor);
            return anchor;
        }
        if ("in".equals(action)) {
            if (anchor.getClockInAt() == null) {
                anchor.setClockInAt(now);
            }
        } else {
            anchor.setClockOutAt(now);
        }
        if (anchor.getClockInAt() != null && anchor.getClockOutAt() != null) {
            anchor.setAttendanceStatus("normal");
        }
        entryMapper.updateById(anchor);
        return anchor;
    }

    private static BasePortalDailyEntryEntity createAnchor(Long baseId, Long userId,
            LocalDate entryDate, String action, LocalDateTime now) {
        BasePortalDailyEntryEntity anchor = new BasePortalDailyEntryEntity();
        anchor.setZone(BaseOperatingConstants.PORTAL_ZONE);
        anchor.setBaseId(baseId);
        anchor.setUserId(userId);
        anchor.setEntryDate(entryDate);
        anchor.setTaskId(0L);
        anchor.setHours(ZERO);
        anchor.setAttendanceStatus("normal");
        anchor.setApprovalStatus("draft");
        anchor.setSource("web_punch");
        if ("in".equals(action)) {
            anchor.setClockInAt(now);
        } else {
            anchor.setClockOutAt(now);
        }
        return anchor;
    }

    private List<BasePortalDailyEntryEntity> loadUserDayEntries(Long baseId, Long userId, LocalDate entryDate) {
        return entryMapper.selectList(
                Wrappers.<BasePortalDailyEntryEntity>lambdaQuery()
                        .eq(BasePortalDailyEntryEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalDailyEntryEntity::getBaseId, baseId)
                        .eq(BasePortalDailyEntryEntity::getUserId, userId)
                        .eq(BasePortalDailyEntryEntity::getEntryDate, entryDate)
                        .eq(BasePortalDailyEntryEntity::getDeleted, false));
    }

    private static void assertNoneApproved(List<BasePortalDailyEntryEntity> list) {
        for (BasePortalDailyEntryEntity existing : list) {
            if ("approved".equals(existing.getApprovalStatus())) {
                throw BaseOperatingErrorCode.PORTAL_ENTRY_APPROVED_LOCKED.of();
            }
        }
    }

    private static Map<Long, BasePortalDailyEntryEntity> indexByTask(List<BasePortalDailyEntryEntity> list) {
        Map<Long, BasePortalDailyEntryEntity> map = new LinkedHashMap<>();
        for (BasePortalDailyEntryEntity e : list) {
            if (e.getTaskId() != null && e.getTaskId() > 0) {
                map.put(e.getTaskId(), e);
            }
        }
        return map;
    }

    private boolean saveOneLine(Long baseId, Long userId, LocalDate entryDate, String source,
            EntryLine line, Map<Long, BasePortalDailyEntryEntity> existingByTask) {
        BigDecimal hrs = line.hours() == null ? ZERO : line.hours();
        BigDecimal qty = line.yieldQty();
        boolean hasValue = hrs.compareTo(ZERO) > 0 || (qty != null && qty.compareTo(ZERO) > 0);
        if (!hasValue && !existingByTask.containsKey(line.taskId())) {
            return false;
        }
        if (hasValue) {
            verifyTaskProjectActive(baseId, line.taskId());
        }
        BasePortalDailyEntryEntity entity = existingByTask.get(line.taskId());
        if (entity == null) {
            entity = new BasePortalDailyEntryEntity();
            entity.setZone(BaseOperatingConstants.PORTAL_ZONE);
            entity.setBaseId(baseId);
            entity.setUserId(userId);
            entity.setEntryDate(entryDate);
            entity.setTaskId(line.taskId());
            entity.setHours(hrs);
            entity.setYieldQty(qty);
            entity.setAttendanceStatus("normal");
            entity.setApprovalStatus("pending");
            entity.setSource(source);
            entryMapper.insert(entity);
            return true;
        }
        entity.setHours(hrs);
        entity.setYieldQty(qty);
        entity.setApprovalStatus("pending");
        entity.setRejectReason(null);
        entity.setSource(source);
        entryMapper.updateById(entity);
        return true;
    }

    private void verifyTaskProjectActive(Long baseId, Long taskId) {
        PortalTaskRow task = taskReadMapper.findByBaseAndId(baseId, taskId);
        if (task == null) {
            throw BaseOperatingErrorCode.PORTAL_TASK_NOT_FOUND.of();
        }
        if (!"in_progress".equals(BasePortalTaskWriteService.normalizeProjectStatus(task.projectStatus()))) {
            throw BaseOperatingErrorCode.PORTAL_TASK_PROJECT_NOT_ACTIVE.of();
        }
    }

    private static LocalDate parseDate(String dateStr) {
        try {
            return LocalDate.parse(dateStr);
        } catch (DateTimeParseException | NullPointerException ex) {
            throw BaseOperatingErrorCode.PORTAL_ENTRY_DATE_INVALID.of();
        }
    }
}
