package com.jc.oa.system.config;

import com.jc.oa.common.web.ErrorCode;

/**
 * 系统配置模块错误码 (D-sys: 字典 / 渠道 / 标签 / 自定义工作流)。
 * 号段 SYS-0030 起, 与 D-auth 的 SYS-0001~0024 错开; 本域自持枚举, 不引用 system.auth 包
 * (并行域互不依赖, backend-plan 互不干扰规则 1)。
 */
public enum SysConfigErrorCode implements ErrorCode {

    /** SYS-0030 字典类型不存在 (系统配置页无新建字典入口, 故不自动建类型) */
    DICT_TYPE_NOT_FOUND("SYS-0030", "字典类型不存在"),

    /** SYS-0031 枚举值为空 (照前端抽屉「枚举值不能为空」) */
    DICT_VALUE_BLANK("SYS-0031", "枚举值不能为空"),

    /** SYS-0032 渠道名称已存在 (抓包 channels 行无 id, 名称即身份) */
    CHANNEL_NAME_EXISTS("SYS-0032", "渠道名称已存在"),

    /** SYS-0033 同字典下枚举值重复 (sys_dict_data 无唯一约束, 应用层兜底) */
    DICT_VALUE_DUPLICATED("SYS-0033", "同一字典下枚举值不能重复"),

    /** SYS-0034 内置渠道不可停用 (原站文案: 站内消息一定会发) */
    CHANNEL_BUILTIN_LOCKED("SYS-0034", "内置渠道不可停用"),

    /** SYS-0035 渠道不存在 */
    CHANNEL_NOT_FOUND("SYS-0035", "渠道不存在"),

    /** SYS-0036 渠道类型不合法 (限 Webhook/SMTP/企微应用/内置) */
    CHANNEL_TYPE_INVALID("SYS-0036", "渠道类型不合法"),

    /** SYS-0037 标签分类不存在 (tag_ 前缀类型里没有这个 dict_name; 本仓不自动建分类) */
    TAG_CAT_NOT_FOUND("SYS-0037", "标签分类不存在"),

    /** SYS-0038 打款公司简称已存在 (简称是标识符, sys_dict_data 无唯一约束, 应用层兜底) */
    PAYER_SHORT_EXISTS("SYS-0038", "打款公司简称已存在"),

    /** SYS-0039 打款公司不存在 (编辑态原简称定位不到行) */
    PAYER_NOT_FOUND("SYS-0039", "打款公司不存在"),

    /** SYS-0040 付款时机·期望完成日不合法 (限 1~31 的整数) */
    PAY_TIMING_DAY_INVALID("SYS-0040", "期望完成日只能是 1~31 的整数"),

    /** SYS-0041 自定义字段名已被占用 (字段名全表唯一, 它是这张表的行键) */
    FIELD_NAME_EXISTS("SYS-0041", "字段名已存在"),

    /** SYS-0042 自定义字段不存在 (toggle 定位不到行) */
    FIELD_NOT_FOUND("SYS-0042", "自定义字段不存在"),

    /** SYS-0043 打款公司简称必填 */
    PAYER_SHORT_REQUIRED("SYS-0043", "打款公司简称必填"),

    /** SYS-0044 打款公司全称必填 */
    PAYER_NAME_REQUIRED("SYS-0044", "打款公司全称必填"),

    /** SYS-0045 打款公司简称不可改 (标识符, 关联引用按它判) */
    PAYER_SHORT_LOCKED("SYS-0045", "打款公司简称是标识符，不可修改"),

    /** SYS-0046 打款公司快照序列化失败 (程序性; 带底层原因) */
    PAYER_JSON_BAD("SYS-0046", "打款公司信息序列化失败: {}"),

    /** SYS-0047 渠道名称必填 */
    CHANNEL_NAME_REQUIRED("SYS-0047", "渠道名称为必填"),

    /** SYS-0048 标签标识符重复 (原误挂 DICT_VALUE_DUPLICATED 配覆盖文案, 拆出) */
    TAG_NAME_EXISTS("SYS-0048", "标签标识符不能重复"),

    /** SYS-0049 系统参数值不是整数 (带键与原值) */
    CONFIG_NOT_INT("SYS-0049", "系统参数 {} 不是整数: {}"),

    /** SYS-0050 字典扩展信息 JSON 解析失败 (带底层原因) */
    DICT_EXT_BAD("SYS-0050", "字典扩展信息解析失败: {}"),

    /** SYS-0051 工作流节点解析失败 (带节点与底层原因) */
    WORKFLOW_PARSE_BAD("SYS-0051", "工作流节点解析失败 {}: {}"),

    /** SYS-0052 字典条目标识不合法 (CT1, 格式照前端 DICT_CODE_RE 同式: 英文/数字/-/_ 最长 32) */
    DICT_CODE_INVALID("SYS-0052", "标识「{}」不合规 —— 只能用英文字母、数字、- 和 _,最长 32 位"),

    /** SYS-0054 字典编码已存在 (CT1② 新建类型查重; SYS-0053 已被 D-auth 角色域占用, 跳号防两域同码) */
    DICT_TYPE_EXISTS("SYS-0054", "字典编码已存在 —— 换一个编码"),


    /** SYS-0055 字典编码占用标签前缀 (CT1②: tag_ 前缀类型归标签轨, 混建会让 tagVals 键静默串行) */
    DICT_TYPE_PREFIX_RESERVED("SYS-0055", "字典编码不能以 tag_ 开头 —— 标签分类在「标签管理」页签维护"),

    /** SYS-0056 同字典内条目标识重复 (CT1, 忽略大小写照前端; 跨批并发由 uk_sys_dict_data_type_code 兜底) */
    DICT_CODE_EXISTS("SYS-0056", "标识「{}」已被同字典其他条目占用"),

    /** SYS-0057 keyed 快捷追加缺英文标识 (CT5 二期 T1; 资产编号拼接要用, 前端 keyedDictNext 同口径) */
    DICT_CODE_REQUIRED("SYS-0057", "标识必填 —— 资产编号要用"),

    /** SYS-0058 快捷追加不受理的字典 (CT5 二期 T1: 只改叫法型 payWay / 打款公司 payer / 标签 tag_ 轨) */
    DICT_NOT_APPENDABLE("SYS-0058", "该字典不支持快捷新增条目"),

    /** SYS-0059 名称与既有条目内部值冲突 (dict_value 唯一索引 uk_sys_dict_data_type_value 的应用层预检;
     *  2026-11-10 生产 SYS-500 案例: keyed 行改名只换 label 留旧 value, 新增同名条目 value=label 回落即撞
     *  裸 DuplicateKeyException —— 预检转业务码, 撞库并发兜底归全局翻译器另立刀) */
    DICT_VALUE_CONFLICT("SYS-0059", "名称「{}」与字典里已有条目的内部值冲突 —— 换一个名称，或先改掉旧条目"),

/** SYS-0060 打卡需拍照开关只收布尔 (2026-11-25 拍照配置化刀) */
    CHECKIN_PHOTO_INVALID("SYS-0060", "打卡需拍照开关只能是 true 或 false"),

    /** SYS-0061 打卡需活体开关只收布尔 (2026-11-26 活体配置化刀) */
    CHECKIN_LIVENESS_INVALID("SYS-0061", "打卡需活体开关只能是 true 或 false"),

    /** SYS-0062 可疑打卡通知接收人超上限 (2026-12-07 可疑卡通知刀) */
    CHECKIN_SUSPICIOUS_NOTIFY_TOO_MANY("SYS-0062", "通知接收人最多 20 人"),

    /** SYS-0063 接收人不是启用的内部账号 (带原值; 停用/已删/供应商/非数字同拒) */
    CHECKIN_SUSPICIOUS_NOTIFY_INVALID("SYS-0063", "通知接收人「{}」不是启用的内部账号"),

    /** SYS-0064 补卡时限天数须 ≥0 整数 (2026-12-15 补卡时限刀; 0 = 仅当天) */
    PATCH_CARD_DAYS_INVALID("SYS-0064", "补卡时限天数只能是 0 或正整数（0 = 仅当天）"),

    /** SYS-0065 补卡仅限当月开关只收布尔 (2026-12-15 补卡时限刀) */
    PATCH_CARD_CURRENT_MONTH_INVALID("SYS-0065", "补卡仅限当月开关只能是 true 或 false"),

    /** SYS-0066 执行环节字典值不能带加号 (复合环节须拆成原子环节; 让号 0060→0066 避与本分支 0060-0065 撞号) */
    STAGE_PLUS_INVALID("SYS-0066", "执行环节不能带 + 或 ＋：「{}」"),

    /** SYS-0067 打卡定位方式只能是 amap 或 system (2026-12-24 定位方式切换刀) */
    CHECKIN_LOCATION_PROVIDER_INVALID("SYS-0067", "打卡定位方式只能是高德定位或手机定位"),

    /** SYS-0068 需求默认受理人不是启用的管理员账号 (带原值; 非数字/不存在/停用/非管理员同拒) */
    DEMAND_DEFAULT_HANDLER_INVALID("SYS-0068", "默认受理人「{}」不是启用的管理员账号");

    private final String code;
    private final String message;

    SysConfigErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
