package com.jc.oa.fin.dto;

/** bankBatches 行出参 (id = 业务批次号 code, at = 导入日 YYYY-MM-DD, rows 载体数值)。 */
public record FinBatchRowView(String id, String account, String file, Object rows,
        String state, String at) {
}
