package com.jc.oa.common.trail.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 对账确认快照留痕入参: 确认时单据及版本、关联关系、计算依据与规则版本、金额、差额、确认人、时间、原因与结论。
 */
public record TrailSnapshotInput(TrailDocumentInput doc, LocalDate occurredOn, String action,
        TrailActorInput actor, String reason, Snapshot snapshot) {

    /** 快照本体 (不可覆盖的确认依据) */
    public record Snapshot(List<DocRef> documents, Object relations, Object basis,
            String ruleVersion, List<Amount> amounts, String diff, String conclusion,
            String confirmedBy, String confirmedAt) {

        /** 确认人/时间缺省由写入方按当前会话与操作时间补全 */
        public Snapshot(List<DocRef> documents, Object relations, Object basis, String ruleVersion,
                List<Amount> amounts, String diff, String conclusion) {
            this(documents, relations, basis, ruleVersion, amounts, diff, conclusion, "", "");
        }
    }

    /** 快照内单据引用 (单据及版本) */
    public record DocRef(String docType, Long docId, String docCode, Integer docVersion) {
    }

    /** 快照内金额项 (label 展示, field 判敏感/脱敏, value 值) */
    public record Amount(String label, String field, Object value) {
    }
}
