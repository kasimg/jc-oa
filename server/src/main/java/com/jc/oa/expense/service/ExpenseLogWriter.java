package com.jc.oa.expense.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.expense.entity.ExpenseLogEntity;
import com.jc.oa.expense.mapper.ExpenseLogMapper;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 费用留痕统一出口 (fin_expense_log, append-only): 前后快照 + 原因 + 会话操作人 */
@Component
@Transactional
@RequiredArgsConstructor
public class ExpenseLogWriter {

    private final ExpenseLogMapper logMapper;

    /** 追加一条费用留痕 (同事务) */
    public void record(long expenseId, String action, String reason, Map<String, Object> before,
            Map<String, Object> after) {
        ExpenseLogEntity row = new ExpenseLogEntity();
        row.setExpenseId(expenseId);
        row.setAction(action);
        row.setReason(OaTexts.trim(reason));
        row.setBeforeJson(OaJsonb.write(before == null ? Map.of() : before));
        row.setAfterJson(OaJsonb.write(after == null ? Map.of() : after));
        row.setOperatorName(ActorUtils.nicknameOrSystem());
        logMapper.insert(row);
    }
}
