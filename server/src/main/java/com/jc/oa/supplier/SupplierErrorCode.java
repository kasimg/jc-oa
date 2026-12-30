package com.jc.oa.supplier;

import com.jc.oa.common.web.ErrorCode;

/**
 * 供应商域错误码 (SUP-xxxx), 语义照契约 §2 逐字。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达。
 */
public enum SupplierErrorCode implements ErrorCode {

    /** SUP-0001 供应商名称已存在 */
    NAME_EXISTS("SUP-0001", "供应商名称已存在"),

    /** SUP-0002 供应商不存在或已删除 (变更申请单挂错档/不存在亦复用本码) */
    NOT_FOUND("SUP-0002", "供应商不存在或已删除"),

    /** SUP-0003 邀约链接已失效 (过期/已用/作废 三态统一) */
    TOKEN_INVALID("SUP-0003", "邀约链接已失效"),

    /** SUP-0004 企业类型必填项缺失 (legal/usci/licenseExp/legalIdNo) */
    COMPANY_REQUIRED("SUP-0004", "企业类型必填项缺失"),

    /** SUP-0005 待供应商完善，不可停用 */
    PENDING_NOT_DISABLE("SUP-0005", "待供应商完善，不可停用"),

    /** SUP-0006 联系人规则不满足 (≥2/恰一主/name+phone/账户 bank+acct) */
    CONTACT_RULE("SUP-0006", "联系人规则不满足"),

    /** SUP-0007 无变更内容 */
    NO_CHANGE("SUP-0007", "无变更内容"),

    /** SUP-0008 账号或密码错误 (门户登录: 错密码 / 账号不存在 / 非门户账号同码同文, 防账号枚举;
     *  密码验对后的档案与账号状态拒绝改走 SUP-0021/0022 专门提示, B6b 2026-11-07; 补重置指引=F5 手册口径) */
    LOGIN_FAILED("SUP-0008", "账号或密码错误 —— 供应商账号由商务邀约生成, 忘记密码找商务重置"),

    /** SUP-0009 门户登录锁定中 (连续失败 5 次锁 10min, 与主站 SYS-0003 同语义不同时长) */
    LOGIN_LOCKED("SUP-0009", "失败次数过多, 账号已锁定 10 分钟"),

    /** SUP-0010 变更申请驳回未填原因 (措辞逐字取 SRC SupplierDetail.vue:270 那句, 两轨同源) */
    REJECT_NO_REASON("SUP-0010", "驳回要写明原因，让供应商知道该改什么"),

    /** SUP-0011 统一社会信用代码已被占用 (表级唯一不含逻辑删语义, 已删除档也占位,) */
    CREDIT_CODE_EXISTS("SUP-0011", "统一社会信用代码已被使用（已删除的供应商档也占用税号）"),

    /** SUP-0012 联系人手机号已被占用 (生效行跨供应商全局唯一,) */
    PHONE_EXISTS("SUP-0012", "该手机号已被其他联系人使用"),

    /** SUP-0013 变更申请不存在 */
    CHANGE_NOT_FOUND("SUP-0013", "变更申请不存在"),

    /** SUP-0014 变更申请已处理 (confirm/reject 只许一次) */
    CHANGE_HANDLED("SUP-0014", "变更申请已处理"),

    /** SUP-0015 变更动作不认识 (confirm/reject 外) */
    CHANGE_ACTION_BAD("SUP-0015", "action 应为 confirm 或 reject"),

    /** SUP-0016 变更申请快照 JSON 不可解析 */
    CHANGE_SNAPSHOT_BAD("SUP-0016", "变更申请快照不可解析"),

    /** SUP-0017 变更申请编号生成冲突 (SR 撞 uk 重掷耗尽; 轮6 ④) */
    CODE_GEN_CONFLICT("SUP-0017", "变更申请编号生成冲突, 请重试"),

    /** SUP-0018 字段格式不满足要求 (乙3 严校验器: 手机号/银行账号/证件号/整数口径/税点五值; 细节由前端简提示分层) */
    FORMAT_BAD("SUP-0018", "字段格式不满足要求"),

    /** SUP-0019 草稿超出体量上限 (丙4 /draft-save: 序列化后超 DRAFT_MAX_BYTES 拒存) */
    DRAFT_TOO_LARGE("SUP-0019", "草稿内容超出体量上限，请删减附件或分次填写"),

    /** SUP-0021 门户登录 (密码已验对): 资料已提交、待商务确认 (商务确认首填单即置启用)。
     *  2026-11-12 起「待完善且无单」不再挡登录 (放行续填), 曾用的 SUP-0020 随之退役删码 */
    LOGIN_REVIEW_PENDING("SUP-0021", "资料已提交，正在等待商务确认，确认后即可登录"),

    /** SUP-0022 门户登录 (密码已验对): 档案停用或门户账号停用 */
    LOGIN_DISABLED("SUP-0022", "账号已停用，请联系对接商务"),

    /** SUP-0023 框架协议号已被其他供应商使用 (生效档跨供应商唯一, 空/逻辑删不占位) */
    AGREEMENT_NO_EXISTS("SUP-0023", "框架协议号已被其他供应商使用"),

    /** SUP-0024 框架协议签署日期不能晚于今天 */
    AGREEMENT_SIGNED_FUTURE("SUP-0024", "框架协议签署日期不能晚于今天"),

    /** SUP-0025 变更确认含金额字段变更但操作人无金额权限 (静默保旧值会造成账实不一致, 拒整单转商务) */
    MONEY_CHANGE_FORBIDDEN("SUP-0025", "变更单含金额字段变更（{}），当前账号无金额权限，请转交商务确认"),

    /** SUP-0026 供应商有在途删除申请: 主档+子表全部写操作锁 (V327 主数据删除) */
    DELETE_PENDING("SUP-0026", "该供应商有在途删除申请，暂不可操作"),

    /** SUP-0027 供应商删除前置状态: 须先停用 (V327) */
    DELETE_STATUS("SUP-0027", "供应商须先停用才能申请删除"),

    /** SUP-0028 供应商存在未完结业务引用不能删除 ({} = 类别/条数/示例编号) */
    DELETE_REFERENCED("SUP-0028", "供应商存在未完结业务引用，不能删除：{}"),

    /** SUP-0029 删除原因为必填 (V327) */
    DELETE_REASON_REQUIRED("SUP-0029", "删除原因为必填"),

    /** SUP-0030 删除原因超长 (列宽 500) */
    DELETE_REASON_TOO_LONG("SUP-0030", "删除原因最长 {} 字"),

    /** SUP-0031 供应商存在审批中/已结算未成单申请或未付清结算单, 禁止停用 ({} = 类别/条数/示例单号) */
    DISABLE_REFERENCED("SUP-0031", "供应商存在未完结结算，不能停用：{}"),

    /** SUP-0032 供应商收款账户已被未付清在用结算单绑定, 禁止修改或删除 ({} = 结算单号) */
    BANK_ACCOUNT_BOUND("SUP-0032", "该收款账户已被未付清结算单绑定，不能修改或删除：{}"),

    /** SUP-0033 至少保留 1 个收款账户 */
    ACCOUNT_MIN_ONE("SUP-0033", "至少需要保留 1 个收款账户"),

    /** SUP-0034 收款账户数量超限 ({} = 上限) */
    ACCOUNT_MAX_LIMIT("SUP-0034", "每家供应商最多维护 {} 个收款账户"),

    /** SUP-0035 同供应商内收款账号重复 */
    ACCOUNT_DUP_NO("SUP-0035", "收款人账号 {} 在本供应商下已存在，请勿重复添加"),

    /** SUP-0036 默认账户数量不等于 1 */
    ACCOUNT_DEFAULT_INVALID("SUP-0036", "请有且仅指定 1 个默认收款账户"),

    AGREEMENT_PORTAL_ONLY("SUP-0037", "框架协议请由供应商在门户提交变更申请"),
    AGREEMENT_MAX_LIMIT("SUP-0038", "每家供应商最多维护 {} 份框架协议"),
    AGREEMENT_FIELDS_INVALID("SUP-0039", "框架协议号和签署日期须齐全，编号最长 64 字，备注最长 200 字"),
    AGREEMENT_DEFAULT_INVALID("SUP-0040", "只能将一份资料齐全的框架协议设为默认"),
    AGREEMENT_BOUND("SUP-0041", "该框架协议已被未付清结算单引用，不能修改编号、签署日期或移除：{}"),
    AGREEMENT_CONFLICT("SUP-0042", "框架协议档案已变化，请驳回工单并由供应商重新提交");

    private final String code;
    private final String message;

    SupplierErrorCode(String code, String message) {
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
