package com.jc.oa.system;

import java.util.List;
import java.util.Set;

/**
 * 系统域共享常量 (权限点 / 账号词 / 留痕词), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class SystemConstants {

    /** 权限点: 字典维护 (修改/删除/全量覆写) */
    public static final String DICT = "dict";
    /** 权限点: 字典项快捷新增 (CT4 二期快捷入口, 与字典管理点分离; 树节点 act:dict.add) */
    public static final String DICT_ADD = "dict.add";
    /** coded 只改叫法型单源 (CT5 快捷入口拒追加判据, 与前端 biz/dict.ts CODE_BOUND_DICTS 同源:
     *  编码在代码里认, 增删要连代码一起改) */
    public static final List<String> CODE_BOUND_CODES = List.of("payWay");
    /** 字典条目英文标识格式 (CT1, 前端 DICT_CODE_RE 同式: 英文/数字/-/_ 最长 32) */
    public static final String DICT_CODE_PATTERN = "^[A-Za-z0-9_-]{1,32}$";
    /** 字典类型编码格式 (CT1② 新建类型, bootstrap DICT 键名): 字母开头, 存量 payWay/customer_industry 全合此式 */
    public static final String DICT_TYPE_PATTERN = "^[A-Za-z][A-Za-z0-9_]{0,31}$";
    /** 权限点: 角色更新 */
    public static final String ROLE_UPDATE_POINT = "system:role:update";
    /** 权限点: 渠道维护 */
    public static final String CHANNEL_POINT = "channel";
    /** 内置管理员账号/角色键 */
    public static final String ADMIN = "admin";
    /** 权限目录组前缀 (SysadminPermCatalog) */
    public static final String GRP_PREFIX = "grp:";
    /** 用户启停留痕字段名 */
    public static final String STATUS_TEXT = "状态";
    /** sys_user.status 数值值域 (BR-SYS-1 状态字段语义 0 启用 1 停用; 登录闸/门户登录/通讯录过滤共用) */
    public static final int USER_STATUS_ENABLED = 0;
    public static final int USER_STATUS_DISABLED = 1;

    /** system 域域名标识 (原聚合 contributor 域名, B9b 聚合退役后仅日志/排障语义保留) */
    public static final String DOMAIN = "system";

    /** 基线词 (SysadminConstants.BASES 表内 employee 行; 无角色会话回落基线) */
    public static final String BASE_EMPLOYEE = "employee";

    /** 内置管理员初始密码字符表 (去易混字符 I O 0 1 l; AdminBootstrapRunner 单源) */
    public static final String PWD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789";

    /** 防时序枚举 dummy bcrypt 桩 (固定串的哈希; user==null 时 matches 照跑同耗, 不短路泄存在性) */
    public static final String DUMMY_PASSWORD_HASH = "$2a$10$9OGaRsnMC7dmMAm7x7b0pe1QYQy2hxsFzXKBrrtUecm.Rk/J8TUKS";

    /** 渠道类型白名单值域 (原站新增渠道弹窗 select 四项) */
    public static final String CHANNEL_WEBHOOK = "Webhook";
    public static final String CHANNEL_SMTP = "SMTP";
    public static final String CHANNEL_WECOM = "企微应用";
    public static final String CHANNEL_BUILTIN = "内置";
    /** 渠道类型白名单 (上四颗组集) */
    public static final Set<String> CHANNEL_TYPES =
            Set.of(CHANNEL_WEBHOOK, CHANNEL_SMTP, CHANNEL_WECOM, CHANNEL_BUILTIN);

    /** 内置管理员 (AdminBootstrapRunner) */
    public static final String ADMIN_NICKNAME = "系统管理员";
    public static final String ERR_ADMIN_PWD_WEAK = "ADMIN_INIT_PASSWORD 不满足密码规则 (≥8 位含字母+数字)";
    public static final String LOG_ADMIN_CREATED = "已创建初始管理员 admin; 一次性密码: {} (仅此一次, 首登强制改密)";
    public static final String LOG_ADMIN_CREATED_CONFIGURED = "已创建初始管理员 admin (使用 ADMIN_INIT_PASSWORD 环境变量口令, 首登强制改密)";

    /** 登录留痕结果词与告警 (AuthService; sys_user_log.detail) */
    public static final String LOGIN_LOCKED = "账号锁定中";
    public static final String LOGIN_DISABLED = "账号已停用";
    public static final String LOGIN_BAD_PASSWORD = "密码错误";
    public static final String LOGIN_LOCKED_OUT = "连续失败锁定";
    public static final String LOGIN_OK = "登录成功";
    public static final String LOG_PWD_CHANGED = "用户改密成功 userId={}";
    public static final String LOG_LOCKED_WARN = "账号连续失败 {} 次已锁定 15min username={}";

    /** 账号停启联动日志 (SysUserStatusWriteService, 审批完结联动刀) */
    public static final String LOG_STATUS_DISABLED = "账号联动: 账号 {} 已停用";
    public static final String LOG_STATUS_ENABLED = "账号联动: 账号 {} 已恢复启用";
    public static final String LOG_STATUS_SESSIONS_PURGED = "账号联动: 已清除账号 {} 在途会话 {} 个";

    /** 账号管理留痕动作词与字段标签 (SysadminUserService) */
    public static final String USER_LOG_CREATE = "创建账号";
    public static final String LABEL_NICKNAME = "姓名";
    public static final String LABEL_PHONE = "手机号";
    public static final String LABEL_EMAIL = "邮箱";
    public static final String USER_LOG_RESET_PWD = "重置密码";
    public static final String LABEL_ROLE = "角色";
    /** 账号数据域档位留痕字段标签 (SysadminUserDataScopeService, governance §12) */
    public static final String LABEL_DATA_SCOPE = "数据域档位";
    public static final String STATE_ENABLED = "启用";
    public static final String STATE_DISABLED = "停用";

    /** sysadmin 载体 (SysadminStore) */
    public static final String OPER_TITLE = "系统账号";
    public static final String LOG_STORE_DESER_FAIL = "sysadmin 载体反序列化失败 bizObject={} bizId={}";
    public static final String ERR_STORE_CORRUPT = "系统管理载体数据损坏";
    public static final String ERR_STORE_SERIALIZE = "系统管理载体序列化失败";

    /** 渠道/配置/付款时机/打款公司/标签 (config 包 log 与留痕词) */
    public static final String LOG_CHANNEL_TOGGLE = "渠道启停 name={} → enabled={}";
    public static final String PAY_TIMING_NOTE = "结算期望完成日";
    public static final String LOG_PAY_TIMING = "付款时机·期望完成日 → {}";
    public static final String PAY_TIMING_REMARK = "系统配置页-付款时机卡维护";
    public static final String LOG_PAYER_SAVE = "打款公司{} short={}";
    public static final String PAYER_ACTION_NEW = "新增";
    public static final String PAYER_ACTION_EDIT = "编辑";
    public static final String LOG_TAG_SAVE = "标签维护 cat={} → {} 个标签值";

    /** 结算期望完成日参数键 (月中批/月末批付款日由此派生) */
    public static final String PAY_TIMING_DUE_DAY_KEY = "settle.expected_day";

    /** 打卡需拍照开关参数键 (2026-11-25 拍照配置化刀: 关=免拍, 外勤仍必拍; 经 /checkin/self 下发 App) */
    public static final String CHECKIN_PHOTO_REQUIRED_KEY = "checkin.photo_required";
    /** 布尔配置关值 (sys_config 值恒字符串; 缺行/非 false 一律 true 保守回落) */
    public static final String CONFIG_FALSE = "false";
    public static final String CHECKIN_PHOTO_NOTE = "打卡需拍照";
    public static final String CHECKIN_PHOTO_REMARK = "系统配置页-打卡参数卡维护";
    public static final String LOG_CHECKIN_PHOTO = "打卡需拍照开关 → {}";

    /** 打卡需活体开关参数键 (2026-11-26 活体配置化刀: 关=跳过活体段; 活体仍依赖人脸通道) */
    public static final String CHECKIN_LIVENESS_REQUIRED_KEY = "checkin.liveness_required";
    public static final String CHECKIN_LIVENESS_NOTE = "打卡需活体";
    public static final String CHECKIN_LIVENESS_REMARK = "系统配置页-打卡参数卡维护";
    public static final String LOG_CHECKIN_LIVENESS = "打卡需活体开关 → {}";

    /** 打卡参数卡备注 (考勤设置-打卡方式-打卡参数卡维护; 多键共用单源防重复字面量) */
    public static final String CHECKIN_CARD_REMARK = "考勤设置-打卡方式-打卡参数卡维护";

    /** 打卡定位方式参数键 (2026-12-24 定位方式切换刀: amap=高德定位 / system=手机定位; 经 /checkin/self 下发 App) */
    public static final String CHECKIN_LOCATION_PROVIDER_KEY = "checkin.location_provider";
    public static final String CHECKIN_LOCATION_PROVIDER_AMAP = "amap";
    public static final String CHECKIN_LOCATION_PROVIDER_SYSTEM = "system";
    public static final String CHECKIN_LOCATION_PROVIDER_NOTE = "打卡定位方式";
    public static final String CHECKIN_LOCATION_PROVIDER_REMARK = CHECKIN_CARD_REMARK;
    public static final String LOG_CHECKIN_LOCATION_PROVIDER = "打卡定位方式 → {}";

    /** 可疑打卡通知接收人参数键 (2026-12-07 刀: JSON 数组 sys_user id; 空=发送时回落 hr 角色) */
    public static final String CHECKIN_SUSPICIOUS_NOTIFY_USERS_KEY = "checkin.suspicious_notify_users";
    public static final String CHECKIN_SUSPICIOUS_NOTIFY_NOTE = "可疑打卡通知接收人";
    public static final String CHECKIN_SUSPICIOUS_NOTIFY_REMARK = CHECKIN_CARD_REMARK;
    public static final String LOG_CHECKIN_SUSPICIOUS_NOTIFY = "可疑打卡通知接收人 → {} 人";
    /** 接收人上限 (与前端选人件 max 同值) */
    public static final int CHECKIN_SUSPICIOUS_NOTIFY_MAX = 20;

    /** 补卡时限天数参数键 (2026-12-15 补卡时限刀: 全局默认, 组级 patch_card_days 优先; 0 = 仅当天) */
    public static final String PATCH_CARD_DAYS_KEY = "attendance.patch_card_days";
    public static final String PATCH_CARD_DAYS_NOTE = "补卡时限天数";
    public static final String PATCH_CARD_DAYS_REMARK = CHECKIN_CARD_REMARK;
    public static final String LOG_PATCH_CARD_DAYS = "补卡时限天数 → {}";
    /** 补卡时限天数全局兜底值 (缺行/脏值回落; attendance 域自持同值副本经 parity 钉) */
    public static final int PATCH_CARD_DAYS_DEFAULT = 7;

    /** 补卡仅限当月开关参数键 (2026-12-15 补卡时限刀: 开 = 不能补上个月的卡, APR-1151) */
    public static final String PATCH_CARD_CURRENT_MONTH_ONLY_KEY = "attendance.patch_card_current_month_only";
    public static final String PATCH_CARD_CURRENT_MONTH_ONLY_NOTE = "补卡仅限当月";
    public static final String PATCH_CARD_CURRENT_MONTH_ONLY_REMARK = CHECKIN_CARD_REMARK;
    public static final String LOG_PATCH_CARD_CURRENT_MONTH = "补卡仅限当月开关 → {}";

    /** 需求默认受理人参数键 (external agent demand: 启用的管理员 sys_user.id 字符串; 空 = 未配置;
     *  需求域自持同值副本, 由 DemandConfigKeyParityTest 双源校验) */
    public static final String DEMAND_DEFAULT_HANDLER_KEY = "demand.default_handler_id";
    public static final String DEMAND_DEFAULT_HANDLER_NOTE = "需求默认受理人";
    public static final String DEMAND_DEFAULT_HANDLER_REMARK = "系统配置页-需求默认受理人维护";
    public static final String LOG_DEMAND_DEFAULT_HANDLER = "需求默认受理人 → {}";

    // ==== 业务参数下发键 (GET /api/config param.* 前缀; 源 = FrontendProps 镜像, 2026-11 配置化刀) ====
    public static final String PARAM_UPLOAD_PERSONNEL_MAX_FILE_MB = "param.upload.personnelMaxFileMb";
    public static final String PARAM_APPROVAL_ATTACH_MAX_FILES = "param.approval.attachMaxFiles";
    public static final String PARAM_APPROVAL_CHAIN_MAX_SIZE = "param.approval.chainMaxSize";
    public static final String PARAM_REPORT_MAX_RECEIVERS = "param.report.maxReceivers";
    public static final String PARAM_REPORT_MAX_ATTACHMENTS = "param.report.maxAttachments";
    public static final String PARAM_TASK_MAX_ASSIGNEES = "param.task.maxAssignees";

    /** 本仓 19 个展示类字典编码 (恒定输出, 顺序照 docs/dom/system.md 第 1→2 页) */
    public static final List<String> DISPLAY_CODES = List.of(
            "tagCat", "dataType", "costL2", "costL1", "payNote", "deduct", "invType", "payWay", "payer",
            "unit", "taxRate", "status", "teamCat", "teamType", "industry", "acceptStage", "bankList",
            "acctKind", "idType");

    /** 执行环节字典编码 (客户环节执行的原子环节值域; 值不能带 +/＋) */
    public static final String ACCEPT_STAGE = "acceptStage";

    /** 标签/付款方字典约定 (V5): dict_type 以 tag_ 开头; payer 现码与 rewrite 遗留码 */
    public static final String TAG_PREFIX = "tag_";
    public static final String PAYER_CODE = "payer";

    /** 密码/账号/手机/角色编码正则 (注册与校验共用) */
    public static final String RE_PASSWORD = "^(?=.*[A-Za-z])(?=.*\\d).{8,}$";
    public static final String RE_USERNAME = "^[a-z][a-z0-9._-]{2,31}$";
    public static final String RE_PHONE = "^\\d{11}$";
    public static final String RE_ROLE_CODE = "^[a-z][a-z0-9_]*$";

    /** 自定义角色标识自动发号 (R2 翻案 oa-src 8d80a5a): role_+类内最小未占用号, 不跟名称/日期 */
    public static final String ROLE_AUTO_PREFIX = "role_";
    public static final String ROLE_AUTO_FORMAT = ROLE_AUTO_PREFIX + "%d";
    public static final String RE_ROLE_AUTO = "^" + ROLE_AUTO_PREFIX + "(\\d+)$";

    /** 功能点前缀 (权限目录三族; GRP_PREFIX 同族) */
    public static final String MENU_PREFIX = "menu:";
    public static final String PAGE_PREFIX = "page:";
    public static final String ACT_PREFIX = "act:";
    /** 角色通配 (readRoles ["*"]) */
    public static final String WILDCARD = "*";

    /** 载体对象名 (sysadmin 借 sys_field_data 两对象; FA3 刀 2 起字段 ACL 基线默认行第三对象,
     *  FA4 起角色覆盖行第四对象 —— R2 定稿: biz_object 按基线 code / 角色 role_key 展开分档,
     *  biz_id 恒 0 (列是 BIGINT 装不下 code), uk(biz_object,biz_id) 由对象名满足) */
    public static final String STORE_ROLE = "sysadmin.role";
    public static final String STORE_ACCOUNT = "sysadmin.account";
    public static final String STORE_FIELD_ACL_BASE = "sysadmin.field_acl_base.%s";
    public static final String STORE_FIELD_ACL_OVERRIDE = "sysadmin.field_acl_override.%s";
    /** 读键 (原 bootstrap 贡献键词, B9b 聚合退役后 = 读端点键) */
    public static final String KEY_MENU_TREE = "menuTree";
    /** 读视图行版本后缀 */
    public static final String VERSION_SUFFIX = "_v";
    /** 读接口路径前缀 (SysadminUserService url) */
    public static final String PATH_USERS = "/api/sysadmin/users/";
    /** 账号类型词 (user_type=1 供应商 / 其余内部) */
    public static final String USER_TYPE_SUPPLIER = "supplier";
    public static final String USER_TYPE_INTERNAL = "internal";

    /** 操作留痕渲染 (operParam 手工转义 JSON; 密码掩码; 多值并列斜杠) */
    public static final String FMT_OPER_PARAM = "{\"field\":\"%s\",\"from\":\"%s\",\"to\":\"%s\"}";
    public static final String ESC_BACKSLASH = "\\\\";
    public static final String ESC_QUOTE = "\\\"";
    public static final String MASK_PASSWORD = "******";
    public static final String SEP_SLASH = " / ";

    /** keyed 字典编码单源 (keyed 先行刀 S1): serialize 仅对集合内字典每行追加 id/c 两键, 集合外零变化;
     *  写死不引 asset 域常量 (照 AssetConstants.DICT_TYPE_* 先例各写各的, 免域反向依赖) */
    public static final List<String> KEYED_CODES = List.of("assetOrg", "assetCat");

    /** 字典渲染键 ({t,v} 对象数组 / payerInfo ext_json 展开键) */
    public static final String KEY_T = "t";
    public static final String KEY_V = "v";
    /** keyed 行追加键: id = 行主键 (Long 走 JSON 串) / c = 英文标识 (空出空串, 保 {t,v,id,c} 键序稳定免前端判空) */
    public static final String KEY_ID = "id";
    public static final String KEY_C = "c";
    public static final String KEY_SHORT = "short";
    public static final String KEY_FULL = "full";
    public static final String KEY_FULL_NAME = "fullName";
    public static final String KEY_ADDR = "addr";
    public static final String KEY_ADDRESS = "address";
    public static final String KEY_TEL = "tel";
    public static final String KEY_PHONE = "phone";
    public static final String PAYER_LEGACY_CODE = "pay_company";

    /** DICT 派生键 (snapshot 两聚合键) */
    public static final String TAG_VALS = "tagVals";
    public static final String PAYER_INFO = "payerInfo";

    /** 付款方抬头 ext JSONB 三键 */
    public static final String PAYER_FULL = "full";
    public static final String PAYER_ADDR = "addr";
    public static final String PAYER_TEL = "tel";

    /** workflow 行桥键 ({id, code, biz, name, nodes[], enabled}) */
    public static final String WF_ID = "id";
    public static final String WF_CODE = "code";
    public static final String WF_BIZ = "biz";
    public static final String NAME = "name";
    public static final String WF_NODES = "nodes";
    public static final String WF_ENABLED = "enabled";

    /** esc 查找字符 (操作留痕转义) 与页签键 */
    public static final String CH_BACKSLASH = "\\";
    public static final String CH_QUOTE = "\"";
    public static final String KEY_CUSTOMERS = "customers";

    private SystemConstants() {
    }
}
