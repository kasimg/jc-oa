package com.jc.oa.ai.service;

import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.security.AiPrincipalHolder;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.hros.attendance.AttendanceConstants;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 排班导入规则闸 (红线 I-24 校验外置):
 * 请求主体必认人 (未认人 AI-0001) + 排班编辑点闸 (attendance.schedule.edit, 越权 AI-0008 并落审计).
 */
@Component
@RequiredArgsConstructor
public class AiAttendanceScheduleImportValidator {

    private final PointGate gate;
    private final AiAuditService audit;

    public AiKeyPrincipal requirePrincipal() {
        AiKeyPrincipal principal = AiPrincipalHolder.current();
        if (principal == null) {
            throw AiErrorCode.UNAUTHORIZED.of();
        }
        return principal;
    }

    public void requireScheduleEdit(AiKeyPrincipal principal, String operation, String params) {
        if (!gate.holds(AttendanceConstants.SCHEDULE_EDIT_POINT)) {
            audit.record(principal, operation, params, AiStatusEnum.FORBIDDEN.name(),
                    AiErrorCode.FORBIDDEN.code(), AiErrorCode.FORBIDDEN.message(), List.of());
            throw AiErrorCode.FORBIDDEN.of();
        }
    }
}