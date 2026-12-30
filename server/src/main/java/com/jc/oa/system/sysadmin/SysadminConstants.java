package com.jc.oa.system.sysadmin;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.BaseRow;
import java.util.List;
import java.util.Map;

/**
 * 系统管理本域代码级目录常量 (契约 §1-C bases / §1-D writable)。
 *
 * <p>两者在原站都不是 RBAC 四表可推导的数据: `bases` 是 10 条数据范围基线目录
 * (预置角色 base == role_key, 结构性目录, 不建表, 见 §5-B4);
 * `writable` 是应用层硬编码的「该角色允许写哪些 bootstrap 表」清单
 * (抓包只给得出 admin/supplier 两行, 其余基线待裁决, 见 §5-D2)。</p>
 *
 * <p>键序与内容一律逐键照 {@code docs/api-samples}(system-me.json / sysadmin-roles.json /
 * login-supplier-s0030.json), 不臆造、不排序。</p>
 */
public final class SysadminConstants {

    /** 管理员额外写权限点: 抓包 admin resolved.can 有 122 项, sys_menu 目录里不存在这 7 个 act 节点
     *  (前 6 键=抓包事实; asset.board=D6 裁决补键 —— V54 看板点只授四预置角色, admin 持 menu 通配
     *  却不持 act, hasPoint 纯 includes 拦掉台账「看板」页签; 补键走现有机制, hasPoint 通用语义不动)。
     *  kbfile 两键=KB 补键 (2026-10-20, 与 asset.board 同构): V65 给 admin 显式授 act:kbfile.upload/
     *  deleteAny (sys_role_menu 留痕轨), 但 can 解析不读留痕, 漏补则纯 includes 拦掉公司资料「上传资料」钮。
     *  asset.repairClose=刀2 补键 (2026-10-20): V71 受限「登记修复」授权先只 admin (留痕轨), 同构漏补即拦。
     *  dict.add=CT5 快捷入口二期补键 (2026-10-21): 快捷入口独立点树节点 1231 只落 seed 无授权, 漏补 =
     *  前端「字典项快捷新增」入口钮不渲染 (写闸 bases=admin 恒通, 纯前端 can 判断)
     *  asset.issue=手动分配补键 (2026-10-22): V80 台账「分配」钮独立点, 授权先只 admin (留痕轨),
     *  同构漏补即拦 (与 asset.repairClose 同款) */
    public static final List<String> ADMIN_EXTRA_CAN = List.of(
            "acct.subject", "acct.voucher", "acct.audit", "acct.close", "rd.close", "rd.cost",
            "asset.board", "kbfile.upload", "kbfile.deleteAny", "asset.repairClose", "dict.add",
            "asset.issue");

    /** admin 的 writable = 抓包 bootstrap 107 键 − menuTree − settlePermits (票 06 退役) = 105 键 (逐键同序) */
    public static final List<String> WRITABLE_ADMIN = List.of(
            "customers", "suppliers", "projects", "dailyDrafts", "invoices", "receivables",
            "settleApplies", "settleBills", "urgeLogs", "reimbursements",
            "shortLoans", "bankAccounts", "bankFlows", "costs", "invoiceMatrix", "custMap",
            "contracts", "depts", "staff", "employees", "hrChanges", "messages", "workflows",
            "flowForms", "flowDefs", "flowInsts", "flowAgents", "flowTpls", "customFields",
            "channels", "DICT", "expTree", "expMap", "coAccounts", "salaryBase", "payGrades",
            "payItems", "examQuestions", "examPapers", "examSheets", "kbDocs", "kbCases",
            "kbReads", "trainTrainers", "trainPlans", "adminResources", "adminBookings",
            "onboardTasks", "assetItems", "assetLogs", "adminItems", "adminStock", "adminSeals",
            "adminSealLogs", "adminVisits", "payChanges", "salaryMonthly", "payslips",
            "attRules", "attStaff", "attRecords", "attMonthly", "annualLeave", "parentalLeave",
            "attPunches", "attGroups", "hrPosts", "leaveTypes", "leaveBalances", "empExternal",
            "profileChanges", "certRequests", "leaveRequests", "hireJobs", "hireCands",
            "siRecords", "siPolicies", "annualRules", "hrConfig", "siLogs", "hrDocs",
            "hrDocReads", "trainCourses", "trainClasses", "trainRecords", "perfCycles",
            "perfRecords", "shiftTypes", "shiftPlans", "rdProjects", "rdStaff", "rdNonDev",
            "workdays", "bankRules", "bankBatches", "flowMatches", "payrollPays", "vouchers",
            "acctPeriods", "acctOpenings", "acctAllocations", "rdAlloc", "rdDocs", "rdShare",
            "rdExtra");

    /** supplier 自助写表清单 (抓包 login-supplier-s0030.json 的 10 键, 同序) */
    public static final List<String> WRITABLE_SUPPLIER = List.of(
            "suppliers", "dailyDrafts", "settleApplies", "settleBills", "messages",
            "flowInsts", "flowAgents", "kbCases", "kbReads", "adminBookings");

    /** 其余 8 个基线: 业务清单未裁决前返回空集 (§5-D2), 前端不消费该键 */
    public static final List<String> WRITABLE_NONE = List.of();

    /** 10 条数据范围基线 (抓包 sysadmin-roles.json bases 同序); scope 收 PermissionConstants.SCOPE_ALL 单源 (PMD AvoidDuplicateLiterals) */
    public static final List<BaseRow> BASES = List.of(
            new BaseRow("business", "商务专员", PermissionConstants.SCOPE_ALL, true),
            new BaseRow("pm", "项目经理", "mine", false),
            new BaseRow("pdirector", "项目总监", PermissionConstants.SCOPE_ALL, true),
            new BaseRow("bdirector", "商务总监", PermissionConstants.SCOPE_ALL, true),
            new BaseRow("gm", "总经办", PermissionConstants.SCOPE_ALL, true),
            new BaseRow("odirector", "运营总监", PermissionConstants.SCOPE_ALL, true),
            new BaseRow("hr", "人事", PermissionConstants.SCOPE_ALL, false),
            new BaseRow("finance", "财务", PermissionConstants.SCOPE_ALL, true),
            new BaseRow("supplier", "供应商", "self", false),
            new BaseRow("employee", "员工", "mine", false),
            new BaseRow("admin", "管理员", PermissionConstants.SCOPE_ALL, true));

    /** 管理员角色 code (resolved.menus 出 ["*"], can 需补 ADMIN_EXTRA_CAN) */
    public static final String ADMIN_ROLE = "admin";

    /** SYS-0105 未知键列表分隔符 (照 ProjectConstants.SEP_DUNHAO 同值分域) */
    public static final String SEP_DUNHAO = "、";

    /** sys_field_data 载体列的 @Param 名 (与原生 SQL #{} 占位符同名) */
    public static final String FIELD_PARAM_BIZ_OBJECT = "bizObject";
    public static final String FIELD_PARAM_BIZ_ID = "bizId";

    /** sysadmin. 载体命名空间前缀 (SystemConstants.STORE_* 家族共用; 权限权威数据不对消费域开放,
     *  载体写门面 SysFieldCarrierWriteService 以此拦越界) */
    public static final String STORE_PREFIX = "sysadmin.";

    /**
     * menuTree 的抓包行序 (system-bootstrap.json 原样, 即原站 sys_menu 插入序; M2 起 sys_menu 无 M31 行,
     * 序表 55 键存量保留兜历史序, 未用键自然跳过)。
     * ord 既不是排序键 (例: M20/G4 排在 G2 段内、M81 ord=40 排在末尾), 故以此代理键序表定序。
     */
    public static final List<String> MENU_TREE_PROXY_ORDER = List.of(
            "G1", "M01", "M02", "M03", "M04", "M05", "M06", "M07",
            "G2", "M10", "M11", "M12", "M13", "M14", "M15", "M16", "M17", "M18", "M19", "M20",
            "G3", "M30", "M31", "M32", "M22", "M23",
            "G4", "M40", "M41", "M42", "M43", "M44", "M45", "M46", "M47", "M48", "M49", "M50",
            "M51", "G5", "M60", "M61", "M62", "M63", "M64", "M65",
            "G6", "M70", "M71", "M72", "M73", "M74", "M80", "M81");

    /** 供应商角色 code (writable 唯一另有清单的基线) */
    public static final String SUPPLIER_ROLE = "supplier";

    /** 权限点: 用户维护四点 (@PreAuthorize 读闸两处按生成器口径保字面量, 不收) */
    public static final String USER_CREATE_POINT = "system:user:create";
    public static final String USER_UPDATE_POINT = "system:user:update";
    public static final String USER_TOGGLE_POINT = "system:user:toggle";
    public static final String USER_RESET_PWD_POINT = "system:user:reset-password";
    /** 权限点: 角色新建/分配 */
    public static final String ROLE_CREATE_POINT = "system:role:create";
    public static final String ROLE_ASSIGN_POINT = "system:role:assign";
    /** 权限点: 角色维护树点 can 形 (甲闸刀 2026-11-01): 载体树点 act:role (角色维护与权限配置钮)
     *  的 can 形, 同 team.assign 惯例 —— 矩阵拉平后三总监持 act:role, 与 ROLE_ASSIGN_POINT (若依键,
     *  §5-B10 目录外不可授) 任一命中即可存角色点集, 后端闸与前端 SysPermTab 保存钮 (act:role) 对齐 */
    public static final String ROLE_ASSIGN_CAN_POINT = "role";
    /** 角色点集端点 url (±diff 留痕 request_url) */
    public static final String ROLE_POINTS_URL = "/api/sysadmin/role-points";
    /** mapper 参数名: 部门 id CSV (工作汇报部门范围校验) */
    public static final String PARAM_DEPT_IDS_CSV = "idsCsv";
    /** 角色点集 ±diff 留痕 (甲闸刀 2026-11-01, 经 SysadminFormat.operParam 入 sys_oper_log):
     *  字段词 = 角色名(code); 移除/新增前缀 + 顿号键列, 空侧落空串 */
    public static final String FMT_POINTS_FIELD = "权限点·%s(%s)";
    public static final String FMT_POINTS_DIFF_REMOVED = "移除 %s";
    public static final String FMT_POINTS_DIFF_ADDED = "新增 %s";
    /** 权限点: 角色字段 ACL 覆盖行保存 (FA4; 照 sysadmin 点位词表 system:role:* 族, 目录登记随 FA5 界面批) */
    public static final String ROLE_FIELD_ACL_POINT = "system:role:field-acl";

    /** 注: 定时任务权限点 {@code sysadmin.job} 不住本类, 在 common/job/JobConstants.JOB_MANAGE_POINT ——
     *  JobAdminController 在内核包, 放本类 = 内核反向 import 业务域 (跨域 import 纪律拦)。 */

    /** 权限点: 账号组织数据域配置 (B 刀 §12, 树点 act:sysadmin.datascope 的 can 形, 同 team.assign
     *  惯例; 树点值与 V166 迁移 / seed auth.sql §3 同源, 双写对账 server.fast.perm-dir-dual-write) */
    public static final String USER_DATA_SCOPE_POINT = "sysadmin.datascope";
    /** 树点原样词形 (sys_menu.perms / seed 载体) */
    public static final String USER_DATA_SCOPE_TREE_POINT = "act:sysadmin.datascope";
    /** 数据域配置端点 url (操作留痕 requestPath) */
    public static final String USER_DATA_SCOPE_URL = "/api/sysadmin/user-data-scope";


    /** 权限点: 岗位对应角色维护 (刀2 联动 2026-11-01): 载体树点 act:org.position.role (V191,
     *  挂 page:hrorg 下) 的 can 形, 同 team.assign / role 惯例 —— 写闸词形与 sync-config
     *  addPoints 授予总经办同词; 仅管理员+总经办持有 (任务计划刀2 节) */
    public static final String POST_ROLE_POINT = "org.position.role";
    /** 岗位映射维护端点 url (留痕 request_url) */
    public static final String POST_ROLE_URL = "/api/org/position/role";
    /** 岗位→角色联动换绑留痕 (刀2, 经 SysadminFormat.operParam): 字段词带来源
     *  (异动单号/花名册编辑/入职办理/岗位合并/账号绑定), ±diff 双落 sys_oper_log + 载体 logs */
    public static final String FMT_POST_ROLE_FIELD = "角色·岗位联动(%s)";
    /** 映射维护留痕字段词 (岗位名入词, 行自含哪个岗位) */
    public static final String FMT_POST_ROLE_MAP_FIELD = "对应角色·%s";
    /** 无账号员工联动行: 只记日志不换绑 (设计点 5), 目标角色词后缀标注真实状态 */
    public static final String FMT_POST_ROLE_NO_ACCOUNT = "%s（无账号未联动）";
    /** 联动换绑 sys_oper_log 资源 url (有账号, 与 user-update 换绑同资源口径) */
    public static final String FMT_POST_ROLE_USER_URL = "/api/sysadmin/users/%d";
    /** 无账号联动行资源 url (hros 员工资源口径) */
    public static final String FMT_POST_ROLE_EMP_URL = "/api/personnel/employee/%d";

    /**
     * 两代菜单键投影表 (gen-1 载体/若依键 → 现 web IA 键; P1 修刀 2026-10-30)。hros 并入的 web 键位
     * 两代演进 (并入改名 + M1 菜单合一 d632f436) 后, 载体与 sys_menu 仍持 gen-1 键
     * (menu:hrorg/attend/hrhire…), 无投影时非 admin 的人事中心入口全灭、路由守卫弹回
     * (权限四域测试 2026-10-30 P1)。只收「现 IA 有页」的十键; hrtrain/hrperf/hrdoc/hrservice/hrwecom
     * 与行政台账四页无新页不投 (键留原样成死键, API 仍由 act 点闸); payroll 同名直通「薪酬管理」不投;
     * payslip (发放, 管理侧) 无旧键来源不投 —— 员工自观工资条在门户 menu:my-payslip / app, 不经此表放大。
     * personnelrel → personnel: 员工关系容器并组员工管理 (2026-11-05), 旧运行期授权键投影到新容器键。
     */
    public static final Map<String, String> LEGACY_MENU_KEYS = Map.of(
            "hrorg", "org",
            "hr", "personnel",
            "attend", "attendance",
            "hrleave", "attendance",
            "hrshift", "attendance",
            "hrhire", "recruitment",
            "hrtodo", "approval",
            "hrstat", "stats",
            "hrsi", "social",
            "personnelrel", "personnel");

    private SysadminConstants() {
    }

    /** menuTree 代理键 → 抓包行序秩 (未登记键排末尾, 按 id 自然序) */
    public static int menuTreeRank(String proxyId) {
        int idx = MENU_TREE_PROXY_ORDER.indexOf(proxyId);
        return idx < 0 ? MENU_TREE_PROXY_ORDER.size() : idx;
    }

    /** sysadmin 域域名标识 (历史聚合 contributor 期登记, 仅排障语义) */
    public static final String DOMAIN = "sysadmin";

    /** base 命中基线目录; 自定义角色可指定任一基线 (pa → employee) */
    public static BaseRow baseOf(String code) {
        return BASES.stream().filter(b -> b.code().equals(code)).findFirst().orElse(BASES.get(9));
    }
}
