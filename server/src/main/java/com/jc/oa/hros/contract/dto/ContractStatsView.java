package com.jc.oa.hros.contract.dto;

/**
 * 合同概况五计数 (原站 general_stat 口径):
 * expireCount 30 天内到期 / unsignCount 在职无有效合同 / unrenewCount 已过结束日未处理 /
 * abnormalCount 在职但合同已解除或终止 / signCount 本自然月新签。
 */
public record ContractStatsView(
        long expireCount,
        long unsignCount,
        long unrenewCount,
        long abnormalCount,
        long signCount) {
}
