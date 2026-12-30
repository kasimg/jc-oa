package com.jc.oa.hros.personnel;

import java.time.LocalDate;

/**
 * 人事域常量 (读键 / 写权限点 / 值域闸值), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class PersonnelConstants {

    // ==== 读键 (GET /api/personnel/* 响应壳 @PolicyKey 引用) ====
    public static final String KEY_EMPLOYEES = "personnelEmployees";
    public static final String KEY_EMPLOYEE = "personnelEmployee";
    public static final String KEY_EMPLOYEE_STATS = "personnelEmployeeStats";
    public static final String KEY_TRANSFERS = "personnelTransfers";
    public static final String KEY_ON_LEAVE = "personnelOnLeave";
    public static final String KEY_LEAVE_REASONS = "personnelLeaveReasons";
    public static final String KEY_RECYCLE = "personnelRecycle";
    public static final String KEY_HISTORY = "personnelHistory";
    public static final String KEY_CAREERS = "personnelCareers";
    public static final String KEY_PROBATIONS = "personnelProbations";
    public static final String KEY_INTENTS = "personnelIntents";
    public static final String KEY_ENTRY_SIGN_FIELDS = "personnelEntrySignFields";
    public static final String KEY_ENTRY_SUBMISSION = "personnelEntrySubmission";
    public static final String KEY_TRANSFER_LEDGER = "personnelTransferLedger";
    public static final String KEY_PROBATION_STATS = "personnelProbationStats";
    public static final String KEY_DEPARTURE_STATS = "personnelDepartureStats";

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    public static final String EMPLOYEE_EDIT_POINT = "personnel.employee.edit";
    public static final String LEAVE_EDIT_POINT = "personnel.leave.edit";
    public static final String TRANSFER_EDIT_POINT = "personnel.transfer.edit";

    /**
     * 姓名字符集: 中文 / 字母 / 数字 / 间隔号 ·, 长 1~20 (探测证实原站 800014 「姓名中含有特殊符号」
     * 拒下划线等符号, 而 probe人事张三03 类「中文+字母+数字」名放行, 我们同口径显式校验, 码 PER-1002)。
     */
    public static final String EMP_NAME_REGEX = "^[\\u4e00-\\u9fa5A-Za-z0-9\\u00B7·]{1,20}$";

    // 试用期月数上限已迁 PersonnelProps (oa.personnel.probation-max-months, 2026-11 配置化刀)

    // ==== 离职单确认状态 (hros_employee_leave.confirm_status) ====
    public static final int LEAVE_PENDING = 0;
    public static final int LEAVE_CONFIRMED = 1;
    public static final int LEAVE_CANCELLED = 2;

    // ==== 异动单状态 (hros_employee_transfer.status) ====
    public static final int TRANSFER_PENDING = 0;
    public static final int TRANSFER_EFFECTIVE = 1;
    public static final int TRANSFER_CANCELLED = 2;

    /** 离职单状态文案 (confirm_status 三态, 直存 DB 展示位) */
    public static final String LEAVE_PENDING_TEXT = "待确认";
    public static final String LEAVE_CONFIRMED_TEXT = "已确认";
    public static final String LEAVE_CANCELLED_TEXT = "已撤销";

    /** 异动单状态文案 */
    public static final String TRANSFER_PENDING_TEXT = "待生效";
    public static final String TRANSFER_EFFECTIVE_TEXT = "已生效";
    public static final String TRANSFER_CANCELLED_TEXT = "已撤销";

    // ==== 任职记录段类型 (hros_emp_career.record_type) ====
    public static final int CAREER_ENTRY = 1;
    public static final int CAREER_TRANSFER = 2;

    // ==== 转正单状态 (hros_emp_formal_task.status) ====
    public static final int FORMAL_PENDING = 0;
    public static final int FORMAL_CONFIRMED = 1;

    /** 转正单状态文案 */
    public static final String FORMAL_PENDING_TEXT = "待确认";
    public static final String FORMAL_CONFIRMED_TEXT = "已确认";

    // ==== 异动台账页签 (GET /api/personnel/transfer/ledger?tab=) ====
    public static final String LEDGER_TAB_ENTRY = "entry";
    public static final String LEDGER_TAB_FORMAL = "formal";
    public static final String LEDGER_TAB_CHANGE = "change";
    public static final String LEDGER_TAB_LEAVE = "leave";

    // 回收站保留天数 / 入职 token 有效期 / 试用提醒窗口已迁 PersonnelProps (oa.personnel.*, 同上)

    /** 流程列表 30 日窗口 (转正四计数卡「30日内待转正」/ 离职五计数卡「30日内待离职」, 值同提醒窗) */
    public static final int FLOW_WINDOW_DAYS = 30;


    /** 分页缺省与上限 (员工分页列表用, 同 org 口径) */
    public static final long PAGE_DEFAULT_SIZE = 20;

    /** 单边日期筛选时的补齐边界 (合同到期区间用, 避开 LocalDate.MIN/MAX 的 JDBC 越界) */
    public static final LocalDate DATE_RANGE_MIN = LocalDate.of(1900, 1, 1);
    public static final LocalDate DATE_RANGE_MAX = LocalDate.of(9999, 12, 31);

    /** 多状态筛选分隔符 (workStatus=1,2,3; 非法段按「未筛选」忽略) */
    public static final String STATUS_LIST_SEPARATOR = ",";

    /** MP 查询单行截断 (反查幂等锚/在途单 latest 一行) */
    public static final String SQL_LIMIT_ONE = "limit 1";

    /** mapper @Param: 组织数据域员工白名单 (null = 不受限; 花名册统计卡与列表同一份白名单) */
    public static final String PARAM_VISIBLE_IDS = "visibleIds";

    // ==== 审批 ext 单值键 (V162: 人事单据挂审批随 ext 带关键人; 离职回写消费 employeeId) ====
    public static final String EXT_KEY_EMPLOYEE_ID = "employeeId";
    public static final String EXT_KEY_LEAVE_TYPE = "leaveType";
    public static final String EXT_KEY_LEAVE_REASON = "leaveReason";
    /** 离职原因文字 (刀⑤: 本人发起类别可空, 文字进 leave_reason_desc ≤200 字) */
    public static final String EXT_KEY_LEAVE_REASON_DESC = "leaveReasonDesc";
    /** 离职备注 (刀⑤: 本人发起必填, 进离职单 remark) */
    public static final String EXT_KEY_REMARK = "remark";

    // ==== 岗位→角色联动来源词 (刀2 2026-11-01, 门面 FMT_POST_ROLE_FIELD 括号段) ====
    public static final String POST_ROLE_SOURCE_TRANSFER = "异动单 %s";
    public static final String POST_ROLE_SOURCE_ROSTER = "花名册编辑";
    public static final String POST_ROLE_SOURCE_ENTRY = "办理入职";
    public static final String POST_ROLE_SOURCE_MERGE = "岗位合并";
    public static final String POST_ROLE_SOURCE_BIND = "账号绑定";

    private PersonnelConstants() {
    }
}
