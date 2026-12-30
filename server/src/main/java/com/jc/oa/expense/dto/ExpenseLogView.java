package com.jc.oa.expense.dto;

import java.util.Map;

/** 费用流转/更正/退款/归属/收付/凭证关联留痕行 (前后快照保留受影响项目与月份) */
public record ExpenseLogView(Long id, String at, String action, String actionText, String reason,
        Map<String, Object> before, Map<String, Object> after, String operator) {
}
