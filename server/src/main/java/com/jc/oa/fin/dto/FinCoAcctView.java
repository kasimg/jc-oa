package com.jc.oa.fin.dto;

import java.util.List;

/** coAccounts 行出参 (id 给 CA+主键 形态, kind 值域中文, logs 组内新在前)。 */
public record FinCoAcctView(String id, String payer, String bank, String acctNo, String kind,
        List<FinCoAcctLogView> logs) {
}
