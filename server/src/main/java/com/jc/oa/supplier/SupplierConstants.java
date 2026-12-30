package com.jc.oa.supplier;

import java.util.Set;

/**
 * 供应商域共享常量 (权限点 / diff 键名), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class SupplierConstants {

    /** 权限点: 供应商档案编辑 */
    public static final String EDIT_POINT = "supplier.edit";
    /** 权限点: 供应商自助编辑 */
    public static final String SELF_EDIT_POINT = "supplier.selfEdit";
    /** 权限点: 申请删除供应商 (V327 主数据删除) */
    public static final String DELETE_POINT = "supplier.delete";

    /** 变更 diff 逐键比对键名 (SupplierDiffService) */
    public static final String NAME = "name";
    public static final String CAT = "cat";
    public static final String LEGAL = "legal";
    public static final String REG_ADDR = "regAddr";
    public static final String ADDR_DETAIL = "addrDetail";
    public static final String FOUNDED_AT = "foundedAt";
    public static final String FIRST_COOP = "firstCoop";
    public static final String USCI = "usci";
    public static final String LICENSE_EXP = "licenseExp";
    /** RefMapper @Param 名 (sup_project_ref 反查 sid; 照 SettleConstants.SID 收编) */
    public static final String SID = "sid";
    public static final String CREDIT = "credit";
    public static final String AGREEMENT_NO = "agreementNo";
    public static final String AGREEMENT_SIGNED_ON = "agreementSignedOn";
    public static final String LEGAL_ID_NO = "legalIdNo";
    public static final String LEGAL_ID_EXP = "legalIdExp";
    public static final String ID_TYPE = "idType";
    public static final String ID_NO = "idNo";
    public static final String ID_EXP = "idExp";
    public static final String CREDIT_EXP = "creditExp";

    /** sys_field_data 扩展载体命名空间 (V190 前与 DOMAIN 同值双语义, 现存唯一语义) */
    public static final String EXT_BIZ = "supplier";

    /** 变更 diff 标量键 (既有 16 颗之外的补集; SCALARS 表与 switch case 共用) */
    public static final String TYPE = "type";
    public static final String OVERSEAS = "overseas";
    public static final String SPECIAL = "special";
    public static final String CAPITAL = "capital";
    public static final String LAST_REVENUE = "lastRevenue";
    public static final String REV_SHARE = "revShare";
    public static final String PEOPLE = "people";
    public static final String TAX_RATE = "taxRate";
    /** 金额/比率列 diff 键 (SupplierMoneyGuard.keep 四列同源; 无金额权限确认时应整单拒绝) */
    public static final Set<String> MONEY_FIELD_KEYS = Set.of(CAPITAL, LAST_REVENUE, REV_SHARE, TAX_RATE);
    public static final String AGREEMENT = "agreement";
    public static final String STATUS = "status";

    /** diff 组键 (载体行/嵌套结构名)。LEGAL_ID_FILES 仅存量变更单 fields/payload 历史键, 新单不再产出 */
    public static final String BASES = "bases";
    public static final String LICENSE_FILES = "licenseFiles";
    public static final String LEGAL_ID_FILES = "legalIdFiles";
    public static final String LEGAL_ID_FRONT_FILES = "legalIdFrontFiles";
    public static final String LEGAL_ID_BACK_FILES = "legalIdBackFiles";
    public static final String CREDIT_FILES = "creditFiles";
    public static final String TAX_FILES = "taxFiles";
    public static final String OTHER_FILES = "otherFiles";
    public static final String CONTACTS = "contacts";
    public static final String ACCOUNTS = "accounts";
    public static final String EXTRA_ACCOUNTS = "extraAccounts";

    /** 联系人 diff 子键 (读侧行 map / SupplierContactDiffSupport 五字段表共用) */
    public static final String PHONE = "phone";
    public static final String TITLE = "title";
    public static final String EMAIL = "email";
    public static final String WECHAT = "wechat";
    public static final String ROLE = "role";

    /** 收款账户子字段 (ACCOUNT_KEYS 表 / pValue switch 共用) */
    public static final String BANK = "bank";
    public static final String BANK_NO = "bankNo";
    public static final String ACCT = "acct";
    public static final String HOLDER = "holder";
    public static final String ACCOUNT_DEF = "def";
    public static final String ACCOUNT_REMARK = "remark";
    public static final String ACCOUNT_ID = "id";

    /** 附件 kind 值域 (sup_file_row.kind; rewriteFiles 与读侧归一共用; V61 legalId 拆正/反) */
    public static final String FILE_BASE = "base";
    public static final String FILE_LICENSE = "license";
    public static final String FILE_LEGAL_ID_FRONT = "legalIdFront";
    public static final String FILE_LEGAL_ID_BACK = "legalIdBack";
    public static final String FILE_CREDIT = "credit";
    public static final String FILE_TAX = "tax";
    public static final String FILE_OTHER = "other";

    /** 变更请求编号前缀 (SR + 8 位 base36; ChangeService/PortalService 同口径) */
    public static final String REQ_CODE_PREFIX = "SR";

    /** 变更请求编号撞 uk 重掷上限 (耗尽抛 SUP-0017; 轮6 ④, 原 while(true) 无界) */
    public static final int REQ_CODE_RETRY_MAX = 99;

    /** 变更审批动作值域 (请求体 action) */
    public static final String ACTION_CONFIRM = "confirm";
    public static final String ACTION_REJECT = "reject";

    /** 邀约 token 三态 (invite-info state 值域, 前端契约词) */
    public static final String INVITE_VALID = "valid";
    public static final String INVITE_USED = "used";
    public static final String INVITE_EXPIRED = "expired";

    /** 通知: 收件角色 role_key (seed 口径; 模板 key 单源 MsgConstants.MSG_TYPE_APPROVAL_TODO) */
    public static final String BIZ_DIRECTOR_ROLE = "bdirector";

    /** 唯一约束名 (DuplicateKeyException → 业务码翻译; V* schema 定義) */
    public static final String UK_SUPPLIER_NAME = "uk_sup_supplier_name";
    public static final String UK_SUPPLIER_CREDIT_CODE = "uk_sup_supplier_credit_code";
    public static final String UK_CONTACT_PHONE = "uk_sup_contact_phone";
    public static final String UK_AGREEMENT_NO = "uk_sup_supplier_agreement_no";
    public static final String UK_BANK_ACCOUNT_NO = "uk_sup_bank_account_no";
    public static final String UK_BANK_ACCOUNT_DEFAULT = "uk_sup_bank_account_default";
    public static final String UK_FRAMEWORK_AGREEMENT_NO = "uk_sup_framework_agreement_no";
    public static final String UK_FRAMEWORK_AGREEMENT_DEFAULT = "uk_sup_framework_agreement_default";
    /** 载体 tags 键 (seed 数据源, 恒原样透传) */
    public static final String TAGS = "tags";

    /** fields JSONB 元素四键 (SupplierField 序列化形状, 契约 §1 ChangeField) */
    public static final String FIELD_KEY = "k";
    public static final String FIELD_LABEL = "label";
    public static final String FIELD_FROM = "from";
    public static final String FIELD_TO = "to";

    /** 变更申请状态值域 (V31 列注释; 单源, SupplierMapping/ChangeService/Factory 共引) */
    public static final String REQ_PENDING = "待商务确认";
    public static final String REQ_APPLIED = "已生效";
    public static final String REQ_REJECTED = "已驳回";

    /** 档案状态值域中文 (V31 列注释 0 启用 1 停用 2 待供应商完善; Mapping STATE_TEXT 与 diff 预设行共用) */
    public static final String STATUS_ENABLED = "启用";
    public static final String STATUS_DISABLED = "停用";
    public static final String STATUS_SHELL = "待供应商完善";

    /** 档案状态数值值域 (V31 列注释; 与上方中文按序对应, 状态闸具名化 2026-11-01 写法统一刀) */
    public static final int ARCHIVE_STATUS_ENABLED = 0;
    public static final int ARCHIVE_STATUS_DISABLED = 1;
    public static final int ARCHIVE_STATUS_PENDING = 2;

    /** 联系人角色值域中文 (V9 列注释; Mapping ROLE_TEXT/roleValue 共用) */
    public static final String ROLE_PRIMARY = "主对接人";
    public static final String ROLE_BACKUP = "备用对接人";
    public static final String ROLE_NORMAL = "普通";

    /** 团队类型值域中文 (1 企业 2 个人; typeText/typeValue/Apply 校验共用) */
    public static final String TYPE_COMPANY = "企业";
    public static final String TYPE_PERSONAL = "个人";
    /** 团队类型数值值域 (与上方 TYPE_* 中文按序对应; V9:18 列注释 1 企业 2 个人 + ck_sup_supplier_team_type) */
    public static final int TEAM_TYPE_COMPANY = 1;
    public static final int TEAM_TYPE_PERSONAL = 2;

    /** diff 空档渲染词 (附件组空 = 无) */
    public static final String TEXT_NONE = "无";

    /** 联系人逐字段 diff (EP1 2026-10-16: phone 对位; label/值 模板与五字段中文) */
    public static final String SEP_MIDDOT = " · ";
    public static final String CONTACT_LABEL_FMT = "联系人 · %s";
    public static final String CONTACT_FIELD_LABEL_FMT = "联系人 · %s · %s";
    public static final String CONTACT_WHO_FMT = "%s %s";
    public static final String CONTACT_FIELD_NAME = "姓名";
    public static final String CONTACT_FIELD_TITLE = "职务";
    public static final String CONTACT_FIELD_EMAIL = "邮箱";
    public static final String CONTACT_FIELD_WECHAT = "微信";
    public static final String CONTACT_FIELD_ROLE = "角色";

    /** diff 字段标签 (照 mock 侦察清单逐字; SCALARS/ACCOUNT_KEYS/附件组表共用)。
     *  2026-10-30 并轨: 证件三件套统一冠「法人」, 与 web FIELD_LABELS 逐字一致 (两轨同一字符串);
     *  存量变更单 fields 自带旧 label, 历史展示不受改名影响。 */
    public static final String LABEL_NAME = "供应商名称";
    public static final String LABEL_TYPE = "团队类型";
    public static final String LABEL_CAT = "团队分类";
    public static final String LABEL_OVERSEAS = "海外团队";
    public static final String LABEL_LEGAL = "法人姓名";
    public static final String LABEL_REG_ADDR = "注册地址";
    public static final String LABEL_ADDR_DETAIL = "详细地址";
    public static final String LABEL_CAPITAL = "注册资金（万）";
    public static final String LABEL_FOUNDED_AT = "成立时间";
    public static final String LABEL_FIRST_COOP = "首次合作时间";
    public static final String LABEL_LAST_REVENUE = "上年度营收";
    public static final String LABEL_REV_SHARE = "近一年合作收入占比";
    public static final String LABEL_PEOPLE = "人数";
    public static final String LABEL_USCI = "统一社会信用代码";
    public static final String LABEL_LICENSE_EXP = "营业执照有效期";
    public static final String LABEL_SPECIAL = "可开专票";
    public static final String LABEL_TAX_RATE = "开票税点";
    public static final String LABEL_AGREEMENT = "签署合作协议";
    public static final String LABEL_CREDIT = "纳税信用级别";
    public static final String LABEL_AGREEMENT_NO = "框架协议号";
    public static final String LABEL_AGREEMENT_SIGNED_ON = "框架协议签署日期";
    public static final String LABEL_LEGAL_ID_NO = "法人证件号码";
    public static final String LABEL_LEGAL_ID_EXP = "法人证件有效期";
    public static final String LABEL_ID_TYPE = "法人证件类型";
    public static final String LABEL_ID_NO = "法人证件号码";
    public static final String LABEL_ID_EXP = "法人证件有效期";
    public static final String LABEL_CREDIT_EXP = "信用报告到期日";
    public static final String LABEL_BANK = "收款账户 · 收款银行";
    public static final String LABEL_BANK_NO = "收款账户 · 银行行号";
    public static final String LABEL_ACCT = "收款账户 · 收款人账号";
    public static final String LABEL_HOLDER = "收款账户 · 开户名";
    public static final String ACCOUNT_LABEL_FMT = "收款账户 · %s";
    public static final String ACCOUNT_FIELD_LABEL_FMT = "收款账户 · %s · %s";
    public static final String ACCOUNT_FIELD_BANK = "收款银行";
    public static final String ACCOUNT_FIELD_BANK_NO = "银行行号";
    public static final String ACCOUNT_FIELD_ACCT = "收款人账号";
    public static final String ACCOUNT_FIELD_HOLDER = "开户名";
    public static final String ACCOUNT_FIELD_REMARK = "备注";
    public static final String ACCOUNT_FIELD_DEFAULT = "默认账户";
    public static final String ACCOUNT_TAG_DEFAULT = "默认";
    public static final int ACCOUNT_MAX_COUNT = 20;
    public static final int ACCOUNT_REMARK_MAX_LEN = 200;
    public static final String LABEL_BASE = "基地展示（附件）";
    public static final String LABEL_LICENSE = "营业执照（附件）";
    public static final String LABEL_LEGAL_ID = "法人身份证（附件）";
    public static final String LABEL_LEGAL_ID_FRONT = "法人身份证正面（附件）";
    public static final String LABEL_LEGAL_ID_BACK = "法人身份证反面（附件）";
    public static final String LABEL_CREDIT_FILE = "信用报告（附件）";
    public static final String LABEL_TAX = "完税凭证（附件）";
    public static final String LABEL_OTHER = "其他证件（附件）";
    public static final String LABEL_STATUS = "状态";

    /** 通知项目段拼装 (projects 变量值; 标题/正文文案已收编进 sys_msg_template V190) */
    public static final String NOTIFY_PROJECTS_MORE_FMT = "%s 等 %d 个项目";
    public static final String NOTIFY_NO_PROJECT =
            "该供应商还没挂在任何项目上（新邀约待完善），到供应商管理确认资料即可";

    /** 留痕动作词与结果模板 (sup_supplier_log / sup_change_req_log; format 走 String.format) */
    public static final String LOG_CREATE = "创建";
    public static final String LOG_INVITE_TO_FMT = "邀约建号(%s)";
    public static final String LOG_REINVITE = "重发邀请";
    public static final String LOG_REINVITE_TO = "作废旧链接，生成一次性 token 新链接";
    public static final String LOG_APPLY = "信息变更申请";
    public static final String LOG_CONFIRM_TO_FMT = "商务确认生效，%d 个字段";
    public static final String LOG_REJECT = "变更申请";
    /** 删除留痕动作词 (V327 主数据删除: from=删除前状态, to=删除原因) */
    public static final String LOG_DELETE = "删除";
    public static final String LOG_REJECT_TO_FMT = "已驳回 (%s) · 原因：%s";

    /** 技术告警文案 (log.warn 占位 {} 走 SLF4J 原生) */
    public static final String WARN_NO_BIZ_DIRECTOR = "[supplier-change] 无启用的商务总监账号(role_key={}), 变更单 {} 未发通知";
    public static final String WARN_NO_PORTAL = "[supplier-change] 无启用的门户账号({}), 审批结果 {} 未发通知";
    public static final String WARN_PORTAL_LOCKED = "门户账号连续失败 {} 次已锁定 {}min userId={}";

    /** 档案编号与门户账号前缀及格式 (S-00xx / s00xx; D-sup 跨域口径在案) */
    public static final String SUP_CODE_PREFIX = "S-";
    public static final String PORTAL_PREFIX = "s";
    public static final String FMT_CODE4 = "%04d";
    /** 顿号分隔 (附件名串) 与账户组键点分 */
    public static final String SEP_DUNHAO = "、";
    public static final String SEP_DOT_PLAIN = ".";
    /** 收款账户字段键模板 (accounts.bank 等; 首条账户 diff 行键用) */
    public static final String ACCOUNT_FIELD_TPL = ACCOUNTS + SEP_DOT_PLAIN + "%s";
    /** 百分号渲染 */
    public static final String PCT_SIGN = "%";
    /** 邀约链接路径段 */
    public static final String PATH_INVITE = "/invite/";
    /** uk 约束名提取正则 (DuplicateKeyException 消息解析) */
    public static final String RE_UK_CONSTRAINT = "constraint \"([a-z0-9_]+)\"";

    /** 乙3 格式校验器 (SupplierFormatGuard) 的正则 / 值域 —— 与前端 isMobilePhone、validateDraft 同一口径 */
    public static final String RE_PHONE = "(\\+?86)?1[3-9]\\d{9}";
    public static final String RE_EMAIL = "[^\\s@]+@[^\\s@]+\\.[^\\s@]+";
    public static final String RE_USCC = "[0-9A-HJ-NPQRTUWXY]{18}";
    public static final String RE_DIGITS = "\\d+";
    public static final String RE_ANY_SPACE = "\\s";
    /** 手机号归一时剥掉的字符: 空白与连字符 (全角空格在 \\s 外, 单列) */
    public static final String RE_PHONE_STRIP = "[\\s　-]";
    public static final String ID_TYPE_IDENTITY = "身份证";
    public static final Set<Integer> VAT_RATES = Set.of(13, 9, 6, 3, 1);
    public static final int ACCT_MIN_LEN = 9;
    public static final int ACCT_MAX_LEN = 25;
    public static final int BANK_NO_LEN = 12;
    public static final int ID_NO_LEN = 18;
    /** 18 位身份证加权因子与校验码表 (GB 11643; sum%11 查表) */
    public static final int[] ID_WEIGHTS = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    public static final char[] ID_CHECK_CODES = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
    public static final int ID_CHECK_MOD = 11;

    /** 草稿体量上限 (丙4 /draft-save: 序列化 JSON 字节数; 256KB) */
    public static final int DRAFT_MAX_BYTES = 256 * 1024;
    /** token hex 格式 */
    public static final String FMT_HEX2 = "%02x";

    /** base36 字符表 (变更单号尾段; 门户跳转路径段已收编进 sys_msg_route V190) */
    public static final String BASE36 = "0123456789abcdefghijklmnopqrstuvwxyz";

    /** Mapper @Param 名 (注解值须编译期常量, 统一收口免门禁逐处豁免) */
    public static final String PARAM_ACCOUNT = "account";
    public static final String PARAM_SID = "sid";

    /** mapper @Param 名 (supplierId) */
    public static final String PARAM_SUPPLIER_ID = "supplierId";

    private SupplierConstants() {
    }
}
