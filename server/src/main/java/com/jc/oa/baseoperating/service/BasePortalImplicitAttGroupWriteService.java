package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.hros.attendance.service.AttendanceBaseOperatingWriteService;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 隐式基地考勤组底座写服务（06 号工单 / ADR 0031）：
 * 委托 {@link AttendanceBaseOperatingWriteService} 窄门面操作隐式考勤组与月度封账/反封账，
 * 严守总纲 19b（绝不直触 hros.attendance 实体与 Mapper）。
 */
@Service
@RequiredArgsConstructor
public class BasePortalImplicitAttGroupWriteService {

    private final AttendanceBaseOperatingWriteService attWriteService;

    @Transactional
    public Long ensureImplicitGroup(Long baseId, String baseName) {
        return attWriteService.ensureImplicitGroup(baseId, baseName);
    }

    @Transactional(readOnly = true)
    public boolean isMonthSealed(Long baseId, YearMonth ym) {
        return attWriteService.isImplicitMonthSealed(baseId, ym);
    }

    @Transactional
    public void sealMonth(Long baseId, String baseName, YearMonth ym) {
        attWriteService.sealImplicitMonth(baseId, baseName, ym);
    }

    @Transactional
    public void unsealMonth(Long baseId, YearMonth ym, String reason) {
        if (reason == null || reason.isBlank()) {
            throw BaseOperatingErrorCode.PORTAL_UNSEAL_REASON_REQUIRED.of();
        }
        boolean unsealed = attWriteService.unsealImplicitMonth(baseId, ym, reason);
        if (!unsealed) {
            throw BaseOperatingErrorCode.PORTAL_MONTH_SEALED.withPrefix("", "当前月份尚未封账，无需反封账");
        }
    }
}
