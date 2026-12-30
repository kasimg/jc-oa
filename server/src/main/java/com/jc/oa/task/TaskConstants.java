package com.jc.oa.task;

/**
 * 任务中心域共享常量 (读键 / 权限点 / 长度闸 / 视图码 / 提醒扫描 / 批号格式 / mapper 参数名 / 日志文案)。
 *
 * <p>权限面只两枚: 读键 {@code task} (GET /api/tasks 全量过 ReadGate) 与功能点
 * {@code act:task.manage} (「全部任务」视图开关, V189 挂菜单树, 默认只授 admin)。
 * 发起/完成/撤回/编辑四写端点不挂功能点 —— 用户 2026-10-30 拍板「发起任务对任何在职账号开放」,
 * 谁能动作由当事人业务闸判 (task_main.initiator_id / assignee_id), 照审批解耦刀
 * 「指派即授权」先例进 NO_GATE_PATHS + ArchUnit ALLOWLIST 双登记。</p>
 */
public final class TaskConstants {

    /** 域读键: GET /api/tasks (policy readAcl 键名同源) */
    public static final String READ_KEY = "task";

    /** 权限点: 查看全部任务 (V189 sys_menu act:task.manage; 默认只授 admin, 权限页可发放) */
    public static final String MANAGE_POINT = "act:task.manage";

    /** task_main.title 列宽 */
    public static final int TITLE_MAX = 60;
    /** task_main.description 列宽 */
    public static final int DESC_MAX = 1000;
    /** task_main.complete_note 列宽 */
    public static final int NOTE_MAX = 500;
    /** task_main.retract_reason 列宽 */
    public static final int REASON_MAX = 200;

    // 单次下发人数上限已迁 TaskProps (oa.task.max-assignees, 2026-11 配置化刀)

    /** 提醒偏移下限 (task_reminder.offset_value CHECK 同值) */
    public static final int OFFSET_MIN = 1;
    /** 提醒偏移上限 (同上) */
    public static final int OFFSET_MAX = 9999;

    /** 默认提醒规则: 截止前 1 天 (position=1 截止前, unit=3 天; 前端预填同值) */
    public static final int DEFAULT_POSITION = 1;
    public static final int DEFAULT_OFFSET_VALUE = 1;
    public static final int DEFAULT_OFFSET_UNIT = 3;

    /** 只填日期时的截止时刻 = 当天 23:59 (用户 2026-10-30 拍板口径) */
    public static final int DUE_END_HOUR = 23;
    public static final int DUE_END_MINUTE = 59;
    /** 「yyyy-MM-dd」串长 (≤ 此长按纯日期解析) */
    public static final int LEN_DATE = 10;
    /** 「yyyy-MM-dd HH:mm」串长 (> 此长按带秒解析) */
    public static final int LEN_MINUTE = 16;

    /** mapper 的 any(string_to_array(...)) CSV 分隔符 (批号与 id 列表共用; 两者都不含逗号) */
    public static final String SEPARATOR_CSV = ",";

    // 「临期」窗口已迁 TaskProps (oa.task.due-soon-hours, 同上)

    /** 视图码 (GET /api/tasks?tab=; 省略 = recv) */
    public static final String TAB_RECV = "recv";
    public static final String TAB_INIT = "init";
    public static final String TAB_ALL = "all";

    /** 单轮扫描上限 (积压时分轮消化, 不长时间占连接) */
    public static final int SCAN_LIMIT = 200;

    /** 批号格式: TK-&lt;epoch 毫秒&gt; (同一次发起共享; 只做整批撤回与「这批 N/M」归批展示, 不展示给用户) */
    public static final String FMT_BATCH_NO = "TK-%d";

    /** 提醒规则展示文案: 位置 偏移 单位 (如「截止前 1 天」) */
    public static final String FMT_REMINDER = "%s %d %s";
    /** 完成通知备注段 (无备注时为空串) */
    public static final String FMT_NOTE = "，备注：%s";
    /** 撤回通知原因段 (未填时为空串) */
    public static final String FMT_REASON = "，原因：%s";
    /** 未设期望完成日的展示口径 (通知正文与行详情同用) */
    public static final String DUE_NONE = "未设置";

    /** mapper 参数名 (@Param 值常量化; 签名行在注解豁免窗外, 字面量门禁按新增拦) */
    public static final String PARAM_ASSIGNEE = "assigneeId";
    public static final String PARAM_INITIATOR = "initiatorId";
    public static final String PARAM_STATUS = "status";
    public static final String PARAM_KW = "kw";
    public static final String PARAM_TASK_ID = "taskId";
    public static final String PARAM_BATCH = "batchNo";
    public static final String PARAM_BATCH_CSV = "batchNoCsv";
    public static final String PARAM_NOW = "now";
    public static final String PARAM_SOON = "soon";
    public static final String PARAM_LIMIT = "limit";
    public static final String PARAM_REMINDER_ID = "reminderId";
    public static final String PARAM_USER_ID = "userId";
    public static final String PARAM_USER_IDS_CSV = "userIdsCsv";

    /** 运行期日志 */
    public static final String LOG_REMINDER_ROUND = "任务提醒扫描: 发文 {} 条 (本轮到期 {})";
    public static final String WARN_REMINDER_SKIP = "任务提醒跳过 (任务终态或目标人停用): task={} reminder={}";

    private TaskConstants() {
    }
}
