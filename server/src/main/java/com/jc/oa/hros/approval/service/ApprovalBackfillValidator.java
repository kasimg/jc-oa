package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 历史补录闸 (企微审批导入试点 v1 · D4): 管理员闸外置 {@link ApprovalAdminValidator} (APR-1144);
 * 另验原申请人 + 原发起时间 (ISO) + 导入批次必填, 申请人须可用账号。补录单不重跑今日
 * 考勤/发起范围规则 (历史单据按原口径, 见 ApprovalWriteService.launch)。
 */
@Component
@RequiredArgsConstructor
public class ApprovalBackfillValidator {

    private final ApprovalAdminValidator adminValidator;
    private final ApprovalQueryService queryService;

    /** 校验并解出补录上下文; 普通 /apply 不消费 (申请人与时刻取会话/服务端时钟) */
    public Backfill check(ApprovalApplyRequest req) {
        adminValidator.check(ApprovalErrorCode.BACKFILL_FORBIDDEN);
        LocalDateTime applyTime = OaTime.parseDateTime(req.applyTime());
        if (req.applicantUserId() == null || applyTime == null
                || !OaTexts.hasText(req.importBatch())) {
            throw ApprovalErrorCode.BACKFILL_INPUT_INVALID.of();
        }
        if (!queryService.activeUserIds().contains(req.applicantUserId())) {
            throw ApprovalErrorCode.BACKFILL_APPLICANT_INVALID.of(req.applicantUserId());
        }
        return new Backfill(req.applicantUserId(), applyTime, OaTexts.trim(req.importBatch()));
    }

    /** 补录上下文: 原申请人 + 原发起时间 + 批次标记 (非空 = 全链静默) */
    public record Backfill(Long applicantUserId, LocalDateTime applyTime, String batch) {
    }
}