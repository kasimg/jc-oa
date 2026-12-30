package com.jc.oa.settle.dto;

import java.util.List;

/** 商务退回预检回执 (零副作用): 汇总计数 + 逐批发起单元与逐项明细。 */
public record SettleBizReturnPreviewView(int totalApplies, int totalUnits, int reversibleCount,
        int needConfirmCount, int blockedCount, int supplierCount, String reversibleAmount,
        boolean hasBatchExpansion, List<Unit> units) {

    /** 一个执行单元 (BT 整批 或 单张) */
    public record Unit(String batchKey, String batchCode, boolean expanded, int status, String statusText,
            Integer version, String reason, boolean needCommunication, boolean communicated,
            boolean reversible, String blockCode, String blockMessage, List<Item> items) {
    }

    /** 逐项明细 (含连带展开项) */
    public record Item(String code, String batchCode, String projectCode, String projectName,
            String supplierCode, String supplierName, String period, String payMonth, String amount,
            int status, String statusText, Integer version, boolean expanded, String reason,
            boolean needCommunication, boolean reversible, boolean snapshotMatch,
            String blockCode, String blockMessage) {
    }
}
