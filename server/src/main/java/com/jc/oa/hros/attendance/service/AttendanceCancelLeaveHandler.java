package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.ApprovalAttendanceTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceWritebackSupport;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 销假 (form_type=32) 审批通过回写 handler (2026-11-01 缺陷 F1; 表单回写策略化刀自
 * {@code AttendanceApprovalWriteBackNotifier} 平移): 原单闸 (ATT-1072) →
 * 按原单扣减流水逐笔回滚 (天/分钟同回) → 受影响日期日结重算 (G12 销假自动恢复,
 * 2026-11-14 打卡解禁线刀①; 余下账务动作不变)。重算走 recalcForWriteBack: 未挂组留痕跳过、
 * 已封账月不翻案, 与本域其余回写同口径; handler 在审批事务 BEFORE_COMMIT 内直调 = 同事务。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceCancelLeaveHandler implements ApprovalWritebackHandler {

    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceApprovalRefMapper approvalRefMapper;
    private final AttendanceWritebackSupport support;
    private final AttendanceDailyWriteService dailyWriteService;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.CANCEL_LEAVE.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        Long employeeId = support.employeeIdOf(event.applicantUserId());
        Map<String, Object> ext = event.ext() == null ? Map.of() : OaJsonb.readMap(event.ext());
        Long originFormId = AttendanceWritebackSupport.parseLong(ext.get(AttendanceConstants.CANCEL_KEY_ORIGIN_FORM_ID));
        if (employeeId == null || originFormId == null) {
            log.warn(ApprovalAttendanceTexts.LOG_CANCEL_NO_ORIGIN, event.formId());
            throw AttendanceErrorCode.CANCEL_ORIGIN_INVALID.of();
        }
        AttendanceApprovalRefMapper.ApprovedLeaveRow origin = approvalRefMapper.approvedLeaveOf(
                originFormId, event.applicantUserId(), event.formId());
        if (origin == null) {
            throw AttendanceErrorCode.CANCEL_ORIGIN_INVALID.of();
        }
        int rolled = adjustService.cancelRollbackByOrigin(employeeId, originFormId);
        log.info(ApprovalAttendanceTexts.LOG_CANCEL_ROLLED, event.formId(), originFormId, rolled);
        // G12 销假恢复: 原单覆盖区间日结重算 (销假单自身失效走 mapper not-exists 子句, 重算即恢复)
        LocalDate from = origin.startDate();
        LocalDate to = origin.endDate() == null ? from : origin.endDate();
        dailyWriteService.recalcForWriteBack(employeeId, from, to);
    }
}
