package com.jc.oa.base;

/**
 * 基地域共享常量 (读键 / 权限点 / 长度闸 / 量值域 / mapper 参数名)。
 *
 * <p>权限面: 五读键 (基地/任务/任务详情/日报/结算) + 三写点 —— act:base.edit (基地档案,
 * V219 默认只授 admin) / act:basetask.manage (项目侧: 建/编/完成/终止/换负责人) /
 * act:basetask.member (任务负责人侧: 成员/量结)。日报填写端点不挂点 (在册成员当事人闸,
 * 负责人持点代改), 照 task 域「当事人业务闸」先例进 NO_GATE_PATHS + ArchUnit ALLOWLIST 双登记。</p>
 */
public final class BaseConstants {

    /** 域读键: GET /api/bases (基地行集) */
    public static final String READ_KEY_INFO = "baseInfo";
    /** 域读键: GET /api/base/tasks (任务行集, tab/byProject/byBase/mine) */
    public static final String READ_KEY_TASK = "baseTask";
    /** 域读键: GET /api/base/task-view (任务详情壳: 概览+成员+量结留痕+各月量结) */
    public static final String READ_KEY_VIEW = "baseTaskView";
    /** 域读键: GET /api/base/task-dailies (任务日报月历行) */
    public static final String READ_KEY_DAILY = "baseTaskDaily";
    /** 域读键: GET /api/base/task-settles (月度量结行, 含人明细) */
    public static final String READ_KEY_SETTLE = "baseTaskSettle";
    /** 域读键: GET /api/base/fill-overview (填报总览: 任务组头 + 人×任务汇总行 + 人×日明细) */
    public static final String READ_KEY_FILL_OVERVIEW = "baseFillOverview";
    /** 域读键: GET /api/base/settle-recon (点结对账: 全员×日矩阵 + 保底现算 + 考勤对照) */
    public static final String READ_KEY_SETTLE_RECON = "baseSettleRecon";
    /** 域读键: GET /api/base/task-daily-log (单格修改历史: ▲浮层懒加载, leader 闸) */
    public static final String READ_KEY_DAILY_LOG = "baseTaskDailyLog";

    /** 权限点: 基地档案管理 (V219 sys_menu act:base.edit; 默认只授 admin) */
    public static final String POINT_BASE_EDIT = "act:base.edit";
    /** 权限点: 项目侧任务管理 (建/编/完成/终止/换负责人; 默认只授 admin) */
    public static final String POINT_TASK_MANAGE = "act:basetask.manage";
    /** 权限点: 任务负责人侧 (成员/量结/代改日报; 默认只授 admin) */
    public static final String POINT_TASK_MEMBER = "act:basetask.member";

    /** base_info.code 列宽 */
    public static final int CODE_MAX = 50;
    /** 基地名称列宽 (V221 起基地名自有列) */
    public static final int NAME_MAX = 100;
    /** 保密区根部门名 (与 PayrollConfidentialConstants 同值自持, 红线 19b 禁跨域依赖) */
    public static final String CONFIDENTIAL_DEPT_NAME = "镇江保密区";

    /** 单日每人保底量上限 (防御性闸; 业务上超此值属录入错误) */
    public static final int FLOOR_QTY_MAX = 1000000;
    /** 单日单人填报量上限 (同上) */
    public static final int DAILY_QTY_MAX = 1000000;

    /** 视图码 (GET /api/base/tasks?tab=; 省略 = byProject) */
    public static final String TAB_BY_PROJECT = "byProject";
    public static final String TAB_BY_BASE = "byBase";
    public static final String TAB_MINE = "mine";

    /** 任务展示标题回落格式: 「{项目名}×{基地名}」 */
    public static final String FMT_TASK_TITLE = "%s×%s";

    /** 自动编码前缀 (V221 建档简化: 编码留空服务端生成; fin 域 BF- 同族先例) */
    public static final String CODE_AUTO_PREFIX = "BASE-";
    /** 自动编码格式: 三位零填充序号 (BASE-001 起, 既有最大序 +1) */
    public static final String FMT_AUTO_CODE = "BASE-%03d";

    /** 任务类型: LEGACY 老基地任务 / OPERATING 基地经营任务 (V457) */
    public static final String TASK_TYPE_LEGACY = "LEGACY";
    public static final String TASK_TYPE_OPERATING = "OPERATING";

    /** mapper 参数名 (@Param 值常量化; 字面量门禁按新增拦) */
    public static final String PARAM_TASK_IDS_CSV = "taskIdsCsv";
    public static final String PARAM_TASK_TYPE = "taskType";
    public static final String PARAM_SETTLE_ID = "settleId";
    public static final String PARAM_ID = "id";
    public static final String PARAM_SYS_USER_ID = "sysUserId";

    /** 员工在职值域 (hros_employee.work_status 1试用/2正式/3待离职; 人事域
     *  WorkStatusEnum.ON_ROSTER_CODES 同值自持 —— 红线 19b: 域边界冻结回头边不许 import,
     *  一致性由 EmployeeWorkStatusPolicyParityTest 钉。任务负责人/成员可用闸用)。 */
    public static final int EMPLOYEE_ON_DUTY_MIN = 1;
    public static final int EMPLOYEE_ON_DUTY_MAX = 3;

    /** 量结留痕 content JSONB 键 (Factory 落 / Mapping 读, 两端同源) */
    public static final String KEY_EMP_ID = "empId";
    public static final String KEY_EMP_NAME = "empName";
    public static final String KEY_OVER_QTY = "overQty";

    /** CSV 分隔符 (taskIdsCsv/deptIdsCsv 共用; id 集不含逗号) */
    public static final String SEPARATOR_CSV = ",";

    /** 复合键分隔符 (任务×人/任务×月内存折叠键; id 与 ym 均不含竖线) */
    public static final String SEPARATOR_KEY = "|";

    /** 组合展示分隔符 (类型/单位/工序 行内词面) */
    public static final String SEPARATOR_COMBO = "/";

    /** 列举分隔符 (脏数据报错里多基地名列举; 用户可见文案) */
    public static final String SEPARATOR_CN = "、";

    /** 判定多挂报错里单个基地标注格式: 「{基地名}({编码})」 */
    public static final String FMT_CHAIN_HIT = "%s(%s)";

    public static final String PARAM_PROJECT_ID = "projectId";
    public static final String PARAM_PROJECT_CODE = "projectCode";
    public static final String PARAM_BASE_ID = "baseId";
    public static final String PARAM_DEPT_IDS_CSV = "deptIdsCsv";
    public static final String PARAM_STATUS = "status";
    public static final String PARAM_LEADER_EMP = "leaderEmpId";
    public static final String PARAM_TASK_ID = "taskId";
    public static final String PARAM_EMP_ID = "empId";
    public static final String PARAM_YM = "ym";
    public static final String PARAM_YEAR = "year";
    public static final String PARAM_MONTH = "month";
    public static final String PARAM_KW = "kw";
    public static final String PARAM_FROM = "fromDate";
    public static final String PARAM_TO = "toDate";

    private BaseConstants() {
    }
}
