package com.jc.oa.project;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 项目域错误码 (PRJ-xxxx), 语义照契约 §2 逐字。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达。
 */
public enum ProjectErrorCode implements ErrorCode {

    /** PRJ-0001 项目不存在或已删除 */
    NOT_FOUND("PRJ-0001", "项目不存在或已删除"),

    /** PRJ-0002 状态不能推进 (已收款/已终止: 终态或链外) */
    NOT_ADVANCEABLE("PRJ-0002", "状态不能推进"),

    /** PRJ-0003 终止必须填原因 */
    TERMINATE_REASON_REQUIRED("PRJ-0003", "终止必须填原因"),

    /** PRJ-0006 开始时间格式错 (仅起始日期列) */
    START_DATE_FMT("PRJ-0006", "开始时间格式应为 yyyy-MM-dd"),

    /** PRJ-0007 供应商编号无法识别 (定价候选反查; 带原值) */
    SUP_CODE_BAD("PRJ-0007", "供应商编号无法识别: {}"),

    /** PRJ-0008 价格区间序号无效 (不在 1..n) */
    PRICE_INDEX_BAD("PRJ-0008", "价格区间序号无效"),

    /** PRJ-0009 计价条目不存在 (按序号定位不到) */
    PRICING_NOT_FOUND("PRJ-0009", "计价条目不存在"),

    /** PRJ-0010 区间起止日期无效 (空/倒挂) */
    RANGE_DATE_BAD("PRJ-0010", "区间起止日期无效"),

    /** PRJ-0011 价格区间与既有区间重叠 (带既有区间两端) */
    RANGE_OVERLAP("PRJ-0011", "价格区间与 {} ~ {} 重叠"),

    /** PRJ-0012 日报日期晚于今天 */
    DAILY_FUTURE("PRJ-0012", "日报日期不能晚于今天"),

    /** PRJ-0014 该供应商已在本项目 (甲乙方名单重复) */
    PARTY_IN_PROJECT("PRJ-0014", "该供应商已在本项目"),

    /** PRJ-0015 计价条目组合重复 (带组合键) */
    PRICING_KEY_DUP("PRJ-0015", "计价条目组合重复: {}"),

    /** PRJ-0016 项目负责人必填 (必填强校验, 前端同文案) */
    PM_REQUIRED("PRJ-0016", "项目负责人必填，至少选一位"),

    /** PRJ-0017 商务负责人必填 */
    BIZ_OWNER_REQUIRED("PRJ-0017", "商务负责人必填，至少选一位"),

    /** PRJ-0018 商务池无源 (客户没选 / 该客户还没配商务负责人, {} = 指路尾缀) */
    BIZ_POOL_UNAVAILABLE("PRJ-0018", "商务负责人只能从所属客户的商务负责人里选 —— {}"),

    /** PRJ-0019 商务负责人名单外 ({} = 名单外账号) */
    BIZ_OWNER_NOT_IN_POOL("PRJ-0019", "商务负责人只能从所属客户的商务负责人里选（{} 不在候选名单里）"),

    /** PRJ-0020 项目助理名单外 ({} = 名单外账号) */
    ASSISTANT_NOT_IN_POOL("PRJ-0020", "项目助理只能从「项目助理」角色的启用账号里选（{} 不在候选名单里）"),

    /** PRJ-0021 项目编号并发撞号 (nextCode 查重与落库间的窗口撞 uk_prj_project_code, 含软删行占号) */
    CODE_DUP("PRJ-0021", "项目编号生成冲突，请重试"),

    /**
     * PRJ-0022 同客户项目名撞名 (UI4, oa-src d31c5b6: {} = 项目名 / 既有项目编号, 拦下让人改名)。
     * 预检唯一出口 ProjectNameGuard.requireNameFree 带参拼句; 并发窗兜底另见 {@link #NAME_DUP_RACE}
     * (一码一文案, 预检带参与并发自足装不进同一码, DUP_UKS 惯例见 SettleErrorCode)。
     */
    NAME_DUP("PRJ-0022", "同客户下已存在同名项目「{}」（{}），请改名后保存"),

    /** PRJ-0037 同客户撞名并发窗兜底 (应用层查重放行后落库撞 uk_prj_project_customer_name, V224
     *  库层唯一; 与 PRJ-0022 同判据不同出口 —— DupKeyGuard 翻译无参, message 须自足防 {} 露出) */
    NAME_DUP_RACE("PRJ-0037", "同客户下已存在同名项目，请改名后保存"),

    /** PRJ-0023 状态推进逐边细闸不中 ({} = 目标状态名; 边粒度点 act:status.* 未持有) */
    EDGE_FORBIDDEN("PRJ-0023", "推进到「{}」需要对应状态权限"),

    /** PRJ-0033 项目未配置计价 (自身行 = prj_pricing 无 supplier_id 行; 项目域三写口闸;
     * 并 kasimg/计价拦截 2026-10-18 让号: 分支原占 PRJ-0023, 与按钮权限 D1 EDGE_FORBIDDEN 撞, 0033 两侧空闲) */
    PRICING_NOT_CONFIGURED("PRJ-0033", "项目尚未配置计价，请先到项目详情 → 编辑 → 计价配置 补录，再进行本操作"),

    /** PRJ-0024 计价组合不在自身行 ({} = 越界组合键 type|unit|stage) */
    PRICING_COMBO_OUTSIDE("PRJ-0024", "计价条目组合不在项目自身计价行内: {}"),

    /** PRJ-0025 供应商不在本项目 (pricing-save 前置闸; PRJ-0014 的反向语义) */
    SUP_NOT_IN_PROJECT("PRJ-0025", "该供应商不在本项目，请先新增供应商"),

    /** PRJ-0026 未勾选验收环节就带计价行 (环节闸: 环节是计价配置的必要条件) */
    STAGES_REQUIRED("PRJ-0026", "请先勾选验收环节，再添加计价配置"),

    /** PRJ-0027 计价行 stage 为空或不在项目验收环节中 ({} = 越界 stage 值, 空值原样呈现照 PRJ-0024 组合键先例;
     * 完整性闸 PRJ-0029 上线后 stage 空串先被 0029 拦下, 本码实际仅剩越界场景, 文案逐字不动) */
    STAGE_OUTSIDE("PRJ-0027", "计价配置的验收环节「{}」为空或不在项目验收环节中，请先勾选该环节或调整计价配置"),

    /** PRJ-0028 被自身计价行引用的环节被移除 ({} = 被引用的环节值; 文案带三步替代指引) */
    STAGE_IN_USE("PRJ-0028", "验收环节「{}」已被计价配置引用，不能移除。如需调整：先新增对应新环节的计价配置，删除引用该环节的旧计价配置后，再移除该环节"),

    /** PRJ-0029 计价行三键未填全 (完整性闸先于环节闸; {} = 行号 / 缺失字段中文名顿号连接, 报第一个不完整行;
     * 字段中文名照前端 label 逐字: 数据类型/计价单位/项目环节; stage 空串由此接管, 0027 仅剩越界场景) */
    PRICING_LINE_INCOMPLETE("PRJ-0029", "第 {} 行计价配置未填写完整：{}，请完善或删除该行"),

    /** PRJ-0030 计价行 type/unit 不在字典值域 ({} = 行号 / 字段中文名 LABEL_LINE_* / 原值; 完整性闸之后
     * 环节闸之前; stage 不走此闸 —— 项目环节值域由环节闸 0027 管; 字典值集空放行 = 系统未初始化不拦) */
    PRICING_LINE_VALUE_NOT_IN_DICT("PRJ-0030", "第 {} 行计价配置的{}「{}」不在可选值中，请重新选择"),

    /** PRJ-0031 供应商档案不存在 (party-add 存在性闸; {} = 档案编号 S-xxxx) */
    SUP_PROFILE_MISSING("PRJ-0031", "供应商「{}」档案不存在"),

    /** PRJ-0032 供应商档案非启用 (party-add 状态闸: 仅启用可入项目, {} = 档案名 / 状态中文照
     * SupplierMapping 中文映射; 待完善 (2)/停用 (1) 都拒) */
    SUP_NOT_ENABLED("PRJ-0032", "供应商「{}」{}，需完善信息并通过确认后再添加为项目供应商"),

    /** PRJ-0034 供应商材料已过期 (party-add 材料闸, 必填与展示统一 B3 定案 5: 判定单源
     *  SupplierMapping.materialExpired 与前端 materialRows 同口径 —— 任一材料源过期即拒;
     *  {} = 档案名; soon/未维护不拦) */
    SUP_MATERIAL_EXPIRED("PRJ-0034", "供应商「{}」材料已过期，更新材料后再添加为项目供应商"),

    /** PRJ-0035 日报合格率越界 (0~100; 空 = 未填放行) */
    DAILY_QUALITY_RANGE("PRJ-0035", "合格率要在 0~100 之间"),

    /** PRJ-0036 项目名泄露客户信息 (BR-PRO-9 升级硬闸 2026-10-29: {} = 命中客户显示名集 / 建议代号;
     *  文案与前端 projNameWarn 逐字同源, 编辑时名字一字未改不进本闸) */
    NAME_LEAK("PRJ-0036", "项目名里出现了客户信息「{}」。项目名应改用客户代号（如 {}-语音标注一期）。"),

    /** PRJ-0068 日报删除未勾选日期 (daily-del dates 空表; 撞号归号: 原 PRJ-0037 与同客户撞名并发兜底共用) */
    DAILY_DEL_EMPTY("PRJ-0068", "要删除的日报日期为必填"),

    /** PRJ-0038 日报条目单位 ⊆ 项目计价单位集 (2026-11-01 小刀: app 侧已按项目计价收窄选项,
     *  server 端对齐拦直调; {} = 首个越界单位; 单位空双向放行) */
    DAILY_UNIT_OUTSIDE("PRJ-0038", "日报单位「{}」不在项目计价内"),

    /** PRJ-0039 对接人不在该客户的对接人名单内 */
    CONTACTS_OUTSIDE("PRJ-0039", "对接人不在该客户的对接人名单内"),

    /** PRJ-0040 客户环节必选 (项目单选客户环节, 空拒) */
    CUSTOMER_STAGE_REQUIRED("PRJ-0040", "请先选择客户环节"),

    /** PRJ-0041 客户环节不存在 ({} = 传入的客户环节 id) */
    CUSTOMER_STAGE_MISSING("PRJ-0041", "客户环节不存在: {}"),

    /** PRJ-0042 客户环节已被项目引用 (结构锁: 禁删 / 禁改执行环节集合; {} = 客户环节名) */
    CUSTOMER_STAGE_IN_USE("PRJ-0042", "客户环节「{}」已被项目引用，不能删除或修改执行环节集合"),

    /** PRJ-0043 同一级明细下组合重复 ({} = 归一排序后的因子值元组 {factorCode:value}) */
    COMBO_DUP("PRJ-0043", "同一执行环节下组合重复: {}"),

    /** PRJ-0044 计价配置结构锁 (客户结算引用 / 有完成量 / 审批中或已结算申请 / 基地任务 / 已挂载供应商) */
    COMBO_LOCKED("PRJ-0044", "该计价配置不能变更：{}"),

    /** PRJ-0045 一级明细已下挂组合行 (结构锁: 禁换模板 / 禁删行) */
    LINE_LOCKED("PRJ-0045", "该执行环节行已有组合行，不能更换模板或删除"),

    /** PRJ-0046 组合行因子集与模板不一致 ({} = 模板名 / 缺失或多余因子 code 顿号连接) */
    COMBO_TEMPLATE_MISMATCH("PRJ-0046", "组合行的因子与模板「{}」不一致：{}"),

    /** PRJ-0047 一级明细未选组合模板 (有组合行时模板必须选定) */
    LINE_TEMPLATE_REQUIRED("PRJ-0047", "第 {} 个执行环节行未选择组合模板"),

    /** PRJ-0048 因子已被组合模板引用 (锁删; {} = 因子 code) */
    FACTOR_IN_USE("PRJ-0048", "因子「{}」已被组合模板引用，不能删除"),

    /** PRJ-0049 组合模板已被项目引用 (锁删; {} = 模板名) */
    TEMPLATE_IN_USE("PRJ-0049", "组合模板「{}」已被项目引用，不能删除"),

    /** PRJ-0050 模板因子集为空或引用未知因子 ({} = 首个未知因子 code, 空集出空串) */
    TEMPLATE_FACTORS_BAD("PRJ-0050", "组合模板的因子不合法: {}"),

    /** PRJ-0051 因子值域不合法 ({} = 因子文案 / 值; 值域沿字典值集空放行, 同 PRJ-0030 口径) */
    COMBO_VALUE_IN_DICT("PRJ-0051", "因子「{}」的值「{}」不在可选值中，请重新选择"),

    /** PRJ-0052 因子标识重复 ({} = 因子 code) */
    FACTOR_CODE_DUP("PRJ-0052", "因子标识重复: {}"),

    /** PRJ-0053 因子标识不可改 (编辑时改 code = 破既有组合行引用) */
    FACTOR_CODE_LOCKED("PRJ-0053", "因子标识不可修改"),

    /** PRJ-0054 因子值域字典不存在或为空 ({} = dictType) */
    FACTOR_DICT_BAD("PRJ-0054", "因子值域字典不存在或为空: {}"),

    /** PRJ-0055 客户环节执行环节集为空或越域 ({} = 越界 stage, 空集出空串) */
    CUSTOMER_STAGE_STAGES_BAD("PRJ-0055", "客户环节的执行环节不合法: {}"),

    /** PRJ-0056 组合行已结算占用 (结构锁: 删行前必查; {} = 组合行 id) */
    COMBO_SETTLED("PRJ-0056", "组合行已结算，不能删除: {}"),
    /** PRJ-0057 客户环节名称重复 ({} = 名称) */
    CUSTOMER_STAGE_NAME_DUP("PRJ-0057", "客户环节名称已存在: {}"),

    /** PRJ-0058 因子不存在 ({} = 因子 id) */
    FACTOR_MISSING("PRJ-0058", "因子不存在: {}"),

    /** PRJ-0059 组合模板不存在 ({} = 模板 id) */
    TEMPLATE_MISSING("PRJ-0059", "组合模板不存在: {}"),

    /** PRJ-0060 组合模板名称重复 ({} = 模板名) */
    TEMPLATE_NAME_DUP("PRJ-0060", "组合模板名称已存在: {}"),

    /** PRJ-0061 客户环节 id 无法识别 ({} = 原值) */
    CUSTOMER_STAGE_BAD("PRJ-0061", "客户环节无法识别: {}"),

    /** PRJ-0062 项目含自定义计价维度, 旧平铺表单暂不支持编辑 */
    FLAT_FORMAT_UNSUPPORTED("PRJ-0062", "该项目使用了自定义计价维度，旧表单暂不支持编辑"),

    /** PRJ-0063 执行环节已属于另一客户环节 (全局唯一; {} = 冲突执行环节 / {} = 所属客户环节名) */
    CUSTOMER_STAGE_STAGE_DUP("PRJ-0063", "执行环节「{}」已属于客户环节「{}」"),

    /** PRJ-0064 种子因子/默认模板锁改删 */
    SEED_CONFIG_LOCKED("PRJ-0064", "内置因子和默认模板不能删除或修改"),

    /** PRJ-0065 计价行的客户环节不在所选客户环节集合中 ({} = 原值) */
    PRICING_ROW_STAGE_BAD("PRJ-0065", "计价行的客户环节「{}」不在所选客户环节中"),

    /** PRJ-0066 项目页签不合法 (缺 tab 或值域外; 数据域页签权限 2026-12-17) */
    TAB_INVALID("PRJ-0066", "项目页签不合法"),

    /** PRJ-0067 无权查看该页签 (未持对应 act:project.tab.<签> 权限点) */
    TAB_FORBIDDEN("PRJ-0067", "无权查看该页签"),

    /** PRJ-0069 状态逆流转 (已收款→执行中) 原因必填 */
    RECYCLE_REASON_REQUIRED("PRJ-0069", "回到执行中必须填原因"),

    /** PRJ-0070 项目有在途删除申请: 主档+子表全部写操作锁 (V327 主数据删除) */
    DELETE_PENDING("PRJ-0070", "该项目有在途删除申请，暂不可操作"),

    /** PRJ-0071 项目删除前置状态: 须先终止 (V327) */
    DELETE_STATUS("PRJ-0071", "项目须先终止才能申请删除"),

    /** PRJ-0072 项目存在未完结业务引用不能删除 ({} = 类别/条数/示例编号) */
    DELETE_REFERENCED("PRJ-0072", "项目存在未完结业务引用，不能删除：{}"),

    /** PRJ-0073 删除原因为必填 (V327) */
    DELETE_REASON_REQUIRED("PRJ-0073", "删除原因为必填"),

    /** PRJ-0074 删除原因超长 (列宽 500) */
    DELETE_REASON_TOO_LONG("PRJ-0074", "删除原因最长 {} 字"),

    /** PRJ-0075 项目周期倒挂: 开始日期晚于截止日期 (库约束 ck_prj_project_period 服务端同口径) */
    PERIOD_BAD("PRJ-0075", "开始日期不能晚于截止日期"),

    /** PRJ-0076 修改已挂载执行计价明细的计价单位将清空供应商/基地参考价与价格区间, 须显式确认 ({} = 受影响列表) */
    UNIT_PRICE_RESET_CONFIRM("PRJ-0076", "修改计价单位将清空以下供应商/基地已配置的执行参考价与价格区间，请确认后保存：{}"),

    /** PRJ-0077 供应商在该执行计价明细存在未完结结算申请, 禁止取消挂载 */
    SUP_UNMOUNT_LOCKED("PRJ-0077", "供应商「{}」在「{}」存在未完结结算申请（{}），暂不可取消挂载"),

    /** PRJ-0078 修改已有承接单价或执行参考价未填写真实原因 (ADR-0013) */
    PRICE_CHANGE_REASON_REQUIRED("PRJ-0078", "修改已有报价必须填写调价原因"),

    /** PRJ-0079 项目已发生业务, 所属客户永久锁定 (ADR 0014 / ticket 02; {} = 可见原因, 指引同源 ProjectConstants) */
    CUSTOMER_LOCKED("PRJ-0079", "不能更换所属客户：{}。" + ProjectConstants.CUSTOMER_LOCK_GUIDE),

    /** PRJ-0080 目标所属客户不在当前角色可选择的客户目录内 (直调/越权换客户) */
    CUSTOMER_FORBIDDEN("PRJ-0080", "无权选择该所属客户"),

    /** PRJ-0081 移除项目供应商未填写原因 (ADR-0014) */
    PARTY_REMOVE_REASON_REQUIRED("PRJ-0081", "移除供应商原因为必填"),

    /** PRJ-0082 基地不存在、已停用或未开启基地经营核算，不能挂载 */
    BASE_NOT_MOUNTABLE("PRJ-0082", "基地「{}」不存在、已停用或未开启基地经营核算，不能挂载"),

    /** PRJ-0083 同一执行计价明细下基地重复 */
    BASE_MOUNT_DUP("PRJ-0083", "同一执行计价明细下基地重复：{}"),

    /** PRJ-0084 基地执行参考价须为非负数字 */
    BASE_PRICE_BAD("PRJ-0084", "基地执行参考价须为非负数字");

    /** uk 约束名 → 业务码 (DupKeyGuard 撞号翻译; FX4; uk_prj_project_customer_name = V224 库层撞名兜底) */
    public static final Map<String, ErrorCode> DUP_UKS =
            Map.of("uk_prj_project_code", CODE_DUP,
                   "uk_prj_project_customer_name", NAME_DUP_RACE);

    private final String code;
    private final String message;

    ProjectErrorCode(String code, String message) {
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
