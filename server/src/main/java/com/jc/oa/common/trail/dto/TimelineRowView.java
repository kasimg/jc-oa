package com.jc.oa.common.trail.dto;

import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.RowProjectIdsView;
import com.jc.oa.common.permission.RowSupView;

import java.util.List;

/**
 * 统一业务时间线行: 四类记录共用外层 (单据及版本/项目/供应商/业务发生日/操作时间/来源/动作/原因),
 * 类型化详情住 changes/status/sourceDoc/snapshot 分桶 (按 kind 填其一)。
 * 行实现项目范围并集与供应商 self 白名单接驳口, 由 ReadGate 统一收窄。
 */
public record TimelineRowView(String id, String kind, String kindText, String action, String actionText,
        String docType, String docTypeText, String docId, String docCode, Integer docVersion,
        String projectCode, String projectName, List<String> projectCodes,
        String supplierCode, String supplierName, String occurredOn, String operatedAt,
        String actorName, String source, String sourceText, String reason,
        List<FieldDiffView> changes, StatusView status, SourceView sourceDoc, SnapshotView snapshot)
        implements RowProjView, RowProjectIdsView, RowSupView {

    @Override
    public Object rowProj() {
        return projectCode;
    }

    @Override
    public List<String> rowProjectIds() {
        return projectCodes;
    }

    @Override
    public Object rowSup() {
        return supplierCode;
    }

    /** 字段变更前后值 (masked=true 时 before/after 已脱敏为 null 或占位, 原值不出网) */
    public record FieldDiffView(String field, String label, String sensitivity, Object before, Object after,
            boolean masked) {
    }

    /** 状态流转前后状态 */
    public record StatusView(String fromStatus, String toStatus) {
    }

    /** 原始凭证及识别结果: 附件 + OCR 原值 + 人工确认值 + 提交前差异 */
    public record SourceView(List<AttachmentView> attachments, Object ocrRaw, Object confirmed, Object diff) {
    }

    /** 原始凭证附件元数据 */
    public record AttachmentView(String id, String name, Long size, String type, String path) {
    }

    /** 对账确认快照: 单据及版本/关联/计算依据与规则版本/金额/差额/确认人/时间/结论 */
    public record SnapshotView(List<SnapshotDocView> documents, Object relations, Object basis,
            String ruleVersion, List<SnapshotAmountView> amounts, String diff, String conclusion,
            String confirmedBy, String confirmedAt) {
    }

    /** 快照内单据引用 */
    public record SnapshotDocView(String docType, String docTypeText, String docId, String docCode,
            Integer docVersion) {
    }

    /** 快照内金额项 */
    public record SnapshotAmountView(String label, String field, Object value, String sensitivity,
            boolean masked) {
    }
}
