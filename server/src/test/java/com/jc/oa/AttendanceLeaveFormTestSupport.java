package com.jc.oa;

import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.mapper.ApprovalFormMapper;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Autowired;

/** 请假闸测试夹具 (刀B 2026-11-06): 造公开端点已到不了的单据, 验回写兜底。 */
abstract class AttendanceLeaveFormTestSupport extends AttendanceTestSupport {

    @Autowired
    private ApprovalFormMapper approvalFormMapper;
    @Autowired
    private ApprovalStepMapper approvalStepMapper;

    /**
     * 直插审批中请假单 (绕开发起闸): 模拟并发窗口里预检同刻通过的第二单、规则上线前留下的存量在途单。
     * 单步链挂 approverUserId, 走 approve 验回写。
     */
    protected long insertLeaveForm(long applicantEmp, long approverUserId, int leaveType, String from, String to) {
        ApprovalFormEntity form = new ApprovalFormEntity();
        form.setFormType(9);
        form.setStatus(1);
        form.setApplicantUserId(userIdOf(applicantEmp));
        form.setReason("直插在途单");
        form.setStartDate(LocalDate.parse(from));
        form.setEndDate(LocalDate.parse(to));
        form.setLeaveType(leaveType);
        form.setDurationHours(new BigDecimal("7.5"));
        form.setCurrentSeq(1);
        form.setCurrentApproverUserId(approverUserId);
        approvalFormMapper.insert(form);
        ApprovalStepEntity step = new ApprovalStepEntity();
        step.setFormId(form.getId());
        step.setSeq(1);
        step.setNodeKind(1);
        step.setSignMode(1);
        step.setApproverUserId(approverUserId);
        approvalStepMapper.insert(step);
        return form.getId();
    }
}
