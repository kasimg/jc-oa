package com.jc.oa.project;

import java.util.List;

/**
 * 项目域共享常量 (权限点 / 范围键), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class ProjectConstants {

    /** 权限点: 项目参与方 */
    public static final String PARTY_POINT = "project.party";
    /** 权限点: 项目定价 */
    public static final String PRICE_POINT = "project.price";
    /** 权限点: 项目新建 */
    public static final String CREATE_POINT = "project.create";
    /** 权限点: 阶段推进 */
    public static final String STAGES_POINT = "project.stages";
    /** 权限点: 项目日报 */
    public static final String DAILY_POINT = "project.daily";
    /** 权限点: 申请删除项目 (V327 主数据删除) */
    public static final String DELETE_POINT = "project.delete";

    /** 项目页签值域 (GET /api/projectTabs?tab=; 数据域页签权限 2026-12-17, 顺序固定) */
    public static final String TAB_PM = "pm";
    public static final String TAB_BIZ = "biz";
    public static final String TAB_MEMBER = "member";
    public static final String TAB_ASSISTANT = "assistant";
    public static final String TAB_ALL = "all";
    /** 项目页签全集 (值域闸 PRJ-0066) */
    public static final List<String> TABS = List.of(TAB_PM, TAB_BIZ, TAB_MEMBER, TAB_ASSISTANT, TAB_ALL);
    /** 项目页签权限点模板 (can 形, 库内/db 点位 act:project.tab.<签>; 服务内判点, 无点 PRJ-0067) */
    public static final String FMT_TAB_POINT = "project.tab.%s";

    /** 权限点: 项目状态机五点 (status.*) + 逆流转点 (已收款→执行中, 2026-12-18) */
    public static final String STATUS_EXEC = "status.exec";
    public static final String STATUS_ACCEPT = "status.accept";
    public static final String STATUS_RECON = "status.recon";
    public static final String STATUS_INVOICE = "status.invoice";
    public static final String STATUS_PAID = "status.paid";
    public static final String STATUS_RECYCLE = "status.recycle";

    public static final String FROM = "from";
    public static final String TO = "to";

    /** project 域域名标识 (历史聚合 contributor 期登记, 仅排障语义) */
    public static final String DOMAIN = "project";

    /** 日报 qty JSONB 键 ({quality, remark, items[{type,unit,stage?,qty}]}; stage 2026-10-29 刀加,
     *  可选键 —— 老数据无此键, 读侧原样透传天然兼容) */
    public static final String TYPE = "type";
    public static final String UNIT = "unit";
    public static final String STAGE = "stage";
    public static final String QTY = "qty";
    public static final String QUALITY = "quality";
    public static final String REMARK = "remark";
    public static final String ITEMS = "items";

    /** 日报汇总单轨 (2026-10-18 定案): sup 哨兵, 与前端 biz/daily.ts DAILY_ALL 跨端字面一致
     * (读侧 supplier_id IS NULL 输出, 前端零改闭环) */
    public static final String DAILY_ALL = "__ALL__";
    /** 留痕 detail 供应商名位 (汇总单轨): 无旧行=「汇总填写」/ 同天覆盖=「修改日报」
     * (照 mock 轨 act 区分先例; 枚举 DAILY 不动, detail 名位区分) */
    public static final String DAILY_SUMMARY_NAME = "汇总填写";
    public static final String DAILY_MODIFY_NAME = "修改日报";

    /** 阶段区间行键 (ap/ar 人工比与阶段月比; from/to 同族) */
    public static final String AP = "ap";
    public static final String AR = "ar";
    public static final String NOTE = "note";

    /** 预建项目临时编号前缀 (project-{day}-{n}; 冲突 n 递增) */
    public static final String CODE_PREFIX = "project-";

    /** 项目状态值域中文 (V10 列注释 ↔ PROJ_FLOW+TERMINATED; 跨域窗口 ProjectCrossWriteService 推进留痕经 ProjectMapping.stateText 共引) */
    public static final String PRJ_TRIAL = "试标中";
    public static final String PRJ_RUNNING = "执行中";
    public static final String PRJ_ACCEPTED = "已验收";
    public static final String PRJ_RECONCILED = "已对账";
    public static final String PRJ_INVOICED = "已开票";
    public static final String PRJ_PAID = "已收款";
    public static final String PRJ_TERMINATED = "已终止";

    /** mapper @Param 参数名 (#{} 引用同名) */
    public static final String ID = "id";
    public static final String PID = "pid";
    public static final String STAGE_ID = "stageId";
    public static final String DATE = "date";

    /** 留痕动作词与结果模板 (%s/%d 走 String.format; 前端逐字) */
    public static final String LOG_CREATE = "创建";
    public static final String LOG_CREATE_AND_PRICE = "创建并配置计价";
    public static final String LOG_MAINTAIN_PLAIN = "基础信息更新";
    public static final String FMT_TERMINATE_TO = "%s → 已终止（%s）";
    public static final String FMT_URGE_TO = "向 %s 催办待办事项";
    public static final String FMT_PRICING_DETAIL = "计价配置：%d 行 → %d 行（含单价 / 预估量调整）";
    public static final String FMT_PRICING_ITEMS = "%s：%d 条价格条目";
    public static final String FMT_PARTY_REMOVE = "%s：%d 条价格条目（%s）";
    public static final String FMT_DAILY_DETAIL = "%s：%s 日产量 %s";
    public static final String START_RANGE_NOTE = "新增供应商时建立的起始区间";

    /** 人员三组留痕字段标签 */
    public static final String LABEL_CUSTOMER = "客户";
    public static final String LABEL_PM = "项目经理";
    public static final String LABEL_BIZ = "商务负责人";
    public static final String LABEL_ASSISTANT = "项目助理";

    /** 计价行三键字段标签 (前端 NewModal/EditDrawer label 逐字; PRJ-0029 缺失字段文案用) */
    public static final String LABEL_LINE_TYPE = "数据类型";
    public static final String LABEL_LINE_UNIT = "计价单位";
    public static final String LABEL_LINE_STAGE = "项目环节";

    /** 计价行两键的字典码 (sys_dict_data.dict_type; 行 type→dataType / unit→unit, PRJ-0030 值域闸;
     * system 域 DISPLAY_CODES 已含这两码, project 域单源在此) */
    public static final String DICT_TYPE_DATA_TYPE = "dataType";
    /** 验收环节字典 code (客户环节 stages 值域) */
    public static final String DICT_TYPE_ACCEPT_STAGE = "acceptStage";
    public static final String DICT_TYPE_UNIT = "unit";

    /** 商务负责人候选池两句 (前端 checkBizOwners 逐字) */
    public static final String BIZ_POOL_NO_CUST = "请先选择所属客户";
    public static final String BIZ_POOL_EMPTY = "该客户还没配商务负责人，请先到客户管理为该客户指定，再回来保存项目";

    /** 金额留痕空档词 (抓包 @待定) */
    public static final String AMOUNT_PENDING = "待定";

    /** 所属客户锁定后的新建指引与无可见原因时的兜底原因 (ADR 0014; 项目行字段与拒绝文案同源) */
    public static final String CUSTOMER_LOCK_GUIDE =
            "如需为新客户开展业务，请新建项目；原项目继续保留历史工作与单据，供原客户继续结算与开票。";
    public static final String CUSTOMER_LOCK_FALLBACK_REASON = "项目已发生业务";

    /** 换客户将解除的关联单据类别 (ticket 06; 与前端展示词映射) */
    public static final String UNLINK_KIND_CONTRACT = "contract";
    public static final String UNLINK_KIND_INQUIRY = "inquiry";

    /** 供应商编号前缀与编号格式 (Mapping supCode/supId 单源; 与 settle S- 口径 D-sup 在案) */
    public static final String SUP_PREFIX = "S-";
    public static final String SUP_PLAIN = "S";
    public static final String FMT_SUP_CODE = "%04d";
    /** 区间闭端哨兵 (价格区间末端无限远) */
    public static final String RANGE_END = "2099-12-31";

    /** 拼接与渲染模板 (计价键串/状态变更/区间文案/人员变更留痕) */
    public static final String SEP_BAR = "|";
    public static final String SEP_DASH = "-";
    /** 库内逗号串名单分隔符 (prj_customer.biz_owners 投影拆分; 原 customer 域 SEP_COMMA 同值) */
    public static final String SEP_COMMA = ",";
    public static final String SEP_SEMI = "；";
    public static final String FMT_STATE_CHANGE = "%s → %s（%s）";
    public static final String FMT_COMBO = "%s · %s · %s";
    public static final String STAGE_UNSET = "-";
    public static final String FMT_NAME_CHANGE = "%s：%s → %s";
    public static final String FMT_RANGE_TO = "%s · %s ~ %s @%s";
    public static final String FMT_RANGE_REMOVED = "%s · %s ~ %s";
    /** legacy 单一价伪区间 (无 ranges 且 ap 非 null 时前端展示的 1970-01-01 ~ 2099-12-31 全时段档) */
    public static final String RANGE_LEGACY_FROM = "1970-01-01";
    public static final String RANGE_LEGACY_TO = "2099-12-31";
    public static final String FMT_PRICING_ENTRY = "%s：%s @%s";

    /** 技术告警文案 */

    /** 顿号分隔 (名单渲染) */
    public static final String SEP_DUNHAO = "、";

    /** BR-PRO-9 客户别名剥离式 (web/app projNameWarn 的 CITY/GENERIC 逐字照抄, 顺序敏感:
     *  先剥城市前缀再剥通用词; PRJ-0036 闸 ProjectNameCustomerGuard 判定单源在此) */
    public static final String RE_CITY_PREFIX =
            "^(北京|上海|广州|深圳|杭州|成都|西安|南京|武汉|重庆|天津|苏州|无锡|合肥|长沙|郑州|青岛|马鞍山|镇江|毕节)";
    public static final String RE_GENERIC_WORDS =
            "(科技|信息|技术|网络|数据|互联|服务|集团|股份|有限公司|公司|（.*?）|\\(.*?\\))";

    /** BR-PRO-9 建议代号兜底位 (前端 projNameWarn 文案的 {@code hit[0]?.code || "K1"} 同值) */
    public static final String NAME_LEAK_CODE_HINT = "K1";
    /** 字典管理权限点值 (PRJ 配置面复用 system 域 dict 点; 双源校验 ProjectPointParityTest 钉与 SystemConstants.DICT 同值) */
    public static final String DICT_POINT = "dict";
    /** 内置因子稳定标识: 数据类型 (值域字典 dataType) */
    public static final String FACTOR_CODE_DATA_TYPE = "data_type";
    /** 内置因子稳定标识: 计价单位 (值域字典 unit) */
    public static final String FACTOR_CODE_UNIT = "unit";
    /** 迁默认模板名 (类型×单位; 存量迁移一级明细回填用) */
    public static final String DEFAULT_TEMPLATE_NAME = "数据类型×单位";
    /** 嵌套出参/入参键: 三层明细 lines / combos */
    public static final String LINES = "lines";
    public static final String COMBOS = "combos";
    public static final String COMBO_ID = "comboId";
    public static final String CUSTOMER_STAGE = "customerStage";
    public static final String CUSTOMER_STAGE_ID = "customerStageId";
    public static final String CUSTOMER_STAGE_NAME = "customerStageName";
    public static final String CUSTOMER_STAGES = "customerStages";
    public static final String FACTORS = "factors";
    public static final String TEMPLATES = "templates";
    public static final String FACTOR_VALS = "vals";
    public static final String TEMPLATE_ID = "templateId";
    public static final String TEMPLATE_NAME = "templateName";
    public static final String BASE_DONE = "baseDone";
    public static final String DONE_MANUAL = "doneManual";
    public static final String SORT_NO = "sortNo";
    public static final String SEP_COLON = ":";
    /** 组合键: 因子 code:值 */
    public static final String FMT_FACTOR_PAIR = "%s:%s";
    /** 组合键分隔 (归一排序后 join) */
    public static final String SEP_JIA = "+";
    /** 迁移自动建客户环节字典项的名称拼接符 */
    public static final String SEP_PLUS = "+";
    /** 因子标识格式: 字母开头 + 字母数字下划线 */
    public static final String FACTOR_CODE_PREFIX = "f";
    /** 模板因子集不一致提示: 缺失/多余标签 */
    public static final String LABEL_FACTOR_MISSING = "缺：";
    public static final String LABEL_FACTOR_EXTRA = "多：";
    /** 客户环节字典项名称最大长度 */
    public static final int CUSTOMER_STAGE_NAME_MAX = 200;
    public static final String FMT_FACTOR_CODE = "f%d";
    public static final String DICT_TYPE_DICT_TYPE = "dictType";
    public static final String SORT_NO_ASC = "sort_no";
    public static final String SEP_UNDERLINE = "_";
    public static final String FMT_CUSTOMER_STAGE_DEFAULT = "%s";
    public static final String FACTOR_ACTIVE_DEFAULT = "true";

    /** mapper @Param 名 (projectId) */
    public static final String PARAM_PROJECT_ID = "projectId";

    /** 基地启用状态值 (base_info.status = 1) */
    public static final int BASE_STATUS_ENABLED = 1;

    private ProjectConstants() {
    }
}
