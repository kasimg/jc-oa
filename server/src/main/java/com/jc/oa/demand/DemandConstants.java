package com.jc.oa.demand;

/**
 * 需求管理域共享常量 (读键 / 写点 / 字典 key / 表名 / 限长 / 单号 / 逾期标记 / mapper 参数名)。
 *
 * <p>独立域 (2026-11-19 拍板): 提交 → 受理 → 处理 → 验收 → 完成 全周期留痕。
 * 读键三枚 {@link #READ_KEY} / {@link #READ_KEY_DETAIL} / {@link #READ_KEY_STATS} 全部
 * scope=serverFiltered (服务端按当事人裁行, 链上不再叠 scope), 供应商基线整键不发;
 * 写点三枚 {@link #USE_POINT} (提交/编辑/撤回/留言/退回/验收) / {@link #HANDLE_POINT}
 * (受理/驳回/完成) / {@link #MANAGE_POINT} (改派/强制完成/代录/导出, 默认只授 admin),
 * 点位之外的另一道闸是服务内当事人判据 (提交人/受理人/admin)。</p>
 *
 * <p>本文件只放码与形状, 中文文案一律 {@link DemandTexts}, 错误码 {@link DemandErrorCode}。</p>
 */
public final class DemandConstants {

    /** 读键: 需求列表 GET /api/demand (mine=提交人 / assigned=受理人 / all=admin) */
    public static final String READ_KEY = "demand";

    /** 读键: 需求详情 GET /api/demand/detail (提交人 / 受理人 / admin) */
    public static final String READ_KEY_DETAIL = "demandDetail";

    /** 读键: 月度统计 GET /api/demand/stats (本人或 admin) */
    public static final String READ_KEY_STATS = "demandStats";

    /** 写点: 提交 / 编辑 / 撤回 / 留言 / 退回 / 验收 (提交人侧动作, 全员可发放) */
    public static final String USE_POINT = "demand.use";

    /** 写点: 受理 / 驳回 / 完成 (受理人侧动作, 全员可发放) */
    public static final String HANDLE_POINT = "demand.handle";

    /** 写点: 改派 / 强制完成 / 代录 / 导出 (管理侧动作, 默认只授 admin) */
    public static final String MANAGE_POINT = "demand.manage";

    /** 分类字典 key (sys_dict_type.dict_type; V274 六项初始集) */
    public static final String DICT_CAT = "demandCat";

    /** sys_config 键: 需求默认受理人 (启用的管理员 sys_user.id 字符串; 空 = 未配置;
     *  与 SystemConstants 同值副本, DemandConfigKeyParityTest 双源校验) */
    public static final String DEMAND_DEFAULT_HANDLER_KEY = "demand.default_handler_id";

    /** 表名 (实体 @TableName 同源) */
    public static final String TABLE_MAIN = "demand_main";
    public static final String TABLE_LOG = "demand_log";
    public static final String TABLE_COMMENT = "demand_comment";

    /** 标题上限 (demand_main.title 列宽) */
    public static final int TITLE_MAX = 100;
    /** 描述上限 (demand_main.description 列宽) */
    public static final int DESC_MAX = 2000;
    /** 处理说明 / 验收意见 / 关闭理由 / 留言上限 (V273 各列宽) */
    public static final int TEXT_MAX = 1000;
    /** 附件个数上限 (附件 JSONB 数组长度) */
    public static final int ATTACH_MAX = 5;

    /** 优先级默认值: 2 中 (V273 priority 列默认同值) */
    public static final int DEFAULT_PRIORITY = 2;

    /** 单号前缀 (XQ-YYYYMMDD-NNN; 日期段由 Factory 以 OaTime 现算) */
    public static final String CODE_PREFIX = "XQ-";
    /** 单号前缀段 (当日取号 LIKE 匹配用; 日期段 8 位 OaTime.YYYYMMDD) */
    public static final String FMT_CODE_PREFIX = CODE_PREFIX + "%s-";
    /** 单号格式: 前缀 + 日期段 + 三位当日流水 (常量折叠, 单号只此一处拼形) */
    public static final String FMT_CODE = CODE_PREFIX + "%s-%03d";
    /** 撞号重试上限 (同日并发取号, 超限报 DEMAND-1012) */
    public static final int CODE_RETRY = 5;

    /** 评分值域 1~5 (四维同域; V273 四列 CHECK 同值) */
    public static final int RATING_MIN = 1;
    public static final int RATING_MAX = 5;
    /** 评分维度数 (响应速度/专业质量/沟通配合/整体满意度; 综合分 = 四维均值) */
    public static final int RATING_DIMS = 4;

    /** 统计空分母展示符 (平均时长/按时率无样本) */
    public static final String STATS_NONE = "—";
    /** 按时率格式 (整数百分比) */
    public static final String FMT_RATE = "%.0f%%";
    /** 时长换算: 分钟 → 小时 / 天 */
    public static final long MINUTES_PER_HOUR = 60;
    public static final long MINUTES_PER_DAY = 1440;

    /** 待验收逾期阈值 (天): 超过该天数打「逾期未验收」标记, 状态不变不自动结单 */
    public static final int VERIFY_OVERDUE_DAYS = 7;

    /** 读侧三签 (GET /api/demand?tab=): 我提交的 / 指派给我的 / 全部 (admin) */
    public static final String TAB_MINE = "mine";
    public static final String TAB_ASSIGNED = "assigned";
    public static final String TAB_ALL = "all";

    /** 附件 JSONB 元数据键 (V273 形状 [{id,name,size,type,path}]; Web 附件组件同源) */
    public static final String KEY_ID = "id";
    public static final String KEY_NAME = "name";
    public static final String KEY_SIZE = "size";
    public static final String KEY_TYPE = "type";
    public static final String KEY_PATH = "path";

    /** mapper 参数名 (@Param 值常量化; 签名行在注解豁免窗外, 字面量门禁按新增拦) */
    public static final String PARAM_DEMAND_ID = "demandId";
    public static final String PARAM_USER_ID = "userId";
    public static final String PARAM_STATUS = "status";
    public static final String PARAM_MONTH = "month";
    public static final String PARAM_LIMIT = "limit";
    public static final String PARAM_PREFIX = "prefix";
    public static final String PARAM_CONFIG_KEY = "key";

    private DemandConstants() {
    }
}