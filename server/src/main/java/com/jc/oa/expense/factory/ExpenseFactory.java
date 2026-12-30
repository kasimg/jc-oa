package com.jc.oa.expense.factory;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.expense.ExpenseErrorCode;
import com.jc.oa.expense.entity.ExpenseEntity;
import com.jc.oa.expense.entity.ExpenseVoucherEntity;
import com.jc.oa.expense.mapper.ExpenseMapper;
import com.jc.oa.expense.mapping.ExpenseMapping;
import com.jc.oa.expense.service.ExpenseLinkValidator;
import com.jc.oa.expense.service.ExpenseValidator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 费用域实体造行单点 (实体与凭证行; 单号查重重试) */
@Component
@RequiredArgsConstructor
public class ExpenseFactory {

    private static final int CODE_RETRY = 32;

    private final ExpenseMapper expenseMapper;

    /** 由登记校验结果造费用行 (version=1) */
    public ExpenseEntity newExpense(ExpenseValidator.SaveInput in) {
        ExpenseEntity row = new ExpenseEntity();
        row.setCode(nextCode());
        row.setKind(in.kind());
        row.setProjectId(in.projectId());
        row.setProjectCode(OaTexts.text(in.projectCode()));
        row.setProjectName(OaTexts.text(in.projectName()));
        row.setAttributionMonth(in.attributionMonth());
        row.setOccurredOn(in.occurredOn());
        row.setAmount(in.amount());
        row.setCategory(OaTexts.text(in.category()));
        row.setPayee(OaTexts.text(in.payee()));
        row.setRemark(OaTexts.text(in.remark()));
        row.setPaidOn(in.paidOn());
        row.setPaidAmount(in.paidAmount());
        row.setVersion(1);
        return row;
    }

    /** 造凭证关联行 */
    public ExpenseVoucherEntity voucher(long expenseId, ExpenseLinkValidator.LinkInput in) {
        ExpenseVoucherEntity row = new ExpenseVoucherEntity();
        row.setExpenseId(expenseId);
        row.setVoucherType(in.type());
        row.setVoucherRef(in.ref());
        row.setVoucherId(in.voucherId());
        row.setAmount(in.amount());
        row.setNote(OaTexts.text(in.note()));
        return row;
    }

    private String nextCode() {
        for (int i = 0; i < CODE_RETRY; i++) {
            String code = ExpenseMapping.genCode();
            if (expenseMapper.selectCount(Wrappers.<ExpenseEntity>lambdaQuery()
                    .eq(ExpenseEntity::getCode, code)) == 0) {
                return code;
            }
        }
        throw ExpenseErrorCode.FORM_INVALID.of();
    }
}
