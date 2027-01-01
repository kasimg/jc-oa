package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BasePortalPayrollFreezeEntity;
import com.jc.oa.baseoperating.mapper.BasePortalPayrollFreezeMapper;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 基地门户统一封账硬冻结守卫（07 号工单 / ADR 0031）：
 * - 同时检查考勤月封账（hros_att_group_month）与计薪月封账（base_portal_payroll_freeze）；
 * - 任一封账生效时，对员工录入、产量审批与出勤月报改判均拒绝写操作（BASEOP-1095）。
 */
@Service
@RequiredArgsConstructor
public class BasePortalMonthFreezeGuard {

    private final BasePortalImplicitAttGroupWriteService implicitAttGroupService;
    private final BasePortalPayrollFreezeMapper payrollFreezeMapper;

    public boolean isAttendanceSealed(Long baseId, YearMonth ym) {
        return implicitAttGroupService.isMonthSealed(baseId, ym);
    }

    public boolean isPayrollSealed(Long baseId, YearMonth ym) {
        BasePortalPayrollFreezeEntity row = payrollFreezeMapper.selectOne(
                Wrappers.<BasePortalPayrollFreezeEntity>lambdaQuery()
                        .eq(BasePortalPayrollFreezeEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalPayrollFreezeEntity::getBaseId, baseId)
                        .eq(BasePortalPayrollFreezeEntity::getYm, ym.toString())
                        .eq(BasePortalPayrollFreezeEntity::getPayrollSealed, Boolean.TRUE)
                        .last("LIMIT 1"));
        return row != null;
    }

    public boolean isMonthFrozen(Long baseId, YearMonth ym) {
        return isAttendanceSealed(baseId, ym) || isPayrollSealed(baseId, ym);
    }

    public void assertWritable(Long baseId, YearMonth ym) {
        if (isMonthFrozen(baseId, ym)) {
            throw BaseOperatingErrorCode.PORTAL_MONTH_FROZEN_WRITE_DENIED.of();
        }
    }

    public void assertWritable(Long baseId, LocalDate date) {
        if (date != null) {
            assertWritable(baseId, YearMonth.from(date));
        }
    }
}
