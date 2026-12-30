package com.jc.oa.msg;

/**
 * 消息域共享常量 (权限点 / sys_msg_template 模板 key), 收编自散落字面量。
 */
public final class MsgConstants {

    /** 权限点: 公告维护 */
    public static final String NOTICE_POINT = "notice";

    /** 权限点: 消息模板列表/编辑 (V6 菜单 170/171 同键) */
    public static final String TPL_LIST_POINT = "system:msgtemplate:list";
    public static final String TPL_UPDATE_POINT = "system:msgtemplate:update";

    /** 相对时间文案 (MsgQueryService agoOf; %d 走 String.format) */
    public static final String TIME_JUST_NOW = "刚刚";
    public static final String FMT_MIN_AGO = "%d 分钟前";
    public static final String FMT_HOUR_AGO = "%d 小时前";
    public static final String FMT_DAY_AGO = "%d 天前";

    /** msg 域域名标识 (历史聚合 contributor 期登记, 仅排障语义) */
    public static final String DOMAIN = "msg";

    /** 公告广播模板 key */
    public static final String NOTICE_BROADCAST_TYPE = "notice_broadcast";

    /** 留痕操作人悬空时的兜底文案 */
    public static final String ACTOR_SYSTEM = "系统";

    /** 实时消息推送回看窗口 (实时事件刀 2026-11-15): 每轮重读最近该行数, 防 PK 先分配后提交的乱序漏推 */
    public static final int REALTIME_LOOKBACK = 64;
    /** wrapper 尾 SQL 模板 (行数取 {@link #REALTIME_LOOKBACK}, 单源不写死数字) */
    public static final String FMT_SQL_LIMIT = "limit %d";

    /** Mapper @Param 名 (注解值须编译期常量, 统一收口免门禁逐处豁免) */
    public static final String PARAM_TID = "tid";
    public static final String PARAM_ACTION = "action";
    public static final String PARAM_NAME = "name";
    public static final String PARAM_MESSAGE_ID = "messageId";
    public static final String PARAM_USER_ID = "userId";
    public static final String PARAM_IDS = "ids";
    public static final String PARAM_READ_AT = "readAt";

    private MsgConstants() {
    }
}
