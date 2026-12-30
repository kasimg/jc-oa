package com.jc.oa.reim.dto;

/** 批量打款出参 ({updated: 本次置态笔数}; 无单行语义, D-settle 接线时按各自响应重注)。 */
public record ReimPaidView(int updated) {
}
