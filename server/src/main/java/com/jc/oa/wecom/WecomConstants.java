package com.jc.oa.wecom;

/**
 * 企微客户群群发域常量: 上游 URL 模板 / 报文键 / 服务端固定值 / 入参上限 / token 刷新窗口 / 日志文案 / 权限点。
 *
 * <p>能力边界 (不可省): 本域只建群发任务, 消息真进群须群主在企微客户端手动点「发送」——
 * 拿到 msgid ≠ 已进群; 回查 status=1 才是群主已发。</p>
 */
public final class WecomConstants {

    /** 权限点: 建群发任务与回查执行结果同点管 (sys_menu 树点原样词形, V296 + seed auth.sql 双写) */
    public static final String BROADCAST_POINT = "act:wecom.broadcast";

    // ---- 上游 URL 模板 (String.format 填充; 企微 gettoken 是 GET, 两业务接口均 POST) ----
    public static final String URL_GET_TOKEN =
            "https://qyapi.weixin.qq.com/cgi-bin/gettoken?corpid=%s&corpsecret=%s";
    public static final String URL_ADD_MSG_TEMPLATE =
            "https://qyapi.weixin.qq.com/cgi-bin/externalcontact/add_msg_template?access_token=%s";
    public static final String URL_GET_GROUP_MSG_RESULT =
            "https://qyapi.weixin.qq.com/cgi-bin/externalcontact/get_group_msg_result?access_token=%s";
    public static final String URL_GROUP_CHAT_LIST =
            "https://qyapi.weixin.qq.com/cgi-bin/externalcontact/groupchat/list?access_token=%s";
    public static final String URL_GROUP_CHAT_GET =
            "https://qyapi.weixin.qq.com/cgi-bin/externalcontact/groupchat/get?access_token=%s";

    // ---- add_msg_template 报文键 (chat_type / allow_select 服务端固定, 不暴露给调用方) ----
    public static final String KEY_CHAT_TYPE = "chat_type";
    public static final String CHAT_TYPE_GROUP = "group";
    public static final String KEY_CHAT_ID_LIST = "chat_id_list";
    public static final String KEY_SENDER = "sender";
    public static final String KEY_ALLOW_SELECT = "allow_select";
    /** 固定 false: 不给群主在企微侧改选发送范围 (范围由调用方 chatIdList 钉死) */
    public static final boolean ALLOW_SELECT = false;
    public static final String KEY_TEXT = "text";
    public static final String KEY_CONTENT = "content";

    // ---- 回包键 (透传守恒: 语义不改名不裁剪, 只包 ApiResult 壳) ----
    public static final String KEY_ERRCODE = "errcode";
    public static final String KEY_ERRMSG = "errmsg";
    public static final String KEY_ACCESS_TOKEN = "access_token";
    public static final String KEY_EXPIRES_IN = "expires_in";
    public static final String KEY_MSGID = "msgid";
    public static final String KEY_FAIL_LIST = "fail_list";
    public static final String KEY_DETAIL_LIST = "detail_list";
    public static final String KEY_USERID = "userid";
    public static final String KEY_STATUS = "status";
    public static final String KEY_FAIL_REASON = "fail_reason";
    public static final String KEY_LIMIT = "limit";
    public static final String KEY_CURSOR = "cursor";
    public static final String KEY_GROUP_CHAT_LIST = "group_chat_list";
    public static final String KEY_NEXT_CURSOR = "next_cursor";
    public static final String KEY_CHAT_ID = "chat_id";
    public static final String KEY_GROUP_CHAT = "group_chat";
    public static final String KEY_NAME = "name";
    public static final String KEY_OWNER = "owner";

    // ---- 口径数字 ----
    /** 纯文本内容上限 (UTF-8 字节数, 超长拒不自拆; 注解表达不了字节长故在 Validator 判) */
    public static final int CONTENT_MAX_BYTES = 4000;
    /** 单次群发客户群数上限 (企微 add_msg_template chat_id_list 上限) */
    public static final int CHAT_ID_MAX = 2000;
    /** token 提前刷新窗口 (秒): 到期前该窗口内即重取, 免边界时刻拿着刚过期的 token 外呼 */
    public static final int TOKEN_REFRESH_AHEAD_SEC = 300;
    /** 上游成功码 */
    public static final int ERRCODE_OK = 0;
    /** 本地外呼/回包解析失败无上游码, errcode 槽落该占位值 (详情在 errmsg 槽) */
    public static final int ERRCODE_LOCAL = -1;
    /** 客户群列表单页条数 (企微 groupchat/list limit) */
    public static final int GROUP_LIST_PAGE_SIZE = 100;
    /** 逐群详情并发上限 (串行 226 群约 60s, 并发后缩短到数秒; 上游限流由 WECOM-0002 暴露) */
    public static final int GROUP_DETAIL_CONCURRENCY = 8;
    /** 客户群正常状态 (groupchat/list status=0); 非 0 (离职/继承中) 详情会 60011, 不返回 */
    public static final int GROUP_CHAT_STATUS_NORMAL = 0;

    // ---- 技术告警文案 (log.warn 占位 {} 走 SLF4J 原生) ----
    public static final String LOG_UPSTREAM_FAILED = "[wecom] 企微外呼失败: {}";
    public static final String LOG_PARSE_FAILED = "[wecom] 企微回包解析失败: {}";
    public static final String LOG_GROUP_SKIPPED = "[wecom] 跳过非正常状态客户群: chat_id={} status={}";
    public static final String LOG_GROUP_SYNCED = "[wecom] 客户群快照已刷新: {} 个";
    public static final String LOG_GROUP_SYNC_STARTUP_FAILED = "[wecom] 启动预热客户群快照失败: {}";
    /** 外呼 HTTP 失败详情模板: 只出状态码 —— 凭据在 URL query, 异常 getMessage() 会带整条 URI 与回体 */
    public static final String FMT_HTTP_STATUS = "HTTP %s";

    private WecomConstants() {
    }
}