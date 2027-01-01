package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalAttMonthlyOverrideRequest;
import com.jc.oa.baseoperating.dto.BasePortalAttMonthlySealRequest;
import com.jc.oa.baseoperating.dto.BasePortalAttMonthlyUnsealRequest;
import com.jc.oa.baseoperating.entity.BasePortalAttMonthlyOverrideEntity;
import com.jc.oa.baseoperating.mapper.BasePortalAttMonthlyOverrideMapper;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户出勤时间月报与单格改判服务（06 号工单 / ADR 0031）：
 * - 独立维护 6 色出勤状态与月报核定工时；
 * - 单格改判强制必填改判原因并写入 base_portal_att_monthly_override 留痕表；
 * - 严格保证绝不触碰或反写 base_portal_daily_entry（任务工时与任务产量/绩效）；
 * - 封账/反封账委托隐式基地考勤组底座（hros_att_group_month），仅基地负责人/人事可操作。
 */
@Service
@RequiredArgsConstructor
public class BasePortalAttendanceMonthlyWriteService {

    public static final Set<String> VALID_ATT_STATUSES =
            Set.of("normal", "late", "miss", "leave", "absent", "rest");
    private static final BigDecimal HALF = new BigDecimal("0.5");
    private static final BigDecimal MAX_HOURS = new BigDecimal("24");

    public record MonthlyCellView(
            String userId,
            String date,
            String attStatus,
            BigDecimal approvedHours,
            boolean overridden,
            String overrideReason,
            String operatorName,
            String updatedAt,
            boolean sealed,
            String implicitGroupId) {
    }

    private final BaseAccessScopeService scopeService;
    private final BasePortalContextService contextService;
    private final BasePortalImplicitAttGroupWriteService implicitGroupService;
    private final BasePortalAttMonthlyOverrideMapper overrideMapper;
    private final BasePortalMonthFreezeGuard freezeGuard;

    public List<MonthlyCellView> listMonthly(Long baseId, String ymStr) {
        scopeService.requireBaseAccess(baseId);
        YearMonth ym = parseYearMonth(ymStr);
        Long groupId = implicitGroupService.ensureImplicitGroup(baseId, null);
        boolean sealed = implicitGroupService.isMonthSealed(baseId, ym);

        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        List<BasePortalAttMonthlyOverrideEntity> overrides = overrideMapper.selectList(
                Wrappers.<BasePortalAttMonthlyOverrideEntity>lambdaQuery()
                        .eq(BasePortalAttMonthlyOverrideEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalAttMonthlyOverrideEntity::getBaseId, baseId)
                        .ge(BasePortalAttMonthlyOverrideEntity::getEntryDate, from)
                        .le(BasePortalAttMonthlyOverrideEntity::getEntryDate, to)
                        .orderByAsc(BasePortalAttMonthlyOverrideEntity::getId));

        Map<String, BasePortalAttMonthlyOverrideEntity> latest = new LinkedHashMap<>();
        for (BasePortalAttMonthlyOverrideEntity o : overrides) {
            latest.put(o.getUserId() + "__" + o.getEntryDate(), o);
        }

        return latest.values().stream()
                .map(o -> new MonthlyCellView(
                        String.valueOf(o.getUserId()),
                        o.getEntryDate().toString(),
                        o.getAttStatus(),
                        o.getApprovedHours(),
                        true,
                        o.getOverrideReason(),
                        o.getOperatorName(),
                        o.getUpdatedAt() == null ? null : o.getUpdatedAt().toString(),
                        sealed,
                        String.valueOf(groupId)))
                .toList();
    }

    /**
     * 写入单格出勤改判留痕（仅写 base_portal_att_monthly_override，绝不反写 base_portal_daily_entry）。
     */
    @Transactional
    public void saveOverride(BasePortalAttMonthlyOverrideRequest req) {
        scopeService.requireBaseAccess(req.baseId());
        BasePortalSchedulingWriteService.assertManageRoleAllowed(contextService.context(req.baseId()).portalRole());
        YearMonth ym = parseYearMonth(req.ym());
        freezeGuard.assertWritable(req.baseId(), ym);
        validateOverride(req.attStatus(), req.approvedHours(), req.overrideReason());

        BasePortalAttMonthlyOverrideEntity record = new BasePortalAttMonthlyOverrideEntity();
        record.setZone(BaseOperatingConstants.PORTAL_ZONE);
        record.setBaseId(req.baseId());
        record.setUserId(req.userId());
        record.setEntryDate(LocalDate.parse(req.date()));
        record.setAttStatus(req.attStatus());
        record.setApprovedHours(req.approvedHours());
        record.setOverrideReason(req.overrideReason().trim());
        record.setOperatorId(ActorUtils.require().userId());
        overrideMapper.insert(record);
    }

    @Transactional
    public void sealMonth(BasePortalAttMonthlySealRequest req) {
        scopeService.requireBaseAccess(req.baseId());
        BasePortalSchedulingWriteService.assertManageRoleAllowed(contextService.context(req.baseId()).portalRole());
        implicitGroupService.sealMonth(req.baseId(), null, parseYearMonth(req.ym()));
    }

    @Transactional
    public void unsealMonth(BasePortalAttMonthlyUnsealRequest req) {
        scopeService.requireBaseAccess(req.baseId());
        BasePortalSchedulingWriteService.assertManageRoleAllowed(contextService.context(req.baseId()).portalRole());
        implicitGroupService.unsealMonth(req.baseId(), parseYearMonth(req.ym()), req.reason());
    }

    /** 纯函数校验改判状态、工时步长与必填原因 */
    public static void validateOverride(String attStatus, BigDecimal approvedHours, String reason) {
        if (attStatus == null || !VALID_ATT_STATUSES.contains(attStatus)) {
            throw BaseOperatingErrorCode.PORTAL_ATT_STATUS_INVALID.of();
        }
        if (reason == null || reason.isBlank()) {
            throw BaseOperatingErrorCode.PORTAL_OVERRIDE_REASON_REQUIRED.of();
        }
        if (approvedHours == null
                || approvedHours.compareTo(BigDecimal.ZERO) < 0
                || approvedHours.compareTo(MAX_HOURS) > 0
                || approvedHours.remainder(HALF).compareTo(BigDecimal.ZERO) != 0) {
            throw BaseOperatingErrorCode.PORTAL_ENTRY_HOUR_STEP_INVALID.of();
        }
    }

    private static YearMonth parseYearMonth(String ym) {
        try {
            return YearMonth.parse(ym);
        } catch (Exception ex) {
            throw BaseOperatingErrorCode.TASK_YM_INVALID.of();
        }
    }
}
