package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalScheduleBatchTemplateRequest;
import com.jc.oa.baseoperating.dto.BasePortalScheduleCellRequest;
import com.jc.oa.baseoperating.entity.BasePortalScheduleEntity;
import com.jc.oa.baseoperating.mapper.BasePortalScheduleMapper;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户极简排班服务（06 号工单 / ADR 0031）：
 * - 按「整基地 × 自然月」维护 base_portal_schedule；
 * - 支持一键按周模板铺排（std / single / shift）与单格调班；
 * - 权责硬拦截：仅基地负责人 / 总部兼管可写，任务负责人与员工只读。
 */
@Service
@RequiredArgsConstructor
public class BasePortalSchedulingWriteService {

    public static final Set<String> VALID_SHIFT_CODES = Set.of("day", "early", "late", "rest");
    public static final Set<String> VALID_TEMPLATE_KEYS = Set.of("std", "single", "shift");

    public record ScheduleRowView(
            String userId,
            String date,
            String shiftCode,
            BigDecimal plannedHours,
            boolean sealed) {
    }

    public record BatchSaveView(int savedCount) {
    }

    private final BaseAccessScopeService scopeService;
    private final BasePortalContextService contextService;
    private final BasePortalImplicitAttGroupWriteService implicitGroupService;
    private final BasePortalScheduleMapper scheduleMapper;

    public List<ScheduleRowView> listSchedules(Long baseId, String ymStr) {
        scopeService.requireBaseAccess(baseId);
        YearMonth ym = parseYearMonth(ymStr);
        boolean sealed = implicitGroupService.isMonthSealed(baseId, ym);

        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        List<BasePortalScheduleEntity> rows = scheduleMapper.selectList(
                Wrappers.<BasePortalScheduleEntity>lambdaQuery()
                        .eq(BasePortalScheduleEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalScheduleEntity::getBaseId, baseId)
                        .ge(BasePortalScheduleEntity::getScheduleDate, from)
                        .le(BasePortalScheduleEntity::getScheduleDate, to));
        return rows.stream()
                .map(r -> new ScheduleRowView(
                        String.valueOf(r.getUserId()),
                        r.getScheduleDate().toString(),
                        r.getShiftCode(),
                        r.getPlannedHours(),
                        sealed))
                .toList();
    }

    @Transactional
    public BatchSaveView batchApplyTemplate(BasePortalScheduleBatchTemplateRequest req) {
        scopeService.requireBaseAccess(req.baseId());
        requireManageRole(req.baseId());
        YearMonth ym = parseYearMonth(req.ym());
        if (!VALID_TEMPLATE_KEYS.contains(req.templateKey())) {
            throw BaseOperatingErrorCode.PORTAL_WEEK_TEMPLATE_INVALID.of();
        }
        if (implicitGroupService.isMonthSealed(req.baseId(), ym)) {
            throw BaseOperatingErrorCode.PORTAL_MONTH_SEALED.of();
        }
        implicitGroupService.ensureImplicitGroup(req.baseId(), null);

        List<Long> userIds = req.userIds() == null ? List.of() : req.userIds();
        int count = 0;
        for (Long userId : userIds) {
            if (userId == null) {
                continue;
            }
            for (int d = 1; d <= ym.lengthOfMonth(); d++) {
                LocalDate date = ym.atDay(d);
                String shiftCode = resolveShiftForTemplate(req.templateKey(), date.getDayOfWeek());
                upsertCell(req.baseId(), userId, date, shiftCode);
                count++;
            }
        }
        return new BatchSaveView(count);
    }

    @Transactional
    public void saveCell(BasePortalScheduleCellRequest req) {
        scopeService.requireBaseAccess(req.baseId());
        requireManageRole(req.baseId());
        YearMonth ym = parseYearMonth(req.ym());
        validateShiftCode(req.shiftCode());
        if (implicitGroupService.isMonthSealed(req.baseId(), ym)) {
            throw BaseOperatingErrorCode.PORTAL_MONTH_SEALED.of();
        }
        LocalDate date = LocalDate.parse(req.date());
        implicitGroupService.ensureImplicitGroup(req.baseId(), null);
        upsertCell(req.baseId(), req.userId(), date, req.shiftCode());
    }

    private void upsertCell(Long baseId, Long userId, LocalDate date, String shiftCode) {
        BigDecimal plannedHours = plannedHoursForShift(shiftCode);
        BasePortalScheduleEntity existing = scheduleMapper.selectOne(
                Wrappers.<BasePortalScheduleEntity>lambdaQuery()
                        .eq(BasePortalScheduleEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalScheduleEntity::getBaseId, baseId)
                        .eq(BasePortalScheduleEntity::getUserId, userId)
                        .eq(BasePortalScheduleEntity::getScheduleDate, date)
                        .last("LIMIT 1"));
        if (existing != null) {
            existing.setShiftCode(shiftCode);
            existing.setPlannedHours(plannedHours);
            scheduleMapper.updateById(existing);
            return;
        }
        BasePortalScheduleEntity entity = new BasePortalScheduleEntity();
        entity.setZone(BaseOperatingConstants.PORTAL_ZONE);
        entity.setBaseId(baseId);
        entity.setUserId(userId);
        entity.setScheduleDate(date);
        entity.setShiftCode(shiftCode);
        entity.setPlannedHours(plannedHours);
        scheduleMapper.insert(entity);
    }

    private void requireManageRole(Long baseId) {
        String role = contextService.context(baseId).portalRole();
        assertManageRoleAllowed(role);
    }

    /** 纯函数校验：仅基地负责人与总部兼管可操作排班与出勤月报写入 */
    public static void assertManageRoleAllowed(String portalRole) {
        if (!BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER.equals(portalRole)
                && !BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI.equals(portalRole)) {
            throw BaseOperatingErrorCode.PORTAL_SCHEDULE_FORBIDDEN.of();
        }
    }

    public static void validateShiftCode(String shiftCode) {
        if (shiftCode == null || !VALID_SHIFT_CODES.contains(shiftCode)) {
            throw BaseOperatingErrorCode.PORTAL_SHIFT_CODE_INVALID.of();
        }
    }

    public static String resolveShiftForTemplate(String templateKey, DayOfWeek dow) {
        int iso = dow.getValue();
        return switch (templateKey) {
            case "std" -> (iso >= 1 && iso <= 5) ? "day" : "rest";
            case "single" -> (iso >= 1 && iso <= 6) ? "day" : "rest";
            case "shift" -> {
                if (iso >= 1 && iso <= 3) {
                    yield "early";
                }
                if (iso >= 4 && iso <= 6) {
                    yield "late";
                }
                yield "rest";
            }
            default -> throw BaseOperatingErrorCode.PORTAL_WEEK_TEMPLATE_INVALID.of();
        };
    }

    public static BigDecimal plannedHoursForShift(String shiftCode) {
        return "rest".equals(shiftCode) ? BigDecimal.ZERO : new BigDecimal("8.00");
    }

    private static YearMonth parseYearMonth(String ym) {
        try {
            return YearMonth.parse(ym);
        } catch (Exception ex) {
            throw BaseOperatingErrorCode.TASK_YM_INVALID.of();
        }
    }
}
