package com.jc.oa.expense.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.service.ProjectCrossWriteService;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.expense.dto.ExpenseAttributeRequest;
import com.jc.oa.expense.dto.ExpenseCorrectRequest;
import com.jc.oa.expense.dto.ExpenseLinkRequest;
import com.jc.oa.expense.dto.ExpensePayRequest;
import com.jc.oa.expense.dto.ExpenseRefundRequest;
import com.jc.oa.expense.dto.ExpenseRowView;
import com.jc.oa.expense.dto.ExpenseSaveRequest;
import com.jc.oa.expense.entity.ExpenseEntity;
import com.jc.oa.expense.entity.ExpenseVoucherEntity;
import com.jc.oa.expense.factory.ExpenseFactory;
import com.jc.oa.expense.mapper.ExpenseMapper;
import com.jc.oa.expense.mapper.ExpenseRefMapper;
import com.jc.oa.expense.mapper.ExpenseVoucherMapper;
import com.jc.oa.expense.mapping.ExpenseMapping;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 费用写服务 (ticket 05): 财务直接登记项目专项/待归属/公共费用、归属调整 (待归属转项目/公共)、
 * 金额/要素更正、退款、实际收付登记、凭证关联; 每次变更递增有效版本并追加前后快照留痕。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class ExpenseWriteService {

    private final ExpenseMapper expenseMapper;
    private final ExpenseFactory factory;
    private final ExpenseValidator validator;
    private final ExpenseLinkValidator linkValidator;
    private final ExpenseLogWriter logWriter;
    private final ExpenseVoucherMapper voucherMapper;
    private final ExpenseQueryService query;
    private final ExpenseRefMapper refMapper;
    private final ProjectAccountingWriteService accounting;
    private final ProjectCrossWriteService projectWindow;

    /** 财务直接登记费用 (项目专项/待归属/公共); 可同时关联项目报销单 */
    public ExpenseRowView save(ExpenseSaveRequest req) {
        ExpenseValidator.SaveInput in = validator.validateSave(req);
        recordProjectExpenseFact(in.kind(), in.projectId(), "expense_save");
        ExpenseEntity row = factory.newExpense(in);
        expenseMapper.insert(row);
        logWriter.record(row.getId(), ExpenseConstants.ACTION_CREATE, "", Map.of(),
                ExpenseMapping.snapshot(row));
        if (OaTexts.hasText(in.reim())) {
            linkRow(row, new ExpenseLinkRequest(row.getCode(), ExpenseConstants.VOUCHER_REIM,
                    in.reim(), null, ""));
        }
        recomputeAffected(row.getProjectId(), in.reim(), ProjectAccountingConstants.TRIGGER_EXPENSE_SAVE);
        return query.view(row);
    }

    /** 待归属费用确认承担方 / 归属更正 (项目或公司公共; 旧月与新月随快照可追溯) */
    public ExpenseRowView attribute(ExpenseAttributeRequest req) {
        ExpenseEntity row = validator.requireByCode(req.id());
        ExpenseValidator.AttributeInput in = validator.validateAttribute(row, req);
        Long oldProjectId = row.getProjectId();
        Stream.of(oldProjectId, in.projectId()).filter(Objects::nonNull).distinct().sorted()
                .forEach(id -> projectWindow.recordFinanceFact(id,
                        ProjectCustomerLockTypeEnum.PROJECT_EXPENSE, "expense_attribute"));
        Map<String, Object> before = ExpenseMapping.snapshot(row);
        row.setKind(in.kind());
        row.setProjectId(in.projectId());
        row.setProjectCode(in.projectCode());
        row.setProjectName(in.projectName());
        row.setAttributionMonth(in.attributionMonth());
        ExpenseRowView view = finish(row, ExpenseConstants.ACTION_ATTRIBUTE,
                OaTexts.trim(req.reason()), before, null);
        recomputeAffected(oldProjectId, null, ProjectAccountingConstants.TRIGGER_EXPENSE_ATTRIBUTE);
        recomputeAffected(row.getProjectId(), null, ProjectAccountingConstants.TRIGGER_EXPENSE_ATTRIBUTE);
        return view;
    }

    /** 金额/要素更正 (关联原费用记录, 原因必填) */
    public ExpenseRowView correct(ExpenseCorrectRequest req) {
        ExpenseEntity row = validator.requireByCode(req.id());
        ExpenseValidator.CorrectInput in = validator.validateCorrect(row, req);
        Map<String, Object> before = ExpenseMapping.snapshot(row);
        row.setAmount(in.amount());
        row.setOccurredOn(in.occurredOn());
        row.setCategory(in.category());
        row.setPayee(in.payee());
        row.setRemark(in.remark());
        ExpenseRowView view = finish(row, ExpenseConstants.ACTION_CORRECT,
                OaTexts.trim(req.reason()), before, null);
        recomputeAffected(row.getProjectId(), null, ProjectAccountingConstants.TRIGGER_EXPENSE_CORRECT);
        return view;
    }

    /** 费用退款 (关联原费用, 原因必填; 有效金额 = 原金额 − 退款金额) */
    // shortcut: 退款只调减有效费用金额/其他应付并留痕, 不生成负数现金回流行; 需现金流反映退款时补记负向实付
    public ExpenseRowView refund(ExpenseRefundRequest req) {
        ExpenseEntity row = validator.requireByCode(req.id());
        BigDecimal refund = validator.requireRefund(row, req.amount());
        String reason = validator.requireReason(req.reason());
        var refundDate = validator.optionalRefundDate(req.refundDate());
        Map<String, Object> before = ExpenseMapping.snapshot(row);
        row.setAmount(OaMoneyUtils.cents(OaTexts.nvl(row.getAmount()).subtract(refund)));
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put(ExpenseConstants.SNAP_REFUND_AMOUNT, ExpenseMapping.money(refund));
        extra.put(ExpenseConstants.SNAP_REFUND_DATE, ExpenseMapping.date(refundDate));
        ExpenseRowView view = finish(row, ExpenseConstants.ACTION_REFUND, reason, before, extra);
        recomputeAffected(row.getProjectId(), null, ProjectAccountingConstants.TRIGGER_EXPENSE_REFUND);
        return view;
    }

    /** 实际收付登记 (现金流按真实收付日期) */
    public ExpenseRowView pay(ExpensePayRequest req) {
        ExpenseEntity row = validator.requireByCode(req.id());
        var paidOn = validator.requirePaidOn(req.paidOn());
        BigDecimal paidAmount = validator.resolvePayAmount(row, req.paidAmount());
        Map<String, Object> before = ExpenseMapping.snapshot(row);
        row.setPaidOn(paidOn);
        row.setPaidAmount(paidAmount);
        return finish(row, ExpenseConstants.ACTION_PAY, OaTexts.trim(req.reason()), before, null);
    }

    /** 关联发票/项目报销单/其他补充凭证 (同一笔费用只计一次成本) */
    public ExpenseRowView link(ExpenseLinkRequest req) {
        ExpenseEntity row = validator.requireByCode(req.id());
        linkRow(row, req);
        recomputeAffected(row.getProjectId(), req == null ? null : req.voucherRef(),
                ProjectAccountingConstants.TRIGGER_EXPENSE_LINK);
        return query.view(row);
    }

    private void linkRow(ExpenseEntity row, ExpenseLinkRequest req) {
        ExpenseLinkValidator.LinkInput in = linkValidator.validate(row, req);
        Map<String, Object> before = ExpenseMapping.snapshot(row);
        ExpenseVoucherEntity voucher = factory.voucher(row.getId(), in);
        voucherMapper.insert(voucher);
        bumpVersion(row);
        expenseMapper.updateById(row);
        Map<String, Object> after = ExpenseMapping.snapshot(row);
        Map<String, Object> v = new LinkedHashMap<>();
        v.put(ExpenseConstants.SNAP_VOUCHER_TYPE, in.type());
        v.put(ExpenseConstants.SNAP_VOUCHER_REF, in.ref());
        v.put("voucherAmount", ExpenseMapping.money(in.amount()));
        v.put("note", in.note());
        v.put("voucherId", voucher.getId());
        after.put("voucher", v);
        logWriter.record(row.getId(), ExpenseConstants.ACTION_LINK, "", before, after);
    }

    /** 项目专项费用事实 (仅 kind=project 且带项目时锁项目行并幂等记永久锁定) */
    private void recordProjectExpenseFact(String kind, Long projectId, String source) {
        if (projectId != null && ExpenseConstants.KIND_PROJECT.equals(kind)) {
            projectWindow.recordFinanceFact(projectId,
                    ProjectCustomerLockTypeEnum.PROJECT_EXPENSE, source);
        }
    }

    /** 有效记录更新: 有变化才递增版本、落库并留痕; 无变化原样回读不落痕 */
    private ExpenseRowView finish(ExpenseEntity row, String action, String reason,
            Map<String, Object> before, Map<String, Object> extra) {
        Map<String, Object> after = ExpenseMapping.snapshot(row);
        if (before.equals(after)) {
            return query.view(row);
        }
        bumpVersion(row);
        after.put("version", row.getVersion());
        if (extra != null) {
            after.putAll(extra);
        }
        expenseMapper.updateById(row);
        logWriter.record(row.getId(), action, reason, before, after);
        return query.view(row);
    }

    /** 受影响项目重算: 费用归属项目 + 关联报销单所属项目 (跨项目关联时两边都重算) */
    private void recomputeAffected(Long projectId, String reimCode, String trigger) {
        if (projectId != null) {
            accounting.recompute(projectId, trigger);
        }
        if (!OaTexts.hasText(reimCode)) {
            return;
        }
        ExpenseRefMapper.ReimRef reim = refMapper.reimByCode(OaTexts.trim(reimCode));
        if (reim != null && reim.projectId() != null && !reim.projectId().equals(projectId)) {
            accounting.recompute(reim.projectId(), trigger);
        }
    }

    private void bumpVersion(ExpenseEntity row) {
        row.setVersion((row.getVersion() == null ? 1 : row.getVersion()) + 1);
        row.setUpdatedAt(OaTime.now());
    }
}
