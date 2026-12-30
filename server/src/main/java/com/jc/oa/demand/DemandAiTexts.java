package com.jc.oa.demand;

/**
 * 需求 AI 预检/提交面向外部 Agent 的问题字段码与中文文案单点。
 */
public final class DemandAiTexts {

    public static final String FIELD_TITLE = "title";
    public static final String FIELD_DESCRIPTION = "description";
    public static final String FIELD_CATEGORY = "category";
    public static final String FIELD_PRIORITY = "priority";
    public static final String FIELD_DUE_DATE = "dueDate";
    public static final String FIELD_ATTACHMENTS = "attachments";
    public static final String FIELD_HANDLER = "handlerId";

    public static final String CODE_TITLE_REQUIRED = "TITLE_REQUIRED";
    public static final String MSG_TITLE_REQUIRED = "标题为必填";
    public static final String CODE_TITLE_TOO_LONG = "TITLE_TOO_LONG";
    public static final String FMT_TITLE_TOO_LONG = "标题不能超过 %d 字";
    public static final String CODE_DESCRIPTION_REQUIRED = "DESCRIPTION_REQUIRED";
    public static final String MSG_DESCRIPTION_REQUIRED = "描述为必填";
    public static final String CODE_DESCRIPTION_TOO_LONG = "DESCRIPTION_TOO_LONG";
    public static final String FMT_DESCRIPTION_TOO_LONG = "描述不能超过 %d 字";
    public static final String CODE_CATEGORY_BAD = "CATEGORY_BAD";
    public static final String MSG_CATEGORY_BAD = "需求分类不存在或已停用";
    public static final String CODE_INVALID_INPUT = "INVALID_INPUT";
    public static final String MSG_PRIORITY_BAD = "优先级只能是 1（高）、2（中）或 3（低）";
    public static final String MSG_DUE_DATE_BAD = "期望完成日期格式应为 yyyy-MM-dd";
    public static final String MSG_ATTACH_MAX = "附件最多 5 个";
    public static final String MSG_ATTACH_PATH_REQUIRED = "附件缺少文件路径";
    public static final String CODE_HANDLER_REQUIRED = "HANDLER_REQUIRED";
    public static final String MSG_HANDLER_REQUIRED =
            "请指定受理人，或先在系统设置中配置一名启用的管理员作为默认受理人";
    public static final String CODE_HANDLER_BAD = "HANDLER_BAD";
    public static final String MSG_HANDLER_BAD = "受理人不存在或已停用";
    public static final String MSG_DEFAULT_HANDLER_BAD =
            "系统配置的默认受理人不存在或已停用，请指定其他受理人或联系管理员更新系统设置";

    private DemandAiTexts() {
    }
}
