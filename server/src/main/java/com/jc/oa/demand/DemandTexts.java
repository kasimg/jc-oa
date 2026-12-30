package com.jc.oa.demand;

/**
 * 需求管理域中文文案单点 (状态 / 优先级 / 工作量 / 评分 / 流水动作 / 导出表头 / 标记)。
 *
 * <p>状态文案 {@link #STATE_TEXT} 下标即状态码 (0 待受理 / 1 处理中 / 2 待验收 /
 * 3 已完成 / 4 已驳回 / 5 已取消), 与 state-texts.json {@code demand.state} 族逐字一致
 * 其余文案供枚举与导出消费。</p>
 */
public final class DemandTexts {

    /** 状态: 0 待受理 */
    public static final String STATE_PENDING = "待受理";
    /** 状态: 1 处理中 */
    public static final String STATE_PROCESSING = "处理中";
    /** 状态: 2 待验收 */
    public static final String STATE_WAITING_ACCEPT = "待验收";
    /** 状态: 3 已完成 */
    public static final String STATE_DONE = "已完成";
    /** 状态: 4 已驳回 */
    public static final String STATE_REJECTED = "已驳回";
    /** 状态: 5 已取消 */
    public static final String STATE_CANCELLED = "已取消";

    /** 状态文案数组: 下标 = 状态码 */
    public static final String[] STATE_TEXT = {
            STATE_PENDING, STATE_PROCESSING, STATE_WAITING_ACCEPT,
            STATE_DONE, STATE_REJECTED, STATE_CANCELLED
    };

    /** 优先级: 1 高 */
    public static final String PRIORITY_HIGH = "高";
    /** 优先级: 2 中 (默认) */
    public static final String PRIORITY_MIDDLE = "中";
    /** 优先级: 3 低 */
    public static final String PRIORITY_LOW = "低";

    /** 工作量: 1 轻 */
    public static final String WORKLOAD_LIGHT = "轻";
    /** 工作量: 2 中 */
    public static final String WORKLOAD_MEDIUM = "中";
    /** 工作量: 3 重 */
    public static final String WORKLOAD_HEAVY = "重";

    /** 评分维度: 响应速度 */
    public static final String RATING_SPEED = "响应速度";
    /** 评分维度: 专业质量 */
    public static final String RATING_PROFESSIONAL = "专业质量";
    /** 评分维度: 沟通配合 */
    public static final String RATING_COMMUNICATION = "沟通配合";
    /** 评分维度: 整体满意度 */
    public static final String RATING_OVERALL = "整体满意度";
    /** 综合分 (四维均值, 保留 1 位) */
    public static final String RATING_AVG = "综合分";

    /** 流水动作: 提交 */
    public static final String ACT_SUBMIT = "提交";
    /** 流水动作: 编辑 */
    public static final String ACT_EDIT = "编辑";
    /** 流水动作: 受理 */
    public static final String ACT_ACCEPT = "受理";
    /** 流水动作: 驳回 */
    public static final String ACT_REJECT = "驳回";
    /** 流水动作: 撤回 */
    public static final String ACT_CANCEL = "撤回";
    /** 流水动作: 完成 (提交验收) */
    public static final String ACT_FINISH = "完成";
    /** 流水动作: 退回 */
    public static final String ACT_RETURN = "退回";
    /** 流水动作: 验收通过 */
    public static final String ACT_VERIFY = "验收通过";
    /** 流水动作: 强制完成 */
    public static final String ACT_FORCE_FINISH = "强制完成";
    /** 流水动作: 改派 */
    public static final String ACT_REASSIGN = "改派";
    /** 流水动作: admin 代录 */
    public static final String ACT_PROXY_CREATE = "代录";
    /** 流水动作: 留言 */
    public static final String ACT_COMMENT = "留言";

    /** 标记: 待验收超期 (列表/详情展示, 状态不变) */
    public static final String OVERDUE_VERIFY = "逾期未验收";
    /** 标记: admin 代操作 (流水行尾) */
    public static final String ADMIN_OVERRIDE = "admin 代操作";
    /** 分类缺省值 (sys_dict_data is_default 行 label=value 同源) */
    public static final String CATEGORY_DEFAULT = "默认";

    /** 统计时长文案格式 (1 位小数; 参数 = 换算后小时/天) */
    public static final String FMT_HOURS = "%.1f 小时";
    public static final String FMT_DAYS = "%.1f 天";

    /** Excel 导出: 工作表名 / 文件名 (按月 = 需求明细-yyyy-MM.xlsx) */
    public static final String EXPORT_SHEET = "需求明细";
    public static final String EXPORT_FILE = "需求明细.xlsx";
    public static final String FMT_EXPORT_FILE = "需求明细-%s.xlsx";
    /** Excel 代录列标记值 (false 留空) */
    public static final String EXPORT_PROXY_YES = "是";

    /** Excel 明细表头 (顺序即导出列序; 不含留言原文) */
    public static final String[] EXPORT_HEADERS = {
            "单号", "标题", "分类", "优先级", "状态", "提交人", "受理人", "期望完成日期",
            "提交时间", "受理时间", "完成时间", "验收时间", "关闭时间", "工作量",
            "处理说明", "验收意见", RATING_SPEED, RATING_PROFESSIONAL, RATING_COMMUNICATION,
            RATING_OVERALL, RATING_AVG, "代录"
    };

    private DemandTexts() {
    }
}