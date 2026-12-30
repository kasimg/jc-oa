package com.jc.oa.reconcile.dto;

import com.jc.oa.common.trail.dto.TimelineRowView;
import java.util.List;

/**
 * 对账确认快照视图 (来自 biz_trail_record CONFIRM_SNAPSHOT, 不可篡改):
 * 单据及版本、关联关系、计算依据与规则版本、金额、差额、确认人、时间、原因和结论。
 */
public record ReconSnapshotView(String trailId, String occurredOn, String operatedAt, String confirmedBy,
        String confirmedAt, String reason, String conclusion, String diff, String ruleVersion,
        List<TimelineRowView.SnapshotDocView> documents, Object relations, Object basis,
        List<TimelineRowView.SnapshotAmountView> amounts) {
}
