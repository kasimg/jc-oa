package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.ApprovalAttendanceTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.attendance.service.support.AttendanceWritebackSupport;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 调换班 (form_type=30) 审批通过回写 handler (V148; 表单回写策略化刀自
 * {@code AttendanceApprovalWriteBackNotifier} 平移; V222 统一结算刀摘回写自动重算, 改排班
 * 账务动作保留, 日结月报改由人事手动重算与关口兜底): ext 必填 workDate/targetShiftId
 * → 改排班矩阵 (source=3)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceShiftExchangeHandler implements ApprovalWritebackHandler {

    private final AttendanceQueryService queryService;
    private final AttendanceScheduleWriteService scheduleWriteService;
    private final AttendanceWritebackSupport support;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.SHIFT_EXCHANGE.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        Long employeeId = support.employeeIdOf(event.applicantUserId());
        Map<String, Object> ext = event.ext() == null ? Map.of() : OaJsonb.readMap(event.ext());
        String workDate = AttendanceWritebackSupport.textOf(ext.get(AttendanceConstants.EXCHANGE_KEY_WORK_DATE));
        Long targetShiftId = AttendanceWritebackSupport.parseLong(ext.get(AttendanceConstants.EXCHANGE_KEY_TARGET_SHIFT_ID));
        if (employeeId == null || OaTexts.blankToNull(workDate) == null || targetShiftId == null) {
            log.warn(ApprovalAttendanceTexts.LOG_EXCHANGE_EXT_MISSING, event.formId());
            return;
        }
        var member = queryService.memberOfEmployee(employeeId);
        Long groupId = member == null ? null : member.getGroupId();
        if (groupId == null) {
            log.warn(ApprovalAttendanceTexts.LOG_EXCHANGE_NO_GROUP, event.formId());
            return;
        }
        scheduleWriteService.exchangeShift(employeeId, LocalDate.parse(workDate), targetShiftId, groupId);
        log.info(ApprovalAttendanceTexts.LOG_EXCHANGE_DONE, event.formId(), workDate);
    }
}
