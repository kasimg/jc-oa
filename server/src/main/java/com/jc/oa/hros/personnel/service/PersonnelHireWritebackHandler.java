package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.ConfirmEntryRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.service.PersonnelEmployeeWriteService;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 录用 (form_type=1) 审批通过回写 handler (审批完结联动刀 2026-11-04, 翻 V143「纯展示不闸」):
 * 录用单通过 = 确认入职 —— ext.employeeId 定位待入职员工 (-1), 复用
 * {@link PersonnelEmployeeWriteService#confirmEntry} 全部闸 (状态机/入职日期/任职段/人事动态),
 * 入职日 = 事件 startDate ?: 档案 hireDate, 试用期 = 档案值。
 * 强一致: 员工不在待入职态 / 日期闸拒 = 抛 BizException 整体回滚审批;
 * ext 缺 employeeId (未关联员工的通知型录用单) = 留痕跳过不炸审批人。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersonnelHireWritebackHandler implements ApprovalWritebackHandler {

    private final PersonnelEmployeeWriteService employeeWriteService;
    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelApprovalWritebackSupport support;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.HIRE.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        Long employeeId = support.employeeIdOf(support.extOf(event));
        if (employeeId == null) {
            log.info(PersonnelFlowTexts.LOG_HIRE_NO_EMPLOYEE, event.formId());
            return;
        }
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(employeeId));
        String hireDate = OaTexts.blankToNull(event.startDate());
        if (hireDate == null && employee.getHireDate() != null) {
            hireDate = OaTime.DATE.format(employee.getHireDate());
        }
        if (hireDate == null) {
            log.info(PersonnelFlowTexts.LOG_HIRE_NO_DATE, event.formId());
            return;
        }
        int probation = employee.getProbationMonths() == null ? 0 : employee.getProbationMonths();
        employeeWriteService.confirmEntry(new ConfirmEntryRequest(
                String.valueOf(employeeId), hireDate, probation,
                null, null, null, null, null));
        log.info(PersonnelFlowTexts.LOG_HIRE_WRITEBACK, event.formId(), employeeId, hireDate);
    }
}
