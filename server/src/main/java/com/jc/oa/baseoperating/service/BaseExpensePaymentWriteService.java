package com.jc.oa.baseoperating.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BaseExpenseDetailView;
import com.jc.oa.baseoperating.dto.BaseExpenseFollowUpRequest;
import com.jc.oa.baseoperating.dto.BaseExpensePayableVoidRequest;
import com.jc.oa.baseoperating.dto.BaseExpensePaymentAddRequest;
import com.jc.oa.baseoperating.entity.BaseExpensePaymentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.factory.BaseOperatingExpenseFactory;
import com.jc.oa.baseoperating.mapper.BaseExpenseLogMapper;
import com.jc.oa.baseoperating.mapper.BaseExpensePaymentMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpensePaymentMapping;
import com.jc.oa.baseoperating.service.BaseExpensePaymentValidator.ValidatedPaymentInput;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地支出收付流水（append-only）、跟进切换与财务无流水软作废写服务（权限 baseoperating.payment）。
 * 登记首笔流水与软作废均对 base_operating_expense 加行级排他锁 FOR UPDATE，并发互斥。
 */
@Service
@RequiredArgsConstructor
public class BaseExpensePaymentWriteService {

    private final BaseAccessScopeService accessScopeService;
    private final BaseExpensePaymentValidator validator;
    private final BaseOperatingExpenseFactory factory;
    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseExpensePaymentMapper paymentMapper;
    private final BaseExpenseLogMapper logMapper;
    private final BaseOperatingExpenseQueryService queryService;

    @Transactional
    public BaseExpenseDetailView addPayment(BaseExpensePaymentAddRequest req) {
        BaseOperatingExpenseEntity entity = validator.requireExpenseForUpdate(req.expenseId());
        accessScopeService.requireBaseAccess(entity.getBaseId());
        ValidatedPaymentInput input = validator.requirePaymentAddable(
                entity, req.paidOn(), req.amount(), req.payAccount(), req.serialNo());

        Long actorId = ActorUtils.idOrNull();
        String actorName = ActorUtils.nicknameOrSystem();
        LocalDateTime now = OaTime.now();
        String remark = OaTexts.text(OaTexts.trim(req.remark()));
        String attachmentsJson = BaseOperatingExpenseMapping.attachmentsJson(req.attachments());
        BaseExpensePaymentEntity payment = factory.payment(
                entity.getId(), entity.getBaseId(), input.paidOn(), input.amount(),
                input.payAccount(), attachmentsJson, remark, input.serialNo(),
                actorId, actorName, now);
        insertPaymentGuarded(payment, input.serialNo());

        BigDecimal netPaid = OaMoneyUtils.cents(paymentMapper.sumAmountByExpenseId(entity.getId()));
        BigDecimal diff = OaMoneyUtils.diffCents(netPaid, OaMoneyUtils.cents(entity.getAmount()));
        String logReason = formatPaymentLogReason(input.serialNo(), input.amount(), remark);
        String afterJson = BaseOperatingExpensePaymentMapping.paymentLogSnapshotJson(payment, netPaid, diff);
        logMapper.insert(factory.log(entity.getId(), BaseOperatingConstants.EXPENSE_ACTION_PAYMENT,
                actorId, actorName, logReason, null, afterJson));

        autoResumeFollowUpIfNeeded(entity, diff, actorId, actorName, now);
        return queryService.detail(entity.getId());
    }

    @Transactional
    public BaseExpenseDetailView setFollowUp(BaseExpenseFollowUpRequest req) {
        BaseOperatingExpenseEntity entity = validator.requireExpenseForUpdate(req.expenseId());
        accessScopeService.requireBaseAccess(entity.getBaseId());
        validator.requireFollowUpOperable(entity);

        boolean stopped = Boolean.TRUE.equals(req.stopped());
        String note = OaTexts.text(OaTexts.trim(req.note()));
        Long actorId = ActorUtils.idOrNull();
        String actorName = ActorUtils.nicknameOrSystem();
        LocalDateTime now = OaTime.now();

        entity.setFollowUpStopped(stopped);
        entity.setFollowUpNote(note);
        entity.setFollowUpBy(actorId);
        entity.setFollowUpAt(now);
        expenseMapper.updateById(entity);

        String action = stopped
                ? BaseOperatingConstants.EXPENSE_ACTION_STOP_FOLLOW
                : BaseOperatingConstants.EXPENSE_ACTION_RESUME_FOLLOW;
        logMapper.insert(factory.log(entity.getId(), action, actorId, actorName, note, null, null));
        return queryService.detail(entity.getId());
    }

    @Transactional
    public BaseExpenseDetailView voidPayable(BaseExpensePayableVoidRequest req) {
        BaseOperatingExpenseEntity entity = validator.requireExpenseForUpdate(req.id());
        accessScopeService.requireBaseAccess(entity.getBaseId());
        long paymentCount = paymentMapper.countByExpenseId(entity.getId());
        String voidReason = validator.requirePayableVoidable(entity, paymentCount, req.reason());

        String beforeJson = BaseOperatingExpenseMapping.snapshotJson(entity);
        Long actorId = ActorUtils.idOrNull();
        String actorName = ActorUtils.nicknameOrSystem();
        LocalDateTime now = OaTime.now();

        entity.setVoided(Boolean.TRUE);
        entity.setVoidReason(voidReason);
        entity.setVoidedBy(actorId);
        entity.setVoidedByName(actorName);
        entity.setVoidedAt(now);
        expenseMapper.updateById(entity);

        String afterJson = BaseOperatingExpenseMapping.snapshotJson(entity);
        logMapper.insert(factory.log(entity.getId(), BaseOperatingConstants.EXPENSE_ACTION_VOID,
                actorId, actorName, voidReason, beforeJson, afterJson));
        return queryService.detail(entity.getId());
    }

    private void insertPaymentGuarded(BaseExpensePaymentEntity payment, String serialNo) {
        try {
            paymentMapper.insert(payment);
        } catch (DuplicateKeyException ex) {
            throw BaseOperatingErrorCode.EXPENSE_PAYMENT_SERIAL_DUPLICATE.of(serialNo, ex);
        }
    }

    private void autoResumeFollowUpIfNeeded(
            BaseOperatingExpenseEntity entity,
            BigDecimal diff,
            Long actorId,
            String actorName,
            LocalDateTime now) {
        if (!Boolean.TRUE.equals(entity.getFollowUpStopped())) {
            return;
        }
        entity.setFollowUpStopped(Boolean.FALSE);
        entity.setFollowUpNote(EMPTY);
        entity.setFollowUpBy(actorId);
        entity.setFollowUpAt(now);
        expenseMapper.updateById(entity);
        String reason = diff.compareTo(BigDecimal.ZERO) == 0
                ? "追加收付流水后已对平自动清除停止跟进"
                : "追加收付流水后仍有差额自动恢复跟进";
        logMapper.insert(factory.log(entity.getId(), BaseOperatingConstants.EXPENSE_ACTION_RESUME_FOLLOW,
                actorId, actorName, reason, null, null));
    }

    private static String formatPaymentLogReason(String serialNo, BigDecimal amount, String remark) {
        String base = "流水号 " + serialNo + " · 金额 " + OaMoneyUtils.moneyText(amount);
        return remark.isEmpty() ? base : base + " · " + remark;
    }
}
