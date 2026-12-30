package com.jc.oa.asset;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 资产域错误码 (AST-xxxx, —— /api/asset 四写动作:
 * save(新增/编辑合一) / remove / flow / import; audit 已随 AS5 下线;
 * AST-0020~0022 三码是申请单钩子落账的守卫面 (AB6, 不挂 HTTP 端点, 经审批流冒出)。
 *
 * <p>提示语与本仓前端 {@code src/data/assets.ts} 的护栏文案逐字同源 (两轨同一句人话):
 * 删除拦截与终态领用句照 assetCanDelete / assetCanIssue 拼动态段
 * ({@code BizException(枚举, 拼好的句子)} 覆盖 message); CSV 行级问题不抛错 ——
 * 坏行整行跳过、其余照常 (前端 parseImportCsv 口径), 只有模板本身找不到「名称」列才整单报 AST-0012。</p>
 */
public enum AssetErrorCode implements ErrorCode {

    /** AST-0001 名称留空 */
    NAME_EMPTY("AST-0001", "名称不能为空"),

    /** AST-0002 使用部门 (原「公司」, 2026-11-02 只改词面) 留空 —— 「编号的第一段来自它」尾巴随编号人工化过时, Q9 裁砍 */
    ORG_EMPTY("AST-0002", "新建资产必须填「使用部门」"),

    /** AST-0003 类别留空 (编号第二段来自它) */
    CAT_EMPTY("AST-0003", "新建资产必须填「类别」—— 编号的第二段来自它"),

    /** AST-0004 类别不在字典 (带原值与可选值; catIdOf 归一三认认不出 —— S3 起认行 id(主)/
     *  dict_code/中文名, 数字旧码 dict_value 退役) */
    CAT_BAD("AST-0004", "类别「{}」不在字典里 —— 可选：{}"),

    /** AST-0005 使用部门不在组织树 (带原值与可选部门名; V325 org 改引 hros_department.id 文本,
     *  orgIdOf 部门 id(主)/精确中文名双认认不出; 字典 assetOrg 三认退役, 旧码 ZGS/01 不再认) */
    ORG_BAD("AST-0005", "使用部门「{}」不在组织树里 —— 可选：{}"),

    /** AST-0006 资产不存在 (编号定位不到 live 行) */
    NOT_FOUND("AST-0006", "资产不存在"),

    /** AST-0007 流转类型不认识 (中文 kind 反查不到库值) */
    KIND_BAD("AST-0007", "流转类型不认识"),

    /** AST-0008 当前状态不能登记该动作 (带现状态与动作名; 终态领用走 AST-0013) */
    FLOW_STATE("AST-0008", "当前状态「{}」不能登记「{}」"),

    /** AST-0009 领用/调拨必须落到人 */
    WHO_EMPTY("AST-0009", "领用/调拨必须填接收人"),

    // AST-0010 (已审核档不可删) 已随 AS5 入库审核下线退役, 编号留空洞不重排 (历史兼容)

    /** AST-0011 有流转记录不可删 (带编号与条数, 照前端 assetCanDelete) */
    HAS_LOGS_DELETE("AST-0011", "「{}」有 {} 条流转记录，删掉之后这些记录会指向一件不存在的资产"
            + " —— 报废 / 丢失请登记流转，不要删台账"),

    /** AST-0012 CSV 模板错 (找不到「名称」列; 行级坏行不抛错、整行跳过) */
    CSV_NO_NAME("AST-0012", "没找到「名称」列 —— 请用「导出台账」得到的表格作为模板"),

    /** AST-0030 CSV 模板缺「资产编号」列 (2026-10-21 升级: 编号每行必读, 列缺失逐行报等于慢速失败,
     *  与名称列同闸整表拒; 前端 parseImportCsv 同句) */
    CSV_NO_CODE("AST-0030", "没找到「资产编号」列 —— 请用「导出台账」得到的表格作为模板"),

    /** AST-0027 导入文件类型不支持 (只认 xlsx/xls/csv; 前端 accept 同口径) */
    XLSX_TYPE("AST-0027", "只认 xlsx / xls / csv 文件 —— 请用「导出台账」得到的表格，或把表格另存为这几种格式"),

    /** AST-0028 导入文件读不了 (后缀是 xlsx/xls 但内容不是有效 Excel —— 下载中损坏/改后缀) */
    XLSX_UNREADABLE("AST-0028", "文件读不了 —— 可能不是有效的 Excel 文件，请重新导出或另存后重试"),

    /** AST-0029 台账 xlsx 生成失败 (写侧兜底, 平时 POI 在内存造表不该抛; 抛出=下载 500 文案) */
    LEDGER_EXPORT_FAIL("AST-0029", "台账表格生成失败 —— 请稍后重试"),

    /** AST-0013 终态资产不能领用 (带现状态; 照前端 assetCanIssue 句) */
    ISSUE_TERMINAL("AST-0013", "这件资产已{}，不能再领用"),

    /** AST-0014 资产编号并发撞号 (人工编号预查与落库之间的并发窗口撞 uk_asset_item_code,
     *  DupKeyGuard 兜底翻译; 平时重复由预查 AST-0025 指名拦) */
    CODE_DUP("AST-0014", "资产编号撞号 —— 别人同时录了同一编号，请重试"),

    /** AST-0015 库存预警配置行不合法 (类别留空或最低值为负; AS6) */
    WARN_BAD("AST-0015", "库存预警配置不合法 —— 类别不能留空，最低值要是不小于 0 的整数件数"),

    /** AST-0019 该流转不能带预计归还日期 (仅领用/调拨接受, AB3 租借口径; UI 下拉拦不住的直调兜底) */
    DUE_NOT_ALLOWED("AST-0019", "「{}」流转不能带预计归还日期 —— 只有领用 / 调拨可以"),

    /** AST-0020 申请单落账: 资产不在台账 (编号不存在或已软删; AB6 钩子守卫第一道, 抛出=审批整体回滚) */
    HOOK_NO_ASSET("AST-0020", "资产「{}」不在台账里，本单落不了"),

    /** AST-0021 申请单落账: 状态守卫 (AssetKindEnum.allowedFrom 与手工登记同判据; AB6 钩子) */
    HOOK_STATE("AST-0021", "资产「{}」当前状态「{}」，不能登记「{}」—— 本单落不了账"),

    /** AST-0022 申请单落账: 表单日期字段值不是日期 (launch 只判 req 不判格式, API 直调兜底; AB6 钩子) */
    HOOK_DATE_BAD("AST-0022", "「{}」的值「{}」不是日期，本单落不了"),

    /** AST-0023 编号留空 (编号人工化: 建档必填, 服务端不再发号) */
    CODE_EMPTY("AST-0023", "编号不能为空"),

    /** AST-0024 编号超长 (asset_item.code 列宽 32; trim 后计长) */
    CODE_TOO_LONG("AST-0024", "编号「{}」超过 32 个字符"),

    /** AST-0025 编号已被占用 (trim 后精确匹配区分大小写; 预查含软删行 —— uk_asset_item_code
     *  全表唯一, 软删档照样占号, 删了重录也不腾号) */
    CODE_TAKEN("AST-0025", "编号「{}」已经有一件了 —— 已删除的旧档也占号，请换一个"),

    /** AST-0026 登记修复: 当前状态不是「维修中」 (受限登记修复唯一守卫, 2026-10-20 手工流转收口;
     *  0007~0009/0013/0019 随手工流转端点退役留空洞) */
    REPAIR_CLOSE_STATE("AST-0026", "当前状态「{}」不能登记修复 —— 只有「维修中」的资产能登记"),

    /** AST-0031 手动分配: 当前状态不是「闲置」 (与申请单领用钩子同判据 ISSUE.allowedFrom,
     *  两路状态机不打架; 2026-10-22 手工流转「分配」方向复活) */
    ISSUE_STATE("AST-0031", "当前状态「{}」不能分配 —— 只有「闲置」的资产能分配"),

    /** AST-0032 手动分配: 资产在借 (loanOf 现算; 东西物理在借用人手里分不了, 先归还再分;
     *  「闲置+在借」可达 —— 借出后送修修复回闲置但在借不清) */
    ISSUE_ON_LOAN("AST-0032", "资产在借（预计归还日期 {}）—— 归还后才能分配"),

    /** AST-0033 手动分配: 使用人留空 */
    ISSUE_WHO_EMPTY("AST-0033", "使用人不能为空"),

    /** AST-0034 手动分配: 使用人超长 (asset_log.who VARCHAR(100), 与导入持有人同列同拦) */
    ISSUE_WHO_TOO_LONG("AST-0034", "使用人「{}」超过 100 个字符"),

    /** AST-0035 手动分配: 领用日期格式不认 (空=今天放行; 填了必须认得) */
    ISSUE_DATE_BAD("AST-0035", "领用日期「{}」不是日期"),

    /** AST-0036 数据范围覆盖闸 (固资数据权限刀切片 3, governance §12.2 写侧同口径): 目标资产
     *  使用部门不在操作人可见部门集 (写口/导入/审批回写统一出口, 整单拒不半做; admin/全部档放行) */
    SCOPE_NOT_COVERED("AST-0036", "资产「{}」使用部门不在你的数据范围, 不能操作 —— 只能管理本部门资产");

    /** uk 约束名 → 业务码 (DupKeyGuard 撞号翻译; FX4) */
    public static final Map<String, ErrorCode> DUP_UKS =
            Map.of("uk_asset_item_code", CODE_DUP);

    private final String code;

    private final String message;

    AssetErrorCode(String code, String message) {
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
