package com.jc.oa.hros.contract;

/**
 * 人事合同族常量 (读键 / 写权限点 / 分页与到期窗口), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 * 与 {@link EcontractConstants} 分属两套: 本类服务人事合同管理族 (V139), 后者是电子合同台账桩 (V122)。
 */
public final class ContractConstants {

    // ==== 读键 (GET /api/personnel/contract/* 响应壳 @PolicyKey 引用) ====
    public static final String KEY_TYPES = "personnelContractTypes";
    public static final String KEY_COMPANIES = "personnelContractCompanies";
    public static final String KEY_SIGNED = "personnelContracts";
    public static final String KEY_RECORDS = "personnelContractRecords";
    public static final String KEY_NOT_SIGNED = "personnelContractNotSigned";
    public static final String KEY_NEED_TERMINATE = "personnelContractNeedTerminate";
    public static final String KEY_STATS = "personnelContractStats";

    // ==== 写权限点 (@RequiresPoint 引用; 九口共用, 一期仅 admin 基线持有) ====
    public static final String EDIT_POINT = "personnel.contract.edit";

    // 即将到期窗口天数已迁 ContractProps (oa.contract.expiring-soon-days, 2026-11 配置化刀; 两合同族共用)

    /** 分页缺省与上限 (同人事花名册口径) */
    public static final long PAGE_DEFAULT_SIZE = 20;

    /** 类型编号: 无固定期限 (必填结束日排除) 与任务期限 (结束日可空) */
    public static final int TYPE_OPEN_ENDED = 4;
    public static final int TYPE_TASK_BASED = 7;

    /** work_types 字典串分隔符 */
    public static final String WORK_TYPES_SEP = ",";

    /** 查询串布尔真值 (expiring=1 等价 true) */
    public static final String FLAG_TRUE = "1";

    // ==== 跨表反查 SQL 的 @Param 名 (与 #{...} 占位同名; 单源防拼写漂移) ====
    public static final String PARAM_ID = "id";
    public static final String PARAM_IDS = "ids";
    public static final String PARAM_KEYWORD = "keyword";
    public static final String PARAM_TODAY = "today";
    public static final String PARAM_VISIBLE_IDS = "visibleIds";
    public static final String PARAM_LIMIT = "limit";
    public static final String PARAM_OFFSET = "offset";

    private ContractConstants() {
    }
}
