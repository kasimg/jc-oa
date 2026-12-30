package com.jc.oa.settle.dto;

import java.util.List;

/** 商务退回批量执行回执: 总结果态 + 汇总计数 + 逐批/逐项成功或跳过明细。 */
public record SettleBizReturnBatchView(String result, int totalApplies, int successCount,
        int skippedCount, String successAmount, List<Unit> units) {

    /** 一个执行单元的独立成败 (BT 整批原子) */
    public record Unit(String batchKey, String batchCode, boolean expanded, Integer status,
            String statusText, boolean success, String blockCode, String blockMessage,
            Integer newVersion, List<Item> items) {
    }

    /** 逐项执行结果 (成功含退回后新版本号, 跳过含明确错误码与原因) */
    public record Item(String code, String supplierCode, String supplierName, String amount,
            boolean expanded, boolean success, Integer newVersion, String blockCode,
            String blockMessage) {
    }
}
