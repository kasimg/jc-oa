package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.service.support.AttendanceWritebackSupport;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 加班 (form_type=12) 审批通过回写 handler (V199/V201 工资考勤全链刀② C1–C4/E2; 表单回写策略化刀
 * 自 {@code AttendanceOvertimeWriteBackNotifier} 平移): ext.startTime/endTime 必带
 * (无时刻不入账, 加班唯一来源 = 带时刻单据); 时长按打卡计 (AttendanceOvertimeSupport: 工作日 =
 * 申请开始 → 下班卡; 休息日 = 申请时段 ∩ 上下班卡 − 午休); 当天下班卡已有才入账 (C2/OT08),
 * 1:1 按分钟转入调休余额 (按单幂等); 批时该月已锁不影响入账 (OT10, 入账不过月锁)。
 * 入账算法单源 = {@link AttendanceOvertimeCreditWriteService}; 后补下班卡的追溯入账 (OT08)
 * 由日结重算调其 catchUp 补账, 本 handler 只在批时试一次。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceOvertimeHandler implements ApprovalWritebackHandler {

    private final AttendanceWritebackSupport support;
    private final AttendanceOvertimeCreditWriteService creditService;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.OVERTIME.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        Long employeeId = support.employeeIdOf(event.applicantUserId());
        if (employeeId == null || OaTexts.blankToNull(event.startDate()) == null) {
            return;
        }
        LocalDate date = LocalDate.parse(event.startDate());
        Map<String, Object> ext = OaTexts.hasText(event.ext()) ? OaJsonb.readMap(event.ext()) : Map.of();
        LocalTime start = timeOf(ext.get(AttendanceArchiveConstants.EXT_KEY_START_TIME));
        LocalTime end = timeOf(ext.get(AttendanceArchiveConstants.EXT_KEY_END_TIME));
        if (start == null || end == null) {
            log.info(AttendanceArchiveConstants.LOG_OVERTIME_NO_TIME, event.formId());
            return;
        }
        creditService.credit(employeeId, event.formId(), date, start, end);
    }

    /** HH:mm 解析 (空/非法 → null, 调用方折「无时刻」不入账; 追溯补账同源) */
    public static LocalTime timeOf(Object raw) {
        if (raw == null || !OaTexts.hasText(String.valueOf(raw))) {
            return null;
        }
        try {
            return LocalTime.parse(OaTexts.trim(String.valueOf(raw)));
        } catch (DateTimeParseException e) {
            // swallow-ok: HH:mm 时刻容错解析, 非法折「无时刻」不入账 (暂无对应 OaTime 单点)
            return null;
        }
    }
}
