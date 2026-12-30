package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.LeaveApplyRequest;
import com.jc.oa.hros.personnel.dto.LeaveView;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.enums.LeaveReasonEnum;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.service.PersonnelLeaveWriteService;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 离职 (form_type=3) 审批通过回写 handler (审批完结联动刀 2026-11-04): 反查在途离职单
 * (approval_form_id 幂等锚) 命中 = 人事侧发起路径, 单据先行员工已置 3, 幂等跳过
 * (最后工作日由日巡 {@code sweepLeaveDates} 转 4+停账号); 未命中 (审批中心自助发起/手机端) 按
 * ext.employeeId 或事件申请人反查员工 + 事件 startDate (最后工作日) 建待确认离职单, 员工随单置 3。
 * 刀⑤: 类别空 = 本人发起未记类别 (落 NULL, 不再折「自动离职」), 原因文字/备注进说明/备注栏;
 * 非空类别仍校验合法。强一致: 员工不在 1/2 / 日期闸拒 / 待确认位被占 = 抛 BizException
 * 整体回滚审批; 员工解析不出或 startDate 缺 = 留痕跳过不炸审批人。
 */
@Slf4j
@Component
@Transactional
@RequiredArgsConstructor
public class PersonnelResignWritebackHandler implements ApprovalWritebackHandler {

    private final PersonnelLeaveWriteService leaveWriteService;
    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelApprovalWritebackSupport support;
    private final PersonnelEmployeeQueryService queryService;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.RESIGN.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        if (linkedSlipExists(event.formId())) {
            return;
        }
        Map<String, Object> ext = support.extOf(event);
        Long employeeId = employeeIdOf(event, ext);
        if (employeeId == null) {
            log.info(PersonnelFlowTexts.LOG_RESIGN_NO_EMPLOYEE, event.formId());
            return;
        }
        String leaveDate = OaTexts.blankToNull(event.startDate());
        if (leaveDate == null) {
            log.info(PersonnelFlowTexts.LOG_RESIGN_NO_DATE, event.formId());
            return;
        }
        Integer leaveType = PersonnelApprovalWritebackSupport.intOf(
                ext.get(PersonnelConstants.EXT_KEY_LEAVE_TYPE));
        if (!LeaveTypeEnum.valid(leaveType)) {
            leaveType = LeaveTypeEnum.VOLUNTARY.code();
            log.info(PersonnelFlowTexts.LOG_RESIGN_DEFAULTS, event.formId());
        }
        Integer leaveReason = PersonnelApprovalWritebackSupport.intOf(
                ext.get(PersonnelConstants.EXT_KEY_LEAVE_REASON));
        if (leaveReason != null && !LeaveReasonEnum.valid(leaveReason)) {
            throw PersonnelErrorCode.LEAVE_REASON_INVALID.of(leaveReason);
        }
        LeaveView view = leaveWriteService.apply(new LeaveApplyRequest(
                String.valueOf(employeeId), leaveType, leaveReason,
                textOf(ext, PersonnelConstants.EXT_KEY_LEAVE_REASON_DESC), leaveDate,
                textOf(ext, PersonnelConstants.EXT_KEY_REMARK), null, null));
        PersonnelLeaveEntity slip = leaveMapper.selectById(view.id());
        slip.setApprovalFormId(event.formId());
        leaveMapper.updateById(slip);
        log.info(PersonnelFlowTexts.LOG_RESIGN_WRITE_BACK, event.formId(), view.id());
    }

    /** 人事侧联动单幂等锚 (单据先行): 命中则不重建 */
    private boolean linkedSlipExists(long formId) {
        Long linked = leaveMapper.selectCount(Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                .eq(PersonnelLeaveEntity::getApprovalFormId, formId));
        if (linked != null && linked > 0) {
            log.info(PersonnelFlowTexts.LOG_RESIGN_LINKED_SKIP, formId);
            return true;
        }
        return false;
    }

    /** 离职员工: ext 优先, 缺 = 发起人档案反查 (刀⑤ 手机端兜底) */
    private Long employeeIdOf(ApprovalApprovedInput event, Map<String, Object> ext) {
        Long employeeId = support.employeeIdOf(ext);
        return employeeId != null ? employeeId
                : queryService.findIdBySysUserId(event.applicantUserId());
    }

    /** ext 文本 (空白折 null, 与人事侧 blankToNull 同口径) */
    private static String textOf(Map<String, Object> ext, String key) {
        return OaTexts.blankToNull(OaTexts.text(ext.get(key)));
    }
}
