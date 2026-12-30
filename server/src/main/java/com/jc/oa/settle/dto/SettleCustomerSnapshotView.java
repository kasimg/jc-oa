package com.jc.oa.settle.dto;

import java.util.List;

/** 客户结算期业务发生时的归属快照 (主档或负责人调整不回写历史) */
public record SettleCustomerSnapshotView(String customerId, String customerName, String customerShort,
        String projectCode, String projectName, String industry, List<String> tags, String owner,
        List<String> owners, String pm, String snapshotAt) {
}
