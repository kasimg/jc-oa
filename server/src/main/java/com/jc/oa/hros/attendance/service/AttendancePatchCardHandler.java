package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.ApprovalAttendanceTexts;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.attendance.service.support.AttendanceWritebackSupport;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 补卡 (form_type=13) 审批通过回写 handler (V146; 表单回写策略化刀自
 * {@code AttendanceApprovalWriteBackNotifier} 平移, 逻辑零改动): ext 解析 → 补写流水 (source=5)
 * → 重算当日 + 当月 (ext 缺项留痕跳过不炸审批)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendancePatchCardHandler implements ApprovalWritebackHandler {

    private final AttendancePunchWriteService punchWriteService;
    private final AttendanceWritebackSupport support;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.PATCH_CARD.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        Long employeeId = support.employeeIdOf(event.applicantUserId());
        Map<String, Object> ext = event.ext() == null ? Map.of() : OaJsonb.readMap(event.ext());
        String workDate = AttendanceWritebackSupport.textOf(ext.get(ApprovalAttendanceTexts.KEY_WORK_DATE));
        String punchedAt = AttendanceWritebackSupport.textOf(ext.get(ApprovalAttendanceTexts.KEY_PUNCHED_AT));
        Object punchTypeRaw = ext.get(ApprovalAttendanceTexts.KEY_PUNCH_TYPE);
        if (employeeId == null || !OaTexts.hasText(workDate) || !OaTexts.hasText(punchedAt)
                || punchTypeRaw == null) {
            log.warn(ApprovalAttendanceTexts.LOG_PATCH_CARD_EXT_MISSING, event.formId());
            return;
        }
        Integer punchType = AttendanceWritebackSupport.intOf(punchTypeRaw);
        if (punchType == null) {
            log.warn(ApprovalAttendanceTexts.LOG_PATCH_CARD_TYPE_INVALID, event.formId());
            return;
        }
        LocalDateTime at;
        try {
            at = LocalDateTime.parse(OaTexts.trim(punchedAt), OaTime.DATE_TIME);
        } catch (DateTimeParseException e) {
            log.warn(ApprovalAttendanceTexts.LOG_PATCH_CARD_TIME_INVALID, event.formId());
            return;
        }
        punchWriteService.writeBackPatchCard(employeeId, punchType, at,
                AttendanceWritebackSupport.intOf(ext.get(ApprovalAttendanceTexts.KEY_STAGE_NO)));
        log.info(ApprovalAttendanceTexts.LOG_PATCH_CARD_DONE, event.formId(), workDate);
    }
}
