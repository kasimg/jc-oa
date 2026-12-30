package com.jc.oa.reconcile.dto;

/** 差异处理历史行 (创建/重核/补充说明/财务确认; 历史说明与确认记录保留)。 */
public record ReconDiffEventView(String id, String eventType, String eventText, String fromCheckStatus,
        String toCheckStatus, String fromProgressStatus, String toProgressStatus, Integer basisVersion,
        String note, String actorName, String at) {
}
