package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.approval.service.ApprovalApplyWriteService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 人事单据发起审批写手 (审批单创建的唯一出口) (P2 审批联动; 2026-11-04 联动刀翻 V143 定案):
 * 人事写服务在同事务内调 approval 域 apply 建审批单, 回写单据 approval_form_id;
 * 审批通过**回写人事状态** (全自动生效: 转正→formalize / 离职→建单置3 (人事侧发起=幂等跳过,
 * 日巡转终态+停账号) / 异动→confirm 生效; 见 personnel/writeback 四 handler, 强一致——
 * 业务闸拒 = 审批整体回滚)。startDate = 单据关键日 (转正日/最后工作日/异动生效日),
 * 人事四型 endDateRequired=false 止日不传。
 * ext 恒带 employeeId (单据关键人): 回写联动锚 + 审批单自解释。
 */
@Component
@RequiredArgsConstructor
public class PersonnelApprovalWriter {

    private final ApprovalApplyWriteService approvalWriteService;

    /** 人事单据发起审批 (formType: 2 转正 / 3 离职 / 4 调岗 / 1 录用) → 审批单 id */
    public long create(int formType, Long employeeId, List<String> approverUserIds,
            String reason, String startDate) {
        List<String> chain = approverUserIds == null ? List.of() : approverUserIds;
        if (chain.isEmpty()) {
            throw PersonnelErrorCode.APPROVAL_CHAIN_REQUIRED.of();
        }
        ApprovalDetailView detail = approvalWriteService.apply(new ApprovalApplyRequest(
                formType, chain, null, reason, startDate, null, null, null, null, null,
                extOf(employeeId), null, null, null, null, null));
        return detail.form().id();
    }

    /** 单据关键人随 ext 走 (JSONB 对象单键; 无员工不带 = null) */
    private String extOf(Long employeeId) {
        if (employeeId == null) {
            return null;
        }
        return OaJsonb.write(Map.of(PersonnelConstants.EXT_KEY_EMPLOYEE_ID,
                String.valueOf(employeeId)));
    }
}
