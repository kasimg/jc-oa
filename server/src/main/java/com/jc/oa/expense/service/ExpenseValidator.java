package com.jc.oa.expense.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.expense.ExpenseErrorCode;
import com.jc.oa.expense.dto.ExpenseAttributeRequest;
import com.jc.oa.expense.dto.ExpenseCorrectRequest;
import com.jc.oa.expense.dto.ExpenseSaveRequest;
import com.jc.oa.expense.entity.ExpenseEntity;
import com.jc.oa.expense.mapper.ExpenseMapper;
import com.jc.oa.expense.mapper.ExpenseRefMapper;
import com.jc.oa.expense.mapping.ExpenseMapping;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 费用域规则闸 (ticket 05): 入参归一、项目存在性、金额与月份格式、退款上限与原因必填。
 * 全部校验外置于本组件, 写服务只做编排与留痕。
 */
@Component
@RequiredArgsConstructor
public class ExpenseValidator {

    private final ExpenseMapper expenseMapper;
    private final ExpenseRefMapper refMapper;

    /** 登记归一结果 */
    public record SaveInput(String kind, Long projectId, String projectCode, String projectName,
            String attributionMonth, LocalDate occurredOn, BigDecimal amount, String category,
            String payee, String remark, LocalDate paidOn, BigDecimal paidAmount, String reim) {
    }

    /** 归属调整归一结果 */
    public record AttributeInput(String kind, Long projectId, String projectCode, String projectName,
            String attributionMonth) {
    }

    /** 更正归一结果 */
    public record CorrectInput(BigDecimal amount, LocalDate occurredOn, String category,
            String payee, String remark) {
    }

    /** 按费用单号取记录 (缺 → EXP-0001) */
    public ExpenseEntity requireByCode(String id) {
        String code = OaTexts.trim(id);
        ExpenseEntity row = OaTexts.hasText(code)
                ? expenseMapper.selectOne(Wrappers.<ExpenseEntity>lambdaQuery()
                        .eq(ExpenseEntity::getCode, code).last(OaConstants.SQL_LIMIT_ONE))
                : null;
        return ExpenseErrorCode.NOT_FOUND.require(row);
    }

    /** 登记校验与归一 */
    public SaveInput validateSave(ExpenseSaveRequest req) {
        if (req == null) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        String kind = resolveKind(req.kind(), req.project());
        ExpenseRefMapper.ProjectRef project = ExpenseConstants.KIND_PROJECT.equals(kind)
                ? requireProject(req.project()) : null;
        LocalDate occurredOn = optionalDate(req.occurredOn());
        String month = resolveMonth(req.attributionMonth(), occurredOn, null);
        BigDecimal amount = requirePositive(req.amount());
        LocalDate paidOn = optionalDate(req.paidOn());
        BigDecimal paidAmount = resolvePaid(amount, paidOn, req.paidAmount());
        return new SaveInput(kind, project == null ? null : project.pid(),
                project == null ? "" : project.code(), project == null ? "" : project.name(),
                month, occurredOn, amount, OaTexts.trim(req.category()), OaTexts.trim(req.payee()),
                OaTexts.trim(req.remark()), paidOn, paidAmount, OaTexts.trim(req.reim()));
    }

    /** 归属调整/待归属转项目校验与归一 */
    public AttributeInput validateAttribute(ExpenseEntity row, ExpenseAttributeRequest req) {
        if (req == null) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        String kind = ExpenseMapping.kindCode(req.kind());
        if (!OaTexts.hasText(kind)) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        ExpenseRefMapper.ProjectRef project = ExpenseConstants.KIND_PROJECT.equals(kind)
                ? requireProject(req.project()) : null;
        LocalDate occurredOn = row.getOccurredOn();
        String month = resolveMonth(req.attributionMonth(), occurredOn, row.getAttributionMonth());
        return new AttributeInput(kind, project == null ? null : project.pid(),
                project == null ? "" : project.code(), project == null ? "" : project.name(), month);
    }

    /** 金额/要素更正校验 (更正原因必填) */
    public CorrectInput validateCorrect(ExpenseEntity row, ExpenseCorrectRequest req) {
        if (req == null) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        requireReason(req.reason());
        BigDecimal amount = OaTexts.hasText(req.amount())
                ? requirePositive(req.amount()) : row.getAmount();
        LocalDate occurredOn = req.occurredOn() == null ? row.getOccurredOn()
                : optionalDate(req.occurredOn());
        String category = req.category() == null ? OaTexts.text(row.getCategory())
                : OaTexts.trim(req.category());
        String payee = req.payee() == null ? OaTexts.text(row.getPayee()) : OaTexts.trim(req.payee());
        String remark = req.remark() == null ? OaTexts.text(row.getRemark()) : OaTexts.trim(req.remark());
        return new CorrectInput(amount, occurredOn, category, payee, remark);
    }

    /** 退款金额校验 (>0 且不超过当前有效金额) */
    public BigDecimal requireRefund(ExpenseEntity row, String raw) {
        BigDecimal amount = requirePositive(raw);
        if (amount.compareTo(OaTexts.nvl(row.getAmount())) > 0) {
            throw ExpenseErrorCode.REFUND_INVALID.of();
        }
        return amount;
    }

    /** 退款日期 (可选, 非法 → EXP-0002) */
    public LocalDate optionalRefundDate(String raw) {
        return optionalDate(raw);
    }

    /** 更正/退款/归属调整原因必填 */
    public String requireReason(String raw) {
        String reason = OaTexts.trim(raw);
        if (!OaTexts.hasText(reason)) {
            throw ExpenseErrorCode.REASON_REQUIRED.of();
        }
        return reason;
    }

    /** 实际收付日期 (必填, yyyy-MM-dd) */
    public LocalDate requirePaidOn(String raw) {
        String value = OaTexts.trim(raw);
        if (!OaTexts.hasText(value)) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        return optionalDate(value);
    }

    /** 实际收付金额 (空 → 当前有效金额, 非空须 >= 0) */
    public BigDecimal resolvePayAmount(ExpenseEntity row, String raw) {
        return OaTexts.hasText(raw) ? optionalAmount(raw) : OaTexts.nvl(row.getAmount());
    }

    private String resolveKind(String raw, String project) {
        String code = ExpenseMapping.kindCode(raw);
        if (!OaTexts.hasText(code)) {
            if (OaTexts.hasText(raw)) {
                throw ExpenseErrorCode.FORM_INVALID.of();
            }
            code = OaTexts.hasText(project) ? ExpenseConstants.KIND_PROJECT : ExpenseConstants.KIND_PENDING;
        }
        return code;
    }

    private ExpenseRefMapper.ProjectRef requireProject(String raw) {
        String code = OaTexts.trim(raw);
        if (!OaTexts.hasText(code)) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        ExpenseRefMapper.ProjectRef project = refMapper.projectByCode(code);
        if (project == null || project.pid() == null) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        return project;
    }

    private String resolveMonth(String raw, LocalDate occurredOn, String current) {
        String month = OaTexts.trim(raw);
        if (!OaTexts.hasText(month)) {
            month = OaTexts.hasText(current) ? current
                    : ExpenseMapping.monthOf(occurredOn != null ? occurredOn : OaTime.today());
        }
        if (!ExpenseMapping.validMonth(month)) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        return month;
    }

    private LocalDate optionalDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDate value = OaTime.parseDate(OaTexts.trim(raw));
        if (value == null) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    private BigDecimal requirePositive(String raw) {
        BigDecimal value = optionalAmount(raw);
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    private BigDecimal optionalAmount(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        BigDecimal value;
        try {
            value = OaTexts.num(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw ExpenseErrorCode.FORM_INVALID.of();
        }
        return OaMoneyUtils.cents(value);
    }

    private BigDecimal resolvePaid(BigDecimal amount, LocalDate paidOn, String raw) {
        if (paidOn == null) {
            if (OaTexts.hasText(raw)) {
                throw ExpenseErrorCode.FORM_INVALID.of();
            }
            return null;
        }
        return OaTexts.hasText(raw) ? optionalAmount(raw) : amount;
    }
}
