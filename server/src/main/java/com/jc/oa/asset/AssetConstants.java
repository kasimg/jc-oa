package com.jc.oa.asset;

/**
 * 资产域共享常量 (权限点 / CSV+JSON 键名 / 状态值域), 收编自散落字面量 (改进文档⑥, 2026-10-11 刀)。
 */
public final class AssetConstants {

    /** asset 域域名标识 (历史聚合 contributor 期登记, 仅排障语义) */
    public static final String DOMAIN = "asset";

    /** 权限点: 资产台账编辑 */
    public static final String EDIT_POINT = "asset.edit";
    /** 权限点: 财务侧资产编辑 */
    public static final String FINANCE_EDIT_POINT = "finance:assetEdit";
    /** 权限点: 受限登记修复 (维修闭环唯一手工入口; 手工流转端点退役后新增, 授权先只 admin) */
    public static final String REPAIR_CLOSE_POINT = "asset.repairClose";
    /** 权限点: 手动分配 (闲置资产领用语义直写入口, 2026-10-22 手工流转「分配」方向正规化复活;
     *  授权先只 admin, 业务角色运行期在权限页手动发放) */
    public static final String ISSUE_POINT = "asset.issue";

    /** CSV 表头列名 / 修补 JSON 键 (导入解析与写入共用) */
    public static final String ID = "id";
    /** mapper @Param 参数名 (#{} 引用同名; AssetItemMapper.countCodeAny) */
    public static final String CODE = "code";
    public static final String NAME = "name";
    public static final String ORG = "org";
    public static final String CAT = "cat";
    public static final String MODEL = "model";
    public static final String SN = "sn";
    public static final String PLACE = "place";
    public static final String NOTE = "note";
    public static final String DEPT = "dept";
    public static final String PROJECT = "project";
    public static final String BUY_ON = "buyOn";
    public static final String LEASE = "lease";
    public static final String LEASE_TO = "leaseTo";
    public static final String USE_TO = "useTo";
    /** 导入表「到期时间」列定位键 (落 leaseTo/useTo 哪列由是否租赁定; 出参无此键) */
    public static final String DUE = "due";
    public static final String PRICE = "price";
    /** 是否易耗品 (AB4, V50 列): TRUE=易耗品, FALSE/null=固定资产 —— 存量一律按否不回填 (V44 lease 同款) */
    public static final String CONSUMABLE = "consumable";
    /** 是否公共 (V330 列): 纯性质标记 (空调/会议室电视等公用设施), 与权限无关; FALSE/null=否 —— 存量按否不回填 */
    public static final String IS_PUBLIC = "isPublic";
    /** 导入表「当前持有人」列键 (2026-10-21 起可导入: 非空 ⇒ 同事务补记一条领用日志, who 落此文本;
     *  asset_log.who VARCHAR(100) 列宽超限必须应用层拦 —— 撞 PG 列宽 = apply 整批回滚) */
    public static final String HOLDER = "holder";
    /** 导入表「起提日期」列键 (持有人非空时必填 = 线下首次领用日, 落补记领用日志的 created_at) */
    public static final String FIRST_ON = "firstOn";

    /** asset 三读键与留痕行 id 前缀 (AL + 自增; AssetMapping 共用;
     *  assetWarn 库存预警配置键 AS6 新增, oa-src 同名键; assetRepairs 维修记录键 AB2 新增, V50 表) */
    public static final String KEY_ASSET_ITEMS = "assetItems";
    public static final String KEY_ASSET_LOGS = "assetLogs";
    public static final String KEY_ASSET_WARN = "assetWarn";
    public static final String KEY_ASSET_REPAIRS = "assetRepairs";
    /** 会话人自有资产读键 (GET /api/asset/self, 2026-11-15 员工中心刀2): scope=all 无 mask,
     *  行裁在 service 按会话人姓名现算 holder 过滤 (不吃 scope=mine 行裁链) */
    public static final String KEY_SELF = "assetSelf";
    /** 会话人在本域可见使用部门集读键 (GET /api/asset/dept-scope, 2026-12-17 建档候选过滤):
     *  scope=all 无 mask; 数据 = 可见部门 id 文本集, null=不受限 (全部档/admin); 读侧同源
     *  OrgDataScopeService.visibleDeptIdsOrNull (不新增权限点, readRoles=*) */
    public static final String KEY_DEPT_SCOPE = "assetDeptScope";
    public static final String LOG_ID_PREFIX = "AL";

    /** 维修记录状态两档 (asset_repair.state, V50 ck_asset_repair_state 值域; 完成闭环 = AB2
     *  「修复」流转同事务把 OPEN 置 DONE+done_on; 与资产状态 REPAIRING 同词不同列, 各自单源) */
    public static final String REPAIR_STATE_OPEN = "维修中";
    public static final String REPAIR_STATE_DONE = "已完成";

    /** 类别字典类型名 (CT3 枚举迁移; 键照前端 KEYED_DICTS, 读侧归一唯一事实源;
     *  使用部门 org 自 V325 改引 hros_department, 字典 assetOrg 退役) */
    public static final String DICT_TYPE_CAT = "assetCat";
    /** 字典中文名拼接分隔 (catNames/orgNames 校验句「可选：」段) */
    public static final String SEP_SLASH = " / ";
    /** 预览明细「字段：值」串的分隔与冒号 (前端 importDiffText 同形: 全角冒号 + 分号分隔) */
    public static final String FMT_DETAIL_KV = "：%s";
    public static final String SEP_DETAIL = "；";

    /** 资产状态值域 (AssetMapping 状态映射共用) */
    public static final String IDLE = "闲置";
    public static final String IN_SERVICE = "在用";
    public static final String REPAIRING = "维修中";
    public static final String SCRAPPED = "已报废";
    public static final String LOST = "已丢失";

    /** 是否租赁两值 (oa-src 2792ce9 ①: 空=购买; 导入列只认这两项) */
    public static final String LEASE_BUY = "购买";
    public static final String LEASE_RENT = "租赁";
    /** 是否易耗品两值 (AB4: 导入列只认这两项, 空=否与存量同口径; 交叉维度不进资产总数, 看板只作脚注) */
    public static final String CONSUMABLE_YES = "是";
    public static final String CONSUMABLE_NO = "否";
    /** 是否公共两值词 (V330: 导入只认 是/否/公共; 公共 与 是 同义归一) */
    public static final String PUBLIC_YES = "是";
    public static final String PUBLIC_NO = "否";
    /** 是否公共导入别名: 历史「公共」一词也认 (导出只出 是/否) */
    public static final String PUBLIC_ALIAS = "公共";
    /** CSV 导入列展示名 (ImportParser 错误文案逐字; AS2 折旧下线, 价格列兼容旧「原值」表头;
     *  AS6 保修至列退役, 是否租赁/到期时间两列顶上; AB4 增是否易耗品列) */
    public static final String LABEL_LEASE = "是否租赁";
    public static final String LABEL_DUE = "到期时间";
    /** 到期一格按 lease 落库后 patch 里的两键 (表头无此列, 预览明细人话用; 与 LABEL_DUE 同族) */
    public static final String LABEL_LEASE_TO = "租赁到期";
    public static final String LABEL_USE_TO = "使用到期";
    public static final String LABEL_BUY_ON = "购入日期";
    public static final String LABEL_PRICE = "价格";
    public static final String LABEL_CONSUMABLE = "是否易耗品";
    public static final String LABEL_IS_PUBLIC = "是否公共";
    /** 台账只读列「状态」表头 (只导出不导入; 持有人列 2026-10-21 起可导入, 见 HOLDER) */
    public static final String LABEL_HOLDER = "当前持有人";
    public static final String LABEL_FIRST_ON = "起提日期";
    public static final String LABEL_STATUS = "状态";

    /** xlsx 主表认 sheet 名关键词 (含其一即认主表, 认不出取第一张; AssetSheetUtils 单源) */
    public static final String SHEET_KEYWORD_ASSET = "资产";
    public static final String SHEET_KEYWORD_LEDGER = "台账";

    /** 导出/模板 xlsx 外壳 (AssetSheetUtils.writeLedger 单源): 主表名含「台账」= 导入认主表同判,
     *  选项表名刻意避开两关键词 (防导入误认主表, 写出即隐藏) */
    public static final String SHEET_NAME_LEDGER = "资产台账";
    public static final String SHEET_NAME_OPTIONS = "选项";
    public static final String FMT_DV_FORMULA = "%s!$%s$1:$%s$%d";
    public static final String FILE_NAME_XLSX = "固定资产台账.xlsx";
    public static final String FILE_NAME_TEMPLATE = "资产导入模板.xlsx";
    /** ledger-export template 参数名 + 默认值 (@RequestParam 用, 同 AuditConstants.PAGE_DEFAULT 律) */
    public static final String PARAM_TEMPLATE = "template";
    public static final String TEMPLATE_DEFAULT = "false";

    /** 持有人空态显示 (前端「'' = 在库」注释同口径, 台账 xlsx 落显式值; 词面单源 state-texts.json asset.holder 族) */
    public static final String HOLDER_IN_STOCK = "在库";
    /** 公共设备持有人哨兵 (2026-11-02): asset_log.who 落此文本, 与人名同存同流转 (领用/归还/送修/报废零特判);
     *  读面只在前端按人查看排除; 写入口 (导入 bindHolder / 手动分配) 去空白后等于本值即归一落库 */
    public static final String HOLDER_PUBLIC = "公共";
    /** 使用项目空态显示 (前端「'' = 公共设备」注释同口径; 预览明细与台账导出共用) */
    public static final String PROJECT_SHARED = "公共设备";

    /** 导入文件轨后缀 (parseFile 分发: csv/txt 走文本路径, xlsx/xls 走 easyexcel) */
    public static final String EXT_CSV = ".csv";
    public static final String EXT_TXT = ".txt";
    public static final String EXT_XLSX = ".xlsx";
    public static final String EXT_XLS = ".xls";

    /** CSV 导入校验错误文案 (照前端 parseImportCsv 逐字; %s/%d 走 String.format;
     *  编号人工化: 编号列必读, 缺号/超长/重号三句顶上 —— 重号含软删占号, 命中跳行其余照导) */
    public static final String ERR_NEW_NO_NAME = "新建资产必须有名称";
    public static final String ERR_NEW_CODE_REQUIRED = "新建资产必须填「编号」";
    public static final String FMT_CODE_TOO_LONG = "编号「%s」超过 32 个字符";
    public static final String FMT_CODE_TAKEN = "编号「%s」已经有一件了 —— 已删除的旧档也占号，请换一个";
    public static final String FMT_LEASE_BAD = "是否租赁「%s」只认 购买 / 租赁";
    public static final String FMT_CONSUMABLE_BAD = "是否易耗品「%s」只认 是 / 否";
    public static final String FMT_PUBLIC_BAD = "是否公共「%s」只认 是 / 否 / 公共";
    public static final String ERR_NEW_ORG_REQUIRED = "新建资产必须填「使用部门」";
    public static final String ERR_NEW_CAT_REQUIRED = "新建资产必须填「类别」—— 编号的第二段来自它";
    public static final String FMT_CAT_UNKNOWN = "类别「%s」不在字典里 —— 可选：%s";
    public static final String FMT_ORG_UNKNOWN = "使用部门「%s」不在组织树里 —— 可选：%s";
    public static final String FMT_NOT_DATE = "%s「%s」不是日期，认 2026-10-3 / 2026年10月3日";
    public static final String FMT_NOT_NUM = "%s「%s」不是数字";
    public static final String FMT_NEGATIVE = "%s不能是负数";
    /** 持有人补记行级校验 (2026-10-21): 超列宽拦在应用层 (撞 PG = apply 整批回滚);
     *  填了持有人起提日期必读; 未来日期拦 (线下领用不可能发生在未来, 宁拦不猜) */
    public static final String FMT_HOLDER_TOO_LONG = "当前持有人「%s」超过 100 个字符";
    public static final String ERR_FIRST_ON_REQUIRED = "填了持有人必须填「起提日期」—— 线下第一次领用那一天";
    public static final String FMT_FIRST_ON_FUTURE = "起提日期「%s」晚于今天 —— 线下领用不可能发生在未来";
    /** 文件自相矛盾警示 (只警不拦): 持有人非空但状态列填「闲置」—— 状态列本就不导入,
     *  导入按持有人补记领用, 落库后显示在用 (预览警示桶) */
    public static final String FMT_IDLE_WITH_HOLDER = "状态列填了「%s」与持有人矛盾 —— 导入按持有人补记领用，显示为在用";
    /** 导入补记领用日志的 note (与审批单落账 FMT_APPROVAL_NOTE 区分留痕) */
    public static final String IMPORT_LOG_NOTE = "批量导入补记（线下首次领用）";

    /** CSV 解析正则 (importNum 千分位与「元」剥离) */
    public static final String RE_NUM_STRIP = "[,，\\s元]";

    /** CSV 解析正则 (日期/空白; BOM/换行词已收编 OaConstants.CSV_*) */
    public static final String RE_CSV_DATE = "^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})";
    /** 中文日期全格式 Y年M月D日 (前缀匹配不锚结尾, 「2026年10月3日 14:30」兼容; 缺日/缺年/夹空格不认 —— 宁报错不猜) */
    public static final String RE_CSV_DATE_CN = "^(\\d{4})年(\\d{1,2})月(\\d{1,2})日";
    public static final String RE_WS = "\\s";
    public static final String SEP_DASH = "-";

    /** 编号列宽 (asset_item.code VARCHAR(32); trim 后计长, 人工编号自由格式不设正则) */
    public static final int CODE_MAX = 32;
    /** 持有人列宽 (asset_log.who VARCHAR(100); 导入补记领用行按此拦, trim 后计长) */
    public static final int HOLDER_MAX = 100;

    // ---------- 资产五单字段键 (AB6 起沿 flow 表单快照键, V168 起审批 ext 载荷共用) ----------

    /** 五单 ext 载荷键 (V52/V70 flow 表单快照键原样平移到审批 ext, 监听器与发起侧共用):
     *  asset=资产编号 (一物一码, 下拉或手填); 申请人字段已随 D5 取消代提下线 (V57),
     *  落账 who=发起人快照, applicant 不再是载荷字段 */
    public static final String FIELD_ASSET = "asset";
    public static final String FIELD_USE = "use";
    public static final String FIELD_DUE_ON = "dueOn";
    public static final String FIELD_FAULT = "fault";
    public static final String FIELD_SENT_ON = "sentOn";
    public static final String FIELD_VENDOR = "vendor";
    public static final String FIELD_FEE = "fee";
    public static final String FIELD_REASON = "reason";
    public static final String FIELD_SCRAP_ON = "scrapOn";

    /** 表单日期字段显示名 (AST-0022 拒单句动态段; 租借/维修/报废单各一枚 req 日期) */
    public static final String LABEL_DUE_ON = "预计归还日期";
    public static final String LABEL_SENT_ON = "送修日期";
    public static final String LABEL_SCRAP_ON = "报废日期";

    // ---------- 资产五单迁 approval (V168 刀B; flow 钩子同刀退役, 本段接棒落账) ----------

    /** 审批单落账 operator_name (台账「登记人」列; 历史 flow 钩子落账行词面为「系统（申请单落账）」) */
    public static final String APPROVAL_OPERATOR = "系统（审批单落账）";
    /** 领用/归还单 note 模板「{用途|说明}（审批单 #{formId}）」—— srcInst=formId 另有留痕 */
    public static final String FMT_APPROVAL_NOTE = "%s（审批单 #%s）";
    /** 回写监听器落账完成日志 */
    public static final String LOG_APPROVAL_POSTED = "审批单 #{} 落资产流转: asset={}, kind={}";

    // ---------- 领用明细行回写读键 (刀5 表单改版) ----------

    /** 新形状 ext 顶层明细键 (与 hros.approval 域 ApprovalCtrlConstants.FORM_EXT_KEY_LINES 同字面 ——
     *  跨域 import 纪律禁 asset 域反向依赖 approval 常量类, 同值由 ApprovalAssetIssueLinesFlowTest 钉) */
    public static final String ISSUE_EXT_KEY_LINES = "lines";
    /** 明细快照条目行数组键 (同上, LINES_SNAPSHOT_KEY_ROWS 同字面) */
    public static final String ISSUE_LINES_KEY_ROWS = "rows";

    private AssetConstants() {
    }
}
