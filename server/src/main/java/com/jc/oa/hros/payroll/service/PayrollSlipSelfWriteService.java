package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollSelfSlipFeedbackRequest;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipConfirmStatusEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollSlipBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工资条门户自助写服务 (刀8 V157): 本人行确认 (0/2 → 1) 与异议提交 (0/1/2 → 2)。
 * 身份闸三重: 行存在 + 行属本人 (会话反查, 禁传他人 id) + 批已发送 (未发送行门户不可见)。
 * 确认幂等 (已确认再确认静默成功); 异议可由任何状态提起 (确认后发现异议仍可转)。
 */
@Service
@RequiredArgsConstructor
public class PayrollSlipSelfWriteService {

    private final PayrollSlipRowMapper rowMapper;
    private final PayrollSlipBatchMapper batchMapper;
    private final PayrollFactory factory;
    private final PayrollQueryService queryService;

    /** 确认工资条 (0/2 → 1; 已确认幂等成功; 未发送/非本人/查无 SAL-1091) */
    @Transactional
    public void confirm(PayrollIdRequest req) {
        PayrollSlipRowEntity row = requireOwnRow(req.id());
        if (row.getConfirmStatus() != null
                && row.getConfirmStatus() == PayrollSlipConfirmStatusEnum.CONFIRMED.code()) {
            return;
        }
        row.setConfirmStatus(PayrollSlipConfirmStatusEnum.CONFIRMED.code());
        row.setConfirmedAt(OaTime.now());
        PayrollZoneSqlSupport.updateById(rowMapper, row, PayrollSlipRowEntity::getId, PayrollSlipRowEntity::getZone);
    }

    /** 提交异议 (任意确认态 → 2; 内容非空闸 SAL-1092 由请求校验前置, 服务端再兜一道) */
    @Transactional
    public void feedback(PayrollSelfSlipFeedbackRequest req) {
        if (!OaTexts.hasText(OaTexts.trim(req.feedbackText()))) {
            throw PayrollErrorCode.SLIP_FEEDBACK_BLANK.of();
        }
        PayrollSlipRowEntity row = requireOwnRow(req.id());
        row.setConfirmStatus(PayrollSlipConfirmStatusEnum.DISPUTED.code());
        row.setFeedbackText(OaTexts.text(OaTexts.trim(req.feedbackText())));
        row.setFeedbackAt(OaTime.now());
        PayrollZoneSqlSupport.updateById(rowMapper, row, PayrollSlipRowEntity::getId, PayrollSlipRowEntity::getZone);
    }

    /** 本人可操作行 (行存在 + 批已发送 + 行属会话本人; 任一不满足 SAL-1091 同词面不泄露存在性) */
    private PayrollSlipRowEntity requireOwnRow(String rawId) {
        PayrollSlipRowEntity row = PayrollZoneSqlSupport.selectById(rowMapper, PayrollSlipRowEntity::getId,
                PayrollSlipRowEntity::getZone, factory.requireId(rawId));
        Long selfEmployeeId = queryService.selfEmployeeId();
        if (row == null || selfEmployeeId == null
                || !selfEmployeeId.equals(row.getEmployeeId())) {
            throw PayrollErrorCode.SLIP_ROW_NOT_OWN.of();
        }
        PayrollSlipBatchEntity batch = PayrollZoneSqlSupport.selectById(batchMapper, PayrollSlipBatchEntity::getId,
                PayrollSlipBatchEntity::getZone, row.getBatchId());
        if (batch == null || batch.getStatus() == null
                || batch.getStatus() != PayrollSlipBatchStatusEnum.SENT.code()) {
            throw PayrollErrorCode.SLIP_ROW_NOT_OWN.of();
        }
        return row;
    }
}
