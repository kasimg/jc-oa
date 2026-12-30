package com.jc.oa.settle.dto;

/** 结算申请审批步骤条目出参 (node/ok/who/acct/role/at/note, 与老 loadSteps 逐键一致)。 */
public record SettleStepView(String node, boolean ok, String who, String acct, String role,
        String at, String note) {
}
