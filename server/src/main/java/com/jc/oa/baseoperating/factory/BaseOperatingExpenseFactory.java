package com.jc.oa.baseoperating.factory;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import com.jc.oa.baseoperating.entity.BaseExpenseLogEntity;
import com.jc.oa.baseoperating.entity.BaseExpensePaymentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 单基地支出与分类字典实体工厂（红线 E20：new + set 住 factory/）。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingExpenseFactory {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] CODE_CHARS = BaseOperatingConstants.EXPENSE_CODE_CHARS.toCharArray();

    private final BaseOperatingExpenseMapper expenseMapper;

    public BaseExpenseCategoryEntity category(String name, int sortNum) {
        BaseExpenseCategoryEntity entity = new BaseExpenseCategoryEntity();
        entity.setName(name);
        entity.setSortNum(sortNum);
        entity.setEnabled(Boolean.TRUE);
        entity.setPreset(Boolean.FALSE);
        return entity;
    }

    public BaseOperatingExpenseEntity filingExpense(
            Long baseId,
            String baseName,
            Long categoryId,
            String categoryName,
            BigDecimal amount,
            LocalDate occurredOn,
            String attributionMonth,
            String reason,
            String attachmentsJson,
            Long operatorUserId,
            String operatorName,
            LocalDateTime now) {
        BaseOperatingExpenseEntity entity = new BaseOperatingExpenseEntity();
        entity.setCode(nextCode());
        entity.setBaseId(baseId);
        entity.setBaseName(OaTexts.text(baseName));
        entity.setCategoryId(categoryId);
        entity.setCategoryName(OaTexts.text(categoryName));
        entity.setNeedPayment(Boolean.FALSE);
        entity.setAmount(OaMoneyUtils.cents(amount));
        entity.setOccurredOn(occurredOn);
        entity.setAttributionMonth(attributionMonth);
        entity.setReason(OaTexts.text(reason));
        entity.setAttachments(attachmentsJson);
        entity.setPayerEntity(EMPTY);
        entity.setPayeeName(EMPTY);
        entity.setPayeeBank(EMPTY);
        entity.setPayeeAccount(EMPTY);
        entity.setApplicantName(EMPTY);
        entity.setOperatorUserId(operatorUserId);
        entity.setOperatorName(OaTexts.text(operatorName));
        entity.setRecordedAt(now);
        entity.setFollowUpStopped(Boolean.FALSE);
        entity.setFollowUpNote(EMPTY);
        entity.setVoided(Boolean.FALSE);
        entity.setVoidReason(EMPTY);
        entity.setVoidedByName(EMPTY);
        return entity;
    }

    public BaseOperatingExpenseEntity approvalExpense(
            Long approvalFormId,
            Long baseId,
            String baseName,
            Long categoryId,
            String categoryName,
            BigDecimal amount,
            LocalDate occurredOn,
            String attributionMonth,
            String reason,
            String attachmentsJson,
            String payerEntity,
            String payeeName,
            String payeeBank,
            String payeeAccount,
            LocalDate expectedPayDate,
            Long applicantUserId,
            String applicantName,
            LocalDateTime now) {
        BaseOperatingExpenseEntity entity = new BaseOperatingExpenseEntity();
        entity.setCreatedBy(applicantUserId);
        entity.setCreatedAt(now);
        entity.setUpdatedBy(applicantUserId);
        entity.setUpdatedAt(now);
        entity.setCode(nextCode());
        entity.setBaseId(baseId);
        entity.setBaseName(OaTexts.text(baseName));
        entity.setCategoryId(categoryId);
        entity.setCategoryName(OaTexts.text(categoryName));
        entity.setNeedPayment(Boolean.TRUE);
        entity.setAmount(OaMoneyUtils.cents(amount));
        entity.setOccurredOn(occurredOn);
        entity.setAttributionMonth(attributionMonth);
        entity.setReason(OaTexts.text(reason));
        entity.setAttachments(attachmentsJson);
        entity.setApprovalFormId(approvalFormId);
        entity.setPayerEntity(OaTexts.text(payerEntity));
        entity.setPayeeName(OaTexts.text(payeeName));
        entity.setPayeeBank(OaTexts.text(payeeBank));
        entity.setPayeeAccount(OaTexts.text(payeeAccount));
        entity.setExpectedPayDate(expectedPayDate);
        entity.setApplicantUserId(applicantUserId);
        entity.setApplicantName(OaTexts.text(applicantName));
        entity.setApprovedAt(now);
        entity.setOperatorName(EMPTY);
        entity.setFollowUpStopped(Boolean.FALSE);
        entity.setFollowUpNote(EMPTY);
        entity.setVoided(Boolean.FALSE);
        entity.setVoidReason(EMPTY);
        entity.setVoidedByName(EMPTY);
        return entity;
    }

    public BaseExpenseLogEntity log(
            Long expenseId,
            String action,
            Long operatorId,
            String operatorName,
            String reason,
            String beforeJson,
            String afterJson) {
        BaseExpenseLogEntity log = new BaseExpenseLogEntity();
        log.setExpenseId(expenseId);
        log.setAction(action);
        log.setOperatorId(operatorId);
        log.setOperatorName(OaTexts.text(operatorName));
        log.setReason(OaTexts.text(reason));
        log.setBeforeJson(beforeJson);
        log.setAfterJson(afterJson);
        log.stamp(OaTime.now());
        return log;
    }

    public BaseExpensePaymentEntity payment(
            Long expenseId,
            Long baseId,
            LocalDate paidOn,
            BigDecimal amount,
            String payAccount,
            String attachmentsJson,
            String remark,
            String serialNo,
            Long actorId,
            String actorName,
            LocalDateTime now) {
        BaseExpensePaymentEntity entity = new BaseExpensePaymentEntity();
        entity.setCreatedBy(actorId);
        entity.setExpenseId(expenseId);
        entity.setBaseId(baseId);
        entity.setPaidOn(paidOn);
        entity.setAmount(OaMoneyUtils.cents(amount));
        entity.setPayAccount(OaTexts.text(payAccount));
        entity.setAttachments(attachmentsJson);
        entity.setRemark(OaTexts.text(remark));
        entity.setSerialNo(OaTexts.trim(serialNo));
        entity.setCreatedByName(OaTexts.text(actorName));
        entity.stamp(now);
        return entity;
    }

    private String nextCode() {
        for (int i = 0; i < 32; i++) {
            StringBuilder sb = new StringBuilder(BaseOperatingConstants.EXPENSE_CODE_PREFIX.length() + 8);
            sb.append(BaseOperatingConstants.EXPENSE_CODE_PREFIX);
            for (int j = 0; j < 8; j++) {
                sb.append(CODE_CHARS[RANDOM.nextInt(CODE_CHARS.length)]);
            }
            String candidate = sb.toString();
            if (expenseMapper.selectCount(Wrappers.<BaseOperatingExpenseEntity>lambdaQuery()
                    .eq(BaseOperatingExpenseEntity::getCode, candidate)) == 0) {
                return candidate;
            }
        }
        throw BaseOperatingErrorCode.EXPENSE_NOT_FOUND.of();
    }
}
