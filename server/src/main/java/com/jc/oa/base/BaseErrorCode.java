package com.jc.oa.base;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 基地域错误码 (BASE-1001~1036): 五读端点与八写端点的业务失败面。
 * HTTP 恒 200, 业务失败走 envelope code。「谁的活」类拒绝走本域码而非 AUTH-403
 * (项目侧/任务负责人身份是可说清的业务约束, 照 task 域同族口径)。
 * V233 退役码: 1015/1016 (单价/日额随金额退役)、1020/1034 (日报单量后组合闸消失),
 * 编号留空洞不回收。
 */
public enum BaseErrorCode implements ErrorCode {

    /** BASE-1001 基地编码留空 */
    CODE_EMPTY("BASE-1001", "基地编码不能为空"),

    /** BASE-1002 基地编码超长 (V219 列宽 50 同源) */
    CODE_TOO_LONG("BASE-1002", "基地编码不能超过 {} 字"),

    /** BASE-1003 组织节点不是边界类型 (分公司/子公司/分支机构) 或不存在/已停用 */
    DEPT_NOT_BOUNDARY("BASE-1003", "请选择分公司/子公司/分支机构类型的组织节点"),

    /** BASE-1004 该组织节点已建基地 (一一对应) */
    DEPT_TAKEN("BASE-1004", "该组织节点已建基地档案"),

    /** BASE-1005 基地行定位不到 (已删/不存在) */
    BASE_NOT_FOUND("BASE-1005", "基地不存在或已删除"),

    /** BASE-1006 基地编码已被其他基地占用 */
    CODE_TAKEN("BASE-1006", "基地编码已被占用"),

    /** BASE-1007 项目行定位不到 */
    PROJECT_NOT_FOUND("BASE-1007", "项目不存在或已删除"),

    /** BASE-1008 该项目该基地已有同计价组合的任务 (project×base×unit 唯一; 不同组合可并存) */
    TASK_PAIR_TAKEN("BASE-1008", "该项目在该基地已有同计价组合的任务"),

    /** BASE-1009 任务行定位不到 */
    TASK_NOT_FOUND("BASE-1009", "任务不存在或已删除"),

    /** BASE-1010 任务已结束 (非进行中不能操作) */
    TASK_NOT_RUNNING("BASE-1010", "任务已结束, 不能再操作"),

    /** BASE-1011 非项目负责人 (建/编/完成/终止/换负责人) */
    NOT_PROJECT_OWNER("BASE-1011", "只有项目负责人可以管理基地任务"),

    /** BASE-1012 非任务负责人 (成员/量结/代改日报) */
    NOT_TASK_LEADER("BASE-1012", "只有任务负责人可以执行此操作"),

    /** BASE-1013 计价组合不在项目计价配置声明内 */
    COMBO_NOT_IN_PROJECT("BASE-1013", "计价组合不在项目计价配置内, 请先在项目侧维护"),

    /** BASE-1014 保底量不合法 (负数/超上限/非数值) */
    FLOOR_QTY_BAD("BASE-1014", "保底量不能为负且不超过 {}"),

    // BASE-1015/1016 超量单价/固定绩效日额闸: V233 金额退役随方案表删除, 编号留空洞

    /** BASE-1017 成员无员工档案或已不可用 */
    EMP_UNAVAILABLE("BASE-1017", "所选员工不存在或已不可用"),

    /** BASE-1018 该员工已在任务中 */
    EMP_ALREADY_IN("BASE-1018", "该员工已在本任务中"),

    /** BASE-1019 任务中无此成员 (填日报/成员操作) */
    EMP_NOT_MEMBER("BASE-1019", "该员工不在任务成员中"),

    // BASE-1020 日报组合闸: V233 日报单量简化 (一任务一单位) 后消失, 编号留空洞

    /** BASE-1021 日报量为空 */
    DAILY_EMPTY("BASE-1021", "请填写当日工作量"),

    /** BASE-1022 日报数量不合法 (负数/超上限) */
    DAILY_QTY_BAD("BASE-1022", "工作量不能为负且不超过 {}"),

    /** BASE-1023 日报日期不能晚于今天 */
    DAILY_DATE_FUTURE("BASE-1023", "日报日期不能晚于今天"),

    /** BASE-1024 该月已点结, 日报禁改 (量已定稿) */
    MONTH_SETTLED("BASE-1024", "该月已点结, 日报不能再修改"),

    /** BASE-1025 结算月份格式不合法 (应为 yyyy-MM) */
    YM_BAD("BASE-1025", "结算月份格式不正确"),

    /** BASE-1026 结算月份晚于本月 */
    YM_FUTURE("BASE-1026", "不能结算未来月份"),

    /** BASE-1027 该月无可结算数据 (当月无在册成员) */
    SETTLE_EMPTY("BASE-1027", "该月没有可结算的数据"),

    /** BASE-1028 结算行定位不到 */
    SETTLE_NOT_FOUND("BASE-1028", "结算记录不存在"),

    /** BASE-1029 已有更晚月份的结算, 早期月份不能重结 (跨月锁定) */
    SETTLE_LOCKED_BY_LATER("BASE-1029", "已有更晚月份的结算, 该月不能再重结"),

    /** BASE-1030 任务负责人必须是在职员工 */
    LEADER_UNAVAILABLE("BASE-1030", "任务负责人必须是可用的在职员工"),

    /** BASE-1031 任务视图/状态参数不认识 */
    FILTER_BAD("BASE-1031", "查询参数不正确"),

    /** BASE-1032 任务标题超长 (V219 列宽 100 同源) */
    TITLE_TOO_LONG("BASE-1032", "任务标题不能超过 {} 字"),

    /** BASE-1033 备注超长 (V219 列宽 500 同源) */
    REMARK_TOO_LONG("BASE-1033", "备注不能超过 {} 字"),

    // BASE-1034 方案组合重复闸: V233 一任务一组合后消失, 编号留空洞

    /** BASE-1035 基地名称留空 (V221 起名称自有列必填) */
    NAME_EMPTY("BASE-1035", "基地名称不能为空"),

    /** BASE-1036 基地名称超长 (V221 列宽 100 同源) */
    NAME_TOO_LONG("BASE-1036", "基地名称不能超过 {} 字"),

    /** BASE-1037 判定链多挂 (脏数据): 员工部门上溯一次遇 ≥2 挂基地节点, 报错不猜测 (定案 11) */
    CHAIN_DIRTY("BASE-1037", "组织链上存在多个挂基地节点（{}），请先修正基地挂接"),

    /** BASE-1038 挂靠闸: 挂接节点的上级链已有其他基地 (定案 11 写入侧强校验) */
    ANCESTOR_TAKEN("BASE-1038", "上级组织 {} 已挂基地「{}」，不能在其下级节点挂接基地"),

    /** BASE-1039 挂靠闸: 挂接节点的子树已有其他基地 (定案 11 写入侧强校验) */
    SUBTREE_TAKEN("BASE-1039", "下级组织 {} 已挂基地「{}」，不能在其上级节点挂接基地"),

    /** BASE-1040 保底量后设闸: 该月已点结 (与日报同款月锁判据; V238 定案 20②) */
    FLOOR_SETTLED("BASE-1040", "该月已点结, 保底量不能再修改"),

    /** BASE-1041 挂接组织必填 (基地优化 A: 新建/编辑都须挂边界节点; 列仍可空以兼容存量未挂接行) */
    DEPT_REQUIRED("BASE-1041", "请选择基地挂接的分公司/子公司/分支机构组织节点"),

    /** BASE-1042 组织节点与「镇江保密区」子树重叠 (基地经营三互斥校验) */
    DEPT_CONFIDENTIAL_OVERLAP("BASE-1042", "所选组织节点与「镇江保密区」子树重叠，不能用于基地经营核算"),

    /** BASE-1043 开启基地经营核算后调整组织绑定需要二次确认 */
    REBIND_CONFIRM_REQUIRED("BASE-1043", "调整已启用基地经营核算的组织绑定需要二次确认"),

    /** BASE-1044 调整已启用基地组织绑定时，活跃考勤组仍包含新子树外成员 */
    REBIND_ATT_GROUP_HAS_OUTSIDE_MEMBERS("BASE-1044",
            "该基地活跃考勤组「{}」中仍有不在新组织子树内的成员（{}），请先清出或迁组后再改绑"),

    /** BASE-1045 基地经营任务不可在老基地管理页面执行老量结或保底操作 */
    OPERATING_TASK_USE_NEW_ENTRY("BASE-1045", "基地经营任务请在「基地经营」菜单维护和量结");

    /** uk 约束名 → 业务码 (DupKeyGuard 并发窗撞号翻译; 与预检查重并存, V233/V457 索引同名:
     *  uk_base_task_legacy_combo 老任务项目×基地×计价组合表达式唯一) */
    public static final Map<String, ErrorCode> DUP_UKS =
            Map.of("uk_base_task_combo", TASK_PAIR_TAKEN,
                    "uk_base_task_legacy_combo", TASK_PAIR_TAKEN);

    private final String code;
    private final String message;

    BaseErrorCode(String code, String message) {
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
