package com.jc.oa.msg.notify;

/** 通知基座共享常量: 受众/渠道 code、scope 键、变量类型、日志与校验文案。 */
public final class NotifyConstants {

    /** 受众: 业务单发起人 (scope.initiatorId, 缺失时按 initiatorName 反查) */
    public static final String AUDIENCE_INITIATOR = "INITIATOR";
    /** 受众: 项目商务负责人 (scope.projectId) */
    public static final String AUDIENCE_BIZ_OWNER = "BIZ_OWNER";
    /** 受众: 持某权限点的启用账号 (audience_param = 权限点) */
    public static final String AUDIENCE_POINT = "POINT";
    /** 受众: 供应商门户账号 (scope.supplierId) */
    public static final String AUDIENCE_SUPPLIER = "SUPPLIER";
    /** 受众: admin 角色绑定的启用账号 (audience_param 忽略; 管理员全知, 当前仅结算链路由挂载) */
    public static final String AUDIENCE_ADMIN = "ADMIN";
    /** 受众: 事件方现算的收件人 (scope.receivers, sys_user.id 列表; 任务中心按行取「这一行的目标人/发起人」) */
    public static final String AUDIENCE_RECEIVERS = "RECEIVERS";

    /** 渠道: 站内信 (sys_message) */
    public static final String CHANNEL_SITE = "site";
    /** 渠道: 移动端推送 (uniCloud 中继 → UniPush; 未配 relay 地址时静默禁用) */
    public static final String CHANNEL_PUSH = "push";

    /** push 渠道批上限与外呼超时已迁 PushProps (oa.push.*, 2026-11 配置化刀) */

    /** push 渠道: 中继请求体键 (uniCloud unipush-relay 协议, 单源) */
    public static final String PUSH_KEY_CID = "cid";
    public static final String PUSH_KEY_TITLE = "title";
    public static final String PUSH_KEY_CONTENT = "content";
    public static final String PUSH_KEY_PAYLOAD = "payload";
    public static final String PUSH_KEY_LINK = "link";
    public static final String PUSH_KEY_PUSHES = "pushes";
    public static final String PUSH_KEY_SECRET = "secret";
    /** push 渠道: 是否发系统通知消息 (iOS 必须 true; Android 透传走 app 本地渲染) */
    public static final String PUSH_KEY_FORCE_NOTIFICATION = "forceNotification";
    /** push 渠道: iOS 平台串 (sys_push_device.platform 取值) */
    public static final String PUSH_PLATFORM_IOS = "ios";

    /** push 渠道: 运行期日志 (未配置 = 静默禁用只 debug; 外呼失败 warn 不抛, 站内信兜底) */
    public static final String DEBUG_PUSH_DISABLED = "push 渠道未配置 relay 地址/密钥, 静默禁用";
    public static final String WARN_PUSH_HTTP = "push 中继返回非 2xx, 本批未推: {}";
    public static final String WARN_PUSH_FAIL = "push 中继外呼失败, 本批未推: {}";

    /** scope: 发起人账号 id / 发起人显示名 / 供应商 id / 项目 id */
    public static final String SCOPE_INITIATOR_ID = "initiatorId";
    public static final String SCOPE_INITIATOR_NAME = "initiatorName";
    public static final String SCOPE_SUPPLIER_ID = "supplierId";
    public static final String SCOPE_PROJECT_ID = "projectId";
    /** scope: 现算收件人列表 (List&lt;Long&gt;, 供 AUDIENCE_RECEIVERS 消费) */
    public static final String SCOPE_RECEIVER_IDS = "receivers";

    /** 变量类型 (前端展示/校验提示用) */
    public static final String VAR_TYPE_TEXT = "text";
    public static final String VAR_TYPE_AMOUNT = "amount";

    /** 占位符形式 {varName}; %s = 变量名 */
    public static final String FMT_PLACEHOLDER = "{%s}";
    /** 占位符识别正则: 字母开头 + 字母数字下划线 (模板契约校验/渲染共用) */
    public static final String HOLDER_REGEX = "\\{([A-Za-z][A-Za-z0-9_]*)}";
    /** 变量契约问题文案 (启动校验日志) */
    public static final String FMT_PROBLEM_UNKNOWN = "未声明变量: %s";
    public static final String FMT_PROBLEM_MISSING = "缺少占位: %s";

    /** 模板正文上限 (标题上限 200 与 V6 列宽一致, 校验在 WriteService) */
    public static final int TEMPLATE_CONTENT_MAX = 2000;
    public static final int TEMPLATE_TITLE_MAX = 200;
    /** 留痕展示: 标题｜正文 */
    public static final String FMT_TPL_LOG = "%s｜%s";

    /** 留痕动作 (sys_msg_template_log.action) */
    public static final String ACTION_UPDATE = "update";
    public static final String ACTION_RESTORE = "restore";

    /** 运行期日志 */
    public static final String WARN_TPL_MISSING = "消息模板未落库, 跳过发送: {}";
    public static final String WARN_TPL_CONTRACT = "消息模板变量契约不一致, 跳过发送: {} ({})";
    public static final String WARN_AUDIENCE_MISSING = "受众解析器未注册, 跳过路由 id={}: {}";
    public static final String WARN_AUDIENCE_AMBIGUOUS = "发起人昵称命中多个账号, 跳过发送以免误发: {} ({} 人)";
    public static final String WARN_CHANNEL_MISSING = "消息渠道未注册, 跳过路由 id={}: {}";
    public static final String WARN_TPL_UNREGISTERED = "路由引用了未在代码注册的模板: {}";
    public static final String WARN_TPL_NO_ROUTE = "模板未配置启用路由, 不会有任何发送: {}";
    public static final String WARN_ROUTE_AUDIENCE = "路由受众未注册: route={} audience={}";
    public static final String WARN_ROUTE_CHANNEL = "路由渠道未注册: route={} channel={}";
    public static final String WARN_ROUTE_TEMPLATE = "路由引用了未注册模板: route={} template={}";

    /** 对账问题文案 (%s 占位; 供 NotifyTemplateValidatorRunner.problems() 一次成形, 逐字同 WARN_* 对应条) */
    public static final String FMT_PROBLEM_TPL_MISSING = "消息模板未落库, 跳过发送: %s";
    public static final String FMT_PROBLEM_TPL_CONTRACT = "消息模板变量契约不一致, 跳过发送: %s (%s)";
    public static final String FMT_PROBLEM_TPL_UNREGISTERED = "路由引用了未在代码注册的模板: %s";
    public static final String FMT_PROBLEM_TPL_NO_ROUTE = "模板未配置启用路由, 不会有任何发送: %s";
    public static final String FMT_PROBLEM_ROUTE_AUDIENCE = "路由受众未注册: route=%s audience=%s";
    public static final String FMT_PROBLEM_ROUTE_CHANNEL = "路由渠道未注册: route=%s channel=%s";

    private NotifyConstants() {
    }
}
