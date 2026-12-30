package com.jc.oa.common.trail;

/**
 * 统一业务留痕共享常量 (ticket 02): 读键、payload 键与默认动作码单源。
 * 四类记录 payload 形状在这里收口, 下游业务域只经 BizTrailWriteService 写, 不手拼 JSONB 键。
 */
public final class TrailConstants {

    /** 留痕读键 (BootstrapKeys.BIZ_TIMELINE 同值; policy 生成器与 ReadGate 共用) */
    public static final String KEY_TIMELINE = "bizTimeline";

    /** 默认动作码 (调用方未传 action 时按记录类型兜底) */
    public static final String ACTION_SOURCE = "SOURCE_UPLOAD";
    public static final String ACTION_UPDATE = "UPDATE";
    public static final String ACTION_STATUS = "STATUS";
    public static final String ACTION_CONFIRM = "CONFIRM";

    /** 结算申请草稿留痕词 (与 settle 域 SettleConstants.STATE_DRAFT 同源, 双源测试校验) */
    public static final String ACTION_SETTLE_CREATE = "CREATE";
    public static final String ACTION_SETTLE_WITHDRAW = "WITHDRAW";
    public static final String STATUS_SETTLE_DRAFT = "草稿";

    /** 系统来源默认显示名 (与 OaConstants.SYSTEM_NAME 同词面, 留痕列直接落库) */
    public static final String SYSTEM_ACTOR = "系统";

    /** payload 键 (字段变更) */
    public static final String KEY_CHANGES = "changes";
    public static final String KEY_FIELD = "field";
    public static final String KEY_LABEL = "label";
    public static final String KEY_BEFORE = "before";
    public static final String KEY_AFTER = "after";
    public static final String KEY_SENSITIVITY = "sensitivity";
    public static final String KEY_MASKED = "masked";

    /** payload 键 (状态流转) */
    public static final String KEY_FROM_STATUS = "fromStatus";
    public static final String KEY_TO_STATUS = "toStatus";

    /** payload 键 (原始凭证及识别结果) */
    public static final String KEY_ATTACHMENTS = "attachments";
    public static final String KEY_OCR_RAW = "ocrRaw";
    public static final String KEY_CONFIRMED = "confirmed";
    public static final String KEY_DIFF = "diff";
    public static final String KEY_ID = "id";
    public static final String KEY_NAME = "name";
    public static final String KEY_SIZE = "size";
    public static final String KEY_TYPE = "type";
    public static final String KEY_PATH = "path";

    /** payload 键 (对账确认快照) */
    public static final String KEY_SNAPSHOT = "snapshot";
    public static final String KEY_DOCUMENTS = "documents";
    public static final String KEY_RELATIONS = "relations";
    public static final String KEY_BASIS = "basis";
    public static final String KEY_RULE_VERSION = "ruleVersion";
    public static final String KEY_AMOUNTS = "amounts";
    public static final String KEY_CONCLUSION = "conclusion";
    public static final String KEY_CONFIRMED_BY = "confirmedBy";
    public static final String KEY_CONFIRMED_AT = "confirmedAt";
    public static final String KEY_DOC_TYPE = "docType";
    public static final String KEY_DOC_ID = "docId";
    public static final String KEY_DOC_CODE = "docCode";
    public static final String KEY_DOC_VERSION = "docVersion";
    public static final String KEY_VALUE = "value";

    /** 字段变更/查询共用键 (字段与文档类型语义在 TrailFieldRules / 枚举中查) */
    public static final String FIELD_AMOUNT = "amount";
    public static final String FIELD_REMARK = "remark";

    /** 快照字段缺失时兜底显示 */
    public static final String NO_REASON = "";

    /** 掩码占位 (MASK 态动态值降级) */
    public static final String MASK_MARKER = "***";

    private TrailConstants() {
    }
}
