package com.jc.oa.common.permission;

/**
 * 权限与脱敏域共享常量 (角色基线 / policy 载体 / Jackson 接线名 / mask 值域), 收编自散落字面量。
 */
public final class PermissionConstants {

    /** 管理员基线 (policy 判定的锚, 本文件单源) */
    public static final String ADMIN = "admin";

    /** 供应商基线 (供应商会话判据 RoleView.supplierSession 的锚, 本文件单源; 与 SysadminConstants.BASES
     *  供应商行 code 同值, BootstrapNarrowerSelfTest 对账) */
    public static final String BASE_SUPPLIER = "supplier";

    /** PM 基线 (数据域页签权限刀: mine 负责人组收窄的唯一锚, 本文件单源; 同 SysadminConstants.BASES pm 行 code) */
    public static final String BASE_PM = "pm";

    /** 财务基线 (客户结算项目显式授权判据的锚, 本文件单源; 同 SysadminConstants.BASES finance 行 code) */
    public static final String BASE_FINANCE = "finance";

    /** 商务基线 (客户结算锁定原因可见性判据的锚, 本文件单源; 同 SysadminConstants.BASES business 行 code) */
    public static final String BASE_BUSINESS = "business";

    /** policy-as-data 落盘位置 (src/main/resources, 本文件单源) */
    public static final String RESOURCE = "permission-policy.json";

    /** 字段级 HIDE 的 Jackson filter id (DTO @JsonFilter 注解值与 FilterProvider 注册共用; 编译期常量可直接进注解) */
    public static final String FILTER_ID = "oaFieldAcl";

    /** 脱敏 BeanSerializerModifier 挂载的 module 名 (JacksonConfig) */
    public static final String MODULE_MASK = "oaFieldMask";

    /** policy readRoles 通配 (人人可读) */
    public static final String ANY_ROLE = "*";

    /** readAcl scope 值域 (PermissionPolicy.SCOPES 词表与 audit 共用; self 仅词表在册, 结构层不可声明) */
    public static final String SCOPE_ALL = "all";
    public static final String SCOPE_MINE = "mine";
    public static final String SCOPE_SERVER_FILTERED = "serverFiltered";
    public static final String SCOPE_SELF = "self";

    /** policy JSON 顶层六键 (PermissionPolicy 装载路径词, permission-policy.json schema;
     * moneyKeys 节 FA2 末刀随 Map 链⑤退役, moneyKeepByBase/customerVisibleBases 两节 FA3 刀 2
     * 与基线默认 seed 同批退) */
    public static final String POLICY_READ_ACL = "readAcl";
    public static final String POLICY_WRITE_ACL = "writeAcl";
    public static final String POLICY_FIELD_ACL = "fieldAcl";
    public static final String POLICY_MONEY_EXEMPT = "moneyExempt";
    public static final String POLICY_PROJECT_SCOPES = "projectScopeKeys";
    public static final String POLICY_WARNINGS = "warnings";

    /** 基线/覆盖层条目键形状 (resolve 查 RoleView 旁挂快照用; seed 行与覆盖行 data 同形) */
    public static final String FIELD_STATE_KEY_TPL = "%s.%s";

    /** 条目键分隔符 (FIELD_STATE_KEY_TPL 的逆操作: 写校验把 {@code <readKey>.<field>} 拆回两段) */
    public static final String FIELD_STATE_KEY_SEP = ".";

    /** 基线/覆盖行 data 内条目集键 (V45 seed / RoleView.fieldStatesOf 解析共用) */
    public static final String FIELD_ACL_FIELDS = "fields";

    /** 生效态来源层标记 (FA4 读端点 source 值, FieldAclRules.resolveTraced 出; 层序同 resolve;
     * money 一格已随 R1 翻案废除, source 值不再含 money) */
    public static final String FIELD_SRC_OVERRIDE = "override";
    public static final String FIELD_SRC_BASELINE = "baseline";
    public static final String FIELD_SRC_REGISTERED = "registered";

    /** 客户行别名提取键 (RowMasker.customerAliases: 真名/简称/编号) */
    public static final String ALIAS_NAME = "name";
    public static final String ALIAS_SHORT = "short";
    public static final String ALIAS_CODE = "code";

    /** 行谓词字段键 (ScopeRules: bootstrap 行字段与人员名单键, p 前缀族 = @Select 投影别名) */
    public static final String KEY_PROJ = "proj";
    public static final String KEY_ID = "id";
    public static final String KEY_SUP = "sup";
    public static final String KEY_PM = "pm";
    public static final String KEY_PARTIES = "parties";
    public static final String KEY_PMS = "pms";
    public static final String KEY_MEMBERS = "members";
    public static final String KEY_ASSISTANTS = "assistants";
    public static final String KEY_PPM = "ppm";
    public static final String KEY_PPMS = "ppms";
    public static final String KEY_PMEMBERS = "pmembers";
    public static final String KEY_PASSISTANTS = "passistants";

    /** policy JSON 解析键 (readAcl/writeAcl/fieldAcl 三表共用) */
    public static final String FIELD_READ_ROLES = "readRoles";
    public static final String FIELD_DENY_BASES = "denyBases";
    public static final String FIELD_SCOPE = "scope";
    public static final String FIELD_MASK = "mask";
    public static final String FIELD_POINTS = "points";
    public static final String FIELD_BASES = "bases";
    public static final String FIELD_HIDE = "hide";
    /** fieldAcl 第三态栏: 显式登记可见 (与「未登记」两回事, 设计稿 §2.1) */
    public static final String FIELD_VISIBLE = "visible";
    /** fieldAcl 第四栏: 字段 → 二级分类 (FieldAclCategoryConstants 值域; 缺 = 未分类, B1b §七 Q-3) */
    public static final String FIELD_CATEGORIES = "categories";
    /** readRoles 通配 (人人可读) */
    public static final String WILDCARD = "*";

    /** writeAcl 键的路径段分隔与 {var} 模板段括号 (WriteAclRules 逐段匹配用) */
    public static final String PATH_SEP = "/";
    public static final String PATH_VAR_OPEN = "{";
    public static final String PATH_VAR_CLOSE = "}";

    private PermissionConstants() {
    }
}
