import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * permission-policy.json 生成器 —— 结构层「编译产物」的生产线 (设计稿 §3.2)。
 *
 * <p>用法 (仓库根目录, JDK 单文件源码启动, 零依赖):</p>
 * <pre>
 *   java tools/GenPermissionPolicy.java          # 生成并落盘 src/main/resources/permission-policy.json
 *   java tools/GenPermissionPolicy.java --check  # 不落盘, 与磁盘上的文件逐字节比对, 漂移则退出码 1
 * </pre>
 * <p>PermissionPolicyFreshTest 走 --check, 所以「改了注解没重跑生成器」在 mvn verify 里就红。</p>
 *
 * <p>四类输入全部取自本仓现存代码, 不手抄:</p>
 * <ul>
 *   <li>A 读键: 全仓所有 {@code @PolicyKey(keys = {...})} 注解的键并集 (B9b 聚合退役翻面:
 *       原判定「BootstrapContributor 实现类」随聚合删除改为扫注解本体 —— 现挂点 = 各域 GET
 *       读端点响应壳 record (ArchUnit 钉 B 必挂) + 带 @Masked 的 View 类, 键集天然同一)</li>
 *   <li>A2 字段登记 (B1b): 带 {@code @Masked} 字段的 View 类 —— 类级 {@code @PolicyKey} 定读键,
 *       字段级 {@code @Masked(态, category)} 定格 (hide/mask/visible 三栏 + categories)</li>
 *   <li>B 写点: 控制器方法上的 {@code @RequiresPoint({...})}, 以及既有 {@code @PreAuthorize("@perm.has('x')")}</li>
 *   <li>C 词表: 豁免表 / 项目连带键 —— 首版是判过口径的手写常量 (设计稿允许「注解化随批 2」),
 *       由金矩阵与 audit 逐键钉住; keep 例外 / 客户可见基线两节 FA3 刀 2 退役, 语义由基线默认
 *       seed 行 (db/migration V45) 吸收, 不再是本生成器的产物</li>
 * </ul>
 */
public final class GenPermissionPolicy {

    private static final Path POLICY = Path.of("src/main/resources/permission-policy.json");
    private static final Path SOURCES = Path.of("src/main/java");

    /** 常量表 {类短名: {字段: 值}}, 收 *Constants/*Keys/*Texts —— 2026-10-11 权限点收编域常量后,
     *  @RequiresPoint 出现常量引用形态, 生成器必须解析得出真值 (查不到即炸, 防静默丢点);
     *  审计覆盖刀 (2026-10-31) 加收 *Texts: 写映射路径也有常量引用形态 (PersonnelDetailTexts.PATH_*) */
    private static final Map<String, Map<String, String>> CONSTANTS = scanConstants();

    private static Map<String, Map<String, String>> scanConstants() {
        Map<String, Map<String, String>> out = new HashMap<>();
        try (var stream = Files.walk(SOURCES)) {
            stream.filter(Files::isRegularFile).filter(p -> {
                String n = p.getFileName().toString();
                return n.endsWith("Constants.java") || n.endsWith("Keys.java") || n.endsWith("Texts.java");
            }).forEach(p -> {
                try {
                    String src = Files.readString(p);
                    String cls = p.getFileName().toString().replace(".java", "");
                    Map<String, String> fields = new LinkedHashMap<>();
                    Matcher f = Pattern.compile("public static final String (\\w+) = \"([^\"]+)\"").matcher(src);
                    while (f.find()) {
                        fields.put(f.group(1), f.group(2));
                    }
                    out.put(cls, fields);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    /** 批 1 现状抄录: 24 键人人可读 (键级 readRoles 收敛随批 4 的 scope 一起评审), 故 readRoles 全为 ["*"] */
    private static final List<String> READ_ROLES_ALL = List.of("*");
    /**
     * 键级读白名单 (2026-11-07 从严刀 D3②b 落地, 用户拍板): readRoles 非 ["*"] 的键 —— 白名单
     * 方向 (名单外整键不发, 与 denyBases 黑名单相反, 新增角色默认不给)。
     *
     * <p>coAccounts/bankFlows: 对公账户 (银行账号明文) 与银行流水全量, 只给财务与管理员加
     * 三位总监 (bdirector/gm/odirector) —— 名单 = 持有 /bank、/coacct、/exptree 页面点的
     * 全部角色 (seed role 1/5/7/8/12), 页面与数据同口径; 其余基线整键不发 (看板/归集两处
     * 消费改吃 finCashExpense 聚合键与 settleBills.flowMatched, 同批落地)。</p>
     *
     * <p>固资数据权限刀 (2026-12-17 用户拍板): 资产四键 readRoles 从 * 收敛到白名单
     * admin/gm/bdirector/odirector/pdirector/hr + 新预置角色 assetadmin (名单 = seed 载体持
     * menu:assets 的全部角色); 其余基线 (employee/business/pm/supplier/finance/
     * pa) 整键不发, 普通员工自见走 assetSelf (自助身份闸, 键维持 *); pdirector 2026-12-21 补进
     * (生产运营总监 role_key = pdirector, dev 项目总监同键 —— 两边都放开, 用户拍板)。
     * assetWarn 是配置面但键级属资产域四键, 名单随同批收紧 (行裁不裁是域内闸口径, 与键级名单正交)。</p>
     */
    private static final Map<String, List<String>> READ_ROLES = Map.of(
            "coAccounts", List.of("finance", "admin", "bdirector", "gm", "odirector"),
            "bankFlows", List.of("finance", "admin", "bdirector", "gm", "odirector"),
            "assetItems", List.of("admin", "gm", "bdirector", "odirector", "pdirector", "hr", "assetadmin"),
            "assetLogs", List.of("admin", "gm", "bdirector", "odirector", "pdirector", "hr", "assetadmin"),
            "assetRepairs", List.of("admin", "gm", "bdirector", "odirector", "pdirector", "hr", "assetadmin"),
            "assetWarn", List.of("admin", "gm", "bdirector", "odirector", "pdirector", "hr", "assetadmin"));
    /**
     * 批 2 落地: 整键拦除 —— employee 基线 × customers/custMap (员工自助面不需要知道客户是谁;
     * SRC EMPLOYEE_DENY 戒律: 菜单藏了数据也不能发)。§11-2 实况: seed 直接挂 employee 的 5 账号
     * + pa 基线 3 账号 (baseOf 归 employee) + 无角色回落 (RoleViewService.NO_ROLE 同 employee)。
     *
     * <p>B4 落地 (bootstrap退役计划 §一, 用户裁决「PM 不允许看客户主档/客户列表, 绝对不允许」):
     * pm 基线同入拦除名单 —— 前端页面闸 (pm 点集无 menu:customers/page:customer) 只管页面,
     * 数据层此前 customers 键对 PM 照发全量; B3 项目域断奶 customers 后 (顺序红线), 读链整键
     * 拦死。域级 deny 无运行时配置面 (分工=逻辑代码化), 改词表 + --check + 重建即生效。</p>
     */
    private static final Map<String, List<String>> DENY_BASES = Map.ofEntries(
            Map.entry("customers", List.of("employee", "pm")),
            Map.entry("custMap", List.of("employee", "pm")),
            // ticket 03 (2026-12-25): 询报价记录属客户侧报价与未成交记录, 执行侧 PM/员工/人事/供应商整键不发
            Map.entry("inquiries", List.of("employee", "pm", "supplier", "hr")),
            // ticket 06 (2026-12-25): 历史计价台账对员工/供应商/人事整键不发; PM 可读但服务内仅裁执行侧记录
            Map.entry("pricingHistory", List.of("employee", "supplier", "hr")),
            // KB3 (2026-10-19): 公司资料内部资料供应商不给 (oa-src 先例; V66 收回授勾同批,
            // 数据层 denyBases 与载体/sys_role_menu 双轨同判; 门户 sid 会话 selfNarrowed 恒不发)
            Map.entry("kbfiles", List.of("supplier")),
            // 2026-12-22 规章制度权限改造: 分配选项读键 (启用角色 + 用户直接角色映射) 同 kbfiles 内部口径
            Map.entry("kbfileAssignOptions", List.of("supplier")),
            // 公司资料树 (任务计划 2026-12-16 S1): 独立新资料区同 kbfiles 口径 —— 全内部角色可读,
            // 供应商不给 (菜单外闸 + 读键 denyBases 两道, 不加第三轨)
            Map.entry("kbfiletree", List.of("supplier")),
            // 任务中心 (2026-10-30): 内部待办与供应商无关, 门户基线整键不发 (统计卡一并置空)
            Map.entry("task", List.of("supplier")),
            // 工作汇报 (V203): 内部汇报与绩效统计和供应商无关, 门户基线整键不发 (上下文一并置空)
            Map.entry("report", List.of("supplier")),
            // 基地域 (V219): 内部基地/任务与供应商无关, 门户基线整键不发 (五键同批;
            // baseReport 随 D0 开支报表退役 2026-11-10 出名单)
            Map.entry("baseInfo", List.of("supplier")),
            Map.entry("baseTask", List.of("supplier")),
            Map.entry("baseTaskView", List.of("supplier")),
            Map.entry("baseTaskDaily", List.of("supplier")),
            Map.entry("baseTaskSettle", List.of("supplier")),
            // 填报总览/点结对账 (V238): 基地任务量数据与供应商无关, 随域五键同口径整键不发
            Map.entry("baseFillOverview", List.of("supplier")),
            Map.entry("baseSettleRecon", List.of("supplier")),
            // 单格修改历史 (V239): base_task_daily_log 留痕同域, 随域键同口径整键不发
            Map.entry("baseTaskDailyLog", List.of("supplier")),
            // 基地经营 (V451 ticket 01 + V453 ticket 02 + V469 ticket 10 + V471 ticket 11): 可见基地/花名册/范围/基地考勤/基地支出/AP付款待办，供应商门户整键不发
            Map.entry("baseOperatingBases", List.of("supplier")),
            Map.entry("baseOperatingRoster", List.of("supplier")),
            Map.entry("baseOperatingUserScope", List.of("supplier")),
            Map.entry("baseOperatingAttGroups", List.of("supplier")),
            Map.entry("baseOperatingAttGroup", List.of("supplier")),
            Map.entry("baseOperatingAttShifts", List.of("supplier")),
            Map.entry("baseOperatingAttSchedules", List.of("supplier")),
            Map.entry("baseOperatingAttScheduleLeaves", List.of("supplier")),
            Map.entry("baseOperatingAttSchedulePlans", List.of("supplier")),
            Map.entry("baseOperatingAttMatrix", List.of("supplier")),
            Map.entry("baseOperatingAttDailyAdjustLogs", List.of("supplier")),
            Map.entry("baseOperatingAttMonthlies", List.of("supplier")),
            Map.entry("baseOperatingAttMonthly", List.of("supplier")),
            Map.entry("baseOperatingExpenseCategories", List.of("supplier")),
            Map.entry("baseOperatingExpenses", List.of("supplier")),
            Map.entry("baseOperatingExpenseDetail", List.of("supplier")),
            Map.entry("baseOperatingExpenseApTodo", List.of("supplier")),
            // 基地经营任务、考勤并排核对与版本化量结 (V457 ticket 04): 供应商门户整键不发
            Map.entry("baseOperatingTasks", List.of("supplier")),
            Map.entry("baseOperatingTaskOptions", List.of("supplier")),
            Map.entry("baseOperatingTaskDetail", List.of("supplier")),
            Map.entry("baseOperatingTaskRecon", List.of("supplier")),
            Map.entry("baseOperatingTaskDailyLogs", List.of("supplier")),
            Map.entry("baseOperatingSelfTasks", List.of("supplier")),
            Map.entry("baseOperatingSelfTaskDailyLogs", List.of("supplier")),
            // 基地内部结算月单与更正留痕 (V459 ticket 05): 供应商门户整键不发
            Map.entry("baseOperatingInternalSettlements", List.of("supplier")),
            Map.entry("baseOperatingInternalSettleOptions", List.of("supplier")),
            Map.entry("baseOperatingInternalSettleDetail", List.of("supplier")),
            Map.entry("baseOperatingInternalSettleLogs", List.of("supplier")),
            // 基地薪酬 (ticket 07): 供应商门户整键不发
            Map.entry("baseOperatingPayrollItems", List.of("supplier")),
            Map.entry("baseOperatingPayrollTemplates", List.of("supplier")),
            Map.entry("baseOperatingPayrollTemplateOptions", List.of("supplier")),
            Map.entry("baseOperatingPayrollTemplate", List.of("supplier")),
            Map.entry("baseOperatingPayrollGroupOptions", List.of("supplier")),
            Map.entry("baseOperatingPayrollAttGroupOptions", List.of("supplier")),
            Map.entry("baseOperatingPayrollGroup", List.of("supplier")),
            Map.entry("baseOperatingPayrollArchives", List.of("supplier")),
            Map.entry("baseOperatingPayrollArchiveGrid", List.of("supplier")),
            Map.entry("baseOperatingPayrollArchive", List.of("supplier")),
            Map.entry("baseOperatingPayrollMonthlies", List.of("supplier")),
            Map.entry("baseOperatingPayrollMonthly", List.of("supplier")),
            Map.entry("baseOperatingPayrollMonthlyGrid", List.of("supplier")),
            Map.entry("baseOperatingPayrollMonthlyEditLog", List.of("supplier")),
            Map.entry("baseOperatingPayrollMonthlyStats", List.of("supplier")),
            Map.entry("baseOperatingPayrollOpLogs", List.of("supplier")),
            Map.entry("baseOperatingPayrollPerfRules", List.of("supplier")),
            Map.entry("baseOperatingPayrollPerfRuleLogs", List.of("supplier")),
            Map.entry("baseOperatingPayrollPerfSnapshot", List.of("supplier")),
            Map.entry("baseOperatingPayrollSlipBatches", List.of("supplier")),
            Map.entry("baseOperatingPayrollSlipBatch", List.of("supplier")),
            Map.entry("baseOperatingPayrollSlipCandidates", List.of("supplier")),
            Map.entry("baseOperatingPayrollSlipFeedbacks", List.of("supplier")),
            Map.entry("baseOperatingPayrollSlipStats", List.of("supplier")),
            Map.entry("baseOperatingPayrollPayBatches", List.of("supplier")),
            Map.entry("baseOperatingPayrollPayBatch", List.of("supplier")),
            Map.entry("baseOperatingPayrollPayCandidates", List.of("supplier")),
            // 基地经营微调与经营台账 (V473 ticket 12): 供应商门户整键不发
            Map.entry("baseOperatingAdjustments", List.of("supplier")),
            Map.entry("baseOperatingLedger", List.of("supplier")),
            // 需求管理 (V273/V274, 2026-11-19): 内部需求与绩效评价和供应商无关, 门户基线整键不发
            // (demandStats 统计键随切片5 端点落地, 三键同口径)
            Map.entry("demand", List.of("supplier")),
            Map.entry("demandDetail", List.of("supplier")),
            Map.entry("demandStats", List.of("supplier")),
            // 结算记录按发起人隔离 (2026-12-14): 内部发起人/待办视图与供应商无关, 门户基线整键不发
            Map.entry("mySettleApplies", List.of("supplier")),
            // 数据域页签权限 (2026-12-17): 项目页签读口, 门户基线整键不发 (结算月报读口 ticket 06 已下线)
            Map.entry("projectTabs", List.of("supplier")),
            // 客户结算与聚合读口 (2026-12-18): 内部结算/客户金额与供应商无关, 门户基线整键不发
            Map.entry("settleCustomer", List.of("supplier")),
            Map.entry("settleProjectSummary", List.of("supplier")),
            Map.entry("settleBizSummary", List.of("supplier")),
            // 客户结算月份列表读口 (2026-12-22 客户对账改版): 内部结算月份与金额, 门户基线整键不发
            Map.entry("settleCustomerMonths", List.of("supplier")),
            // ticket 06: 项目×月应付/实付只给内部角色 (供应商门户不走项目汇总, 整键不发)
            Map.entry("settlePayableRows", List.of("supplier")),
            // ticket 06: 供应商实际未付余额为内部财务维度; 员工/项目经理/人事不给, 供应商本人走 self 白名单
            Map.entry("settleSupplierBalances", List.of("employee", "pm", "hr")),
            // ticket 07: 逐票结算开票差异/确认快照为客户侧对账数据, 供应商门户整键不发
            Map.entry("reconInvoiceDiffs", List.of("supplier")),
            // ticket 08: 项目月度对账台账/下钻与主体汇总只给内部角色 (供应商门户整键不发)
            Map.entry("reconcileLedger", List.of("supplier")),
            Map.entry("reconcileEntitySummary", List.of("supplier")),
            // ticket 10: 跨月对账异常与待办中心为客户/供应商对账数据, 供应商门户整键不发
            Map.entry("reconcileExceptions", List.of("supplier")),
            // ticket 05: 财务直接费用/待归属/公共费用为内部财务数据, 供应商门户整键不发
            Map.entry("expenses", List.of("supplier")),
            // ticket 07: 项目全期预估与经营核算含客户收入/隐藏利润 (字段级 HIDE), 供应商门户整键不发
            Map.entry("projectForecast", List.of("supplier")),
            // ticket 08: 经营总览/汇总与多维经营分析含客户收入/项目结余/供应商实际未付, 供应商门户整键不发
            Map.entry("operatingOverview", List.of("supplier")),
            Map.entry("operatingAnalysis", List.of("supplier")),
            // ticket 09: 个人经营视图仅本人数据, 供应商门户整键不发
            Map.entry("operatingSavedViews", List.of("supplier")),
            // 审批域读面 (2026-12-22 门户流程节点收口 §3.3): 内部审批候选/流程/待办与供应商无关,
            // 门户基线整键不发 (12 读键同批; 供应商门户不拉候选)
            Map.entry("approvalCandidates", List.of("supplier")),
            Map.entry("approvalBaseCandidates", List.of("supplier")),
            Map.entry("approvalCoAccountCandidates", List.of("supplier")),
            Map.entry("approvalProjectCandidates", List.of("supplier")),
            Map.entry("approvalCustomType", List.of("supplier")),
            Map.entry("approvalDetail", List.of("supplier")),
            Map.entry("approvalFlowDef", List.of("supplier")),
            Map.entry("approvalHandled", List.of("supplier")),
            Map.entry("approvalMine", List.of("supplier")),
            Map.entry("approvalPatchCardUsage", List.of("supplier")),
            Map.entry("approvalRoutes", List.of("supplier")),
            Map.entry("approvalTodo", List.of("supplier")));
    /** 该域 contributor 已在自己域内做完过滤, 链上不再叠 scope (⑦); messages 同口径
     *  (teamMembers/teamAssignableRoles 两键随团队管理退役 2026-11-04 出名单) */
    private static final List<String> SERVER_FILTERED_KEYS = List.of("messages",
            // 需求管理 (V273/V274, 切片2/切片5 读端点): 三视图与统计范围全在 DemandQueryService /
            // DemandStatsService 内做 (mine=submitter / assigned=handler / all 与统计范围=管理点),
            // 收窄链不再裁行
            "demand", "demandDetail", "demandStats",
            // 结算记录按发起人隔离 (2026-12-14): 行集在 SettleMyQueryService 内做
            // (mine=发起人 id 优先 / pending=链上资格 / admin=全量), 收窄链不再裁行
            "mySettleApplies",
            // 数据域页签权限 (2026-12-17): 项目页签五签行裁在 ProjectQueryService 内做 (带点闸),
            // 收窄链不再裁行
            "projectTabs",
            // 客户结算与聚合读口 (2026-12-18): 业务闸/汇总全在 SettleCustomer* 服务内做, 收窄链不再裁行
            "settleCustomer", "settleProjectSummary", "settleBizSummary",
            // 客户结算月份列表 (2026-12-22 客户对账改版): 业务闸/月份范围全在 SettleCustomerMonthsQueryService 内做
            "settleCustomerMonths",
            // ticket 06: 供应商余额行裁/角色范围在服务内做 (供应商 self 由 SELF_PASS_KEYS + sup 行谓词兜底)
            "settleSupplierBalances",
            // ticket 08: 开票主体/打款主体独立汇总行裁与角色金额可见性在服务内做
            "reconcileEntitySummary",
            // ticket 08: 多维经营分析维度行/趋势/异常行裁与角色金额可见性在服务内做
            "operatingAnalysis",
            // ticket 09: 个人经营视图按会话用户 id 在服务内隔离
            "operatingSavedViews",
            // 基地经营 (V451 ticket 01 + V453 ticket 02 + V457 ticket 04 + V469 ticket 10 + V471 ticket 11): 基地访问范围与功能权限由服务端严格校验
            "baseOperatingBases", "baseOperatingRoster", "baseOperatingUserScope",
            "baseOperatingAttGroups", "baseOperatingAttGroup", "baseOperatingAttShifts",
            "baseOperatingAttSchedules", "baseOperatingAttScheduleLeaves", "baseOperatingAttSchedulePlans",
            "baseOperatingAttMatrix", "baseOperatingAttDailyAdjustLogs",
            "baseOperatingAttMonthlies", "baseOperatingAttMonthly",
            "baseOperatingExpenseCategories", "baseOperatingExpenses", "baseOperatingExpenseDetail",
            "baseOperatingExpenseApTodo",
            "baseOperatingTasks", "baseOperatingTaskOptions", "baseOperatingTaskDetail",
            "baseOperatingTaskRecon", "baseOperatingTaskDailyLogs",
            "baseOperatingSelfTasks", "baseOperatingSelfTaskDailyLogs",
            "baseOperatingInternalSettlements", "baseOperatingInternalSettleOptions",
            "baseOperatingInternalSettleDetail", "baseOperatingInternalSettleLogs",
            "baseOperatingPayrollItems", "baseOperatingPayrollTemplates", "baseOperatingPayrollTemplateOptions",
            "baseOperatingPayrollTemplate", "baseOperatingPayrollGroupOptions", "baseOperatingPayrollAttGroupOptions",
            "baseOperatingPayrollGroup", "baseOperatingPayrollArchives", "baseOperatingPayrollArchiveGrid",
            "baseOperatingPayrollArchive", "baseOperatingPayrollMonthlies", "baseOperatingPayrollMonthly",
            "baseOperatingPayrollMonthlyGrid", "baseOperatingPayrollMonthlyEditLog",
            "baseOperatingPayrollMonthlyStats", "baseOperatingPayrollOpLogs",
            "baseOperatingPayrollPerfRules", "baseOperatingPayrollPerfRuleLogs",
            "baseOperatingPayrollPerfSnapshot",
            "baseOperatingPayrollSlipBatches", "baseOperatingPayrollSlipBatch",
            "baseOperatingPayrollSlipCandidates", "baseOperatingPayrollSlipFeedbacks",
            "baseOperatingPayrollSlipStats", "baseOperatingPayrollPayBatches",
            "baseOperatingPayrollPayBatch", "baseOperatingPayrollPayCandidates",
            "baseOperatingAdjustments", "baseOperatingLedger");
    /**
     * 批 4 落地: scope=mine 逐键 —— 行范围谓词生效的读键 (§7), 三类:
     * ① 项目主键行裁 (memberHas 判显示名): projects;
     * ② projectScopeKeys 连带 (proj ∈ 可见项目集): 6 键 —— 与 PROJECT_SCOPE_KEYS 同词表,
     *    衍生行无 proj 列即无连带判据, 两名单必须一致 (生成器底部校验);
     * ③ 跨 PM 聚合整键不发: settleBills/urgeLogs (SRC :424 注释: 不属于 PM 的
     *    数据范围, 发了反而误导) —— 谓词种类登记在 ScopeRules.MINE_DROP_KEYS, 不进 policy。
     * 构造期闸 (BootstrapNarrower) 保证 scope=mine 键必被 ScopeRules 认识; scope=self 键级
     * 白名单仍待「供应商主站可见性」裁决, 出现即启动失败。
     */
    private static final List<String> MINE_KEYS = List.of(
            "projects",
            "contracts", "settleApplies", "reimbursements", "receivables", "invoices", "costs",
            // 客户回款到账记录 (reconcile ticket 05): 行带 proj 走项目并集裁行
            "receipts",
            "settleBills", "urgeLogs",
            // 看板后台化 (2026-11-07): 实付支出聚合键, 行带 proj 走连带裁 (mine 档非项目行不发)
            "finCashExpense",
            // 统一业务时间线 (ticket 02): 行带 projectCode/projectCodes 走连带裁; 供应商走 self 白名单
            "bizTimeline",
            // ticket 06: 项目×月供应商应付/实付/未付清 (行带 proj 走 RowProjView 项目并集裁)
            "settlePayableRows",
            // ticket 07: 逐票结算开票差异 (行带 proj 走 RowProjView 项目并集裁; 服务内再裁非金额身份)
            "reconInvoiceDiffs",
            // ticket 08: 项目月度对账台账/下钻行 (行带 proj 走 RowProjView 项目并集裁)
            "reconcileLedger",
            // ticket 10: 跨月对账异常与待办中心行 (行带 proj/projectCodes 走项目并集裁)
            "reconcileExceptions",
            // ticket 06: 历史计价台账行 (行带 RowProjView 项目编号走项目并集裁; 服务内按角色裁客户侧)
            "pricingHistory",
            // ticket 05: 费用行集 (行带 project 走 RowProjView 项目并集裁; 待归属/公共仅 scope=all 可见)
            "expenses",
            // ticket 07: 项目全期预估与经营核算行 (行带 proj 走 RowProjView 项目并集裁)
            "projectForecast",
            // ticket 08: 经营总览项目行 (行带 proj 走 RowProjView 项目并集裁行; 汇总端点同键服务内裁项目)
            "operatingOverview");

    /**
     * bases 写 "*" (任何登录身份可写) 且**不进 WARN 清单**的端点, 两类:
     * ① 会话与自助链 —— 权限点在「还没有身份」或「身份就是来建会话的」时无从判起
     *   (批 1 六条, 上线线 L14 收口一条: /api/file/upload 不是自助链, 它是六个业务域共用的
     *   落盘通道, 已改由控制器上的 @RequiresPoint 六点任一命中判定, 故从此名单移出);
     * ② 批 3 并轨评审新增的域内有意不设闸端点 —— /api/msg/read-all 是「读自己的消息」
     *   个人自助动作, 全员语义 (上线线 L08 的 /api/msg/read 单条已读同族同语义,
     *   闸在「只动自己的行」)。
     *
     *   <p>FX6 (2026-10) 翻案留痕: /api/flow/approve、/api/flow/reject、/api/flow/urge
     *   曾在此名单 (原判「审批授权由链内节点定义承载, 挂功能点是伪造第二道授权模型」),
     *   现按任务计划 FX6 摘出, 三端点统一挂 flow:act (V14 sys_menu 222 审批办理) ——
     *   登录即可审批/催办是越权与骚扰通道; 链内节点校验 (FLW-0004/0007 等) 仍是真业务闸,
     *   两道闸语义不同不互代。</p>
     *
     *   <p>审批解耦刀 (2026-10-29) 再翻案并扩面: 用户拍板「审批流与权限系统解耦, 指派即授权」,
     *   hros 审批流转面八端点 (/api/approval/form/*, 老 flow 域后继) 入本名单 —— 发起闸
     *   APR-1094 + 节点指派闸 APR-1030 族是真闸, 功能点 apply/review 是第二道授权模型
     *   (sys_menu 点行清理另立刀); 催办骚扰面由「仅发起人 APR-1089」挡。附件审批专用口
     *   /api/file/upload-approval 同批入列 (biz 服务端固定, 登录即可传, 读侧 kbfile 同款)。</p>
     */
    private static final List<String> NO_GATE_PATHS = List.of(
            "/api/auth/login", "/api/auth/logout", "/api/auth/password",
            "/api/portal/login", "/api/portal/activate",
            "/api/msg/read", "/api/msg/read-all",
            "/api/kbfile/delete",
            // 公司资料树 S2 (2026-12-16): 删目录文件双语义 (删自己无需点/删他人要 kbfile.deleteAny),
            // 与 /api/kbfile/delete 同口径, 方法内动态判 (KbTreeValidator.requireFileDeleteAllowed)
            "/api/kbfile/tree-file-remove",
            // 公司资料树根目录密码 (2026-12-17 追加): set/clear 创建人或 admin 动态判 (KbTreeValidator.
            // requirePwdManageAllowed), unlock 登录即可但拒 supplier (KbDirWriteService.dirUnlock);
            // 均无静态功能点 → 不挂 @RequiresPoint, 照 tree-file-remove 走本名单
            "/api/kbfile/dir-set-pwd",
            "/api/kbfile/dir-clear-pwd",
            "/api/kbfile/dir-unlock",
            "/api/push/bind",
            // app 刀三 (2026-10-26): 登出解绑自己的 CID —— 与 bind 同族自助语义, 闸在「只删自己的行」
            "/api/push/unbind",
            // hros 沙箱并入 (2026-10-26): 门户入职登记表匿名提交 —— 一次性 token 即凭证
            // (候选人无会话), token 三态与必填校验全在 PersonnelEntryFormWriteService 内 (PER-1084~1087)
            "/api/portal/entry/{token}",
            // 审批解耦刀 (2026-10-29): 流转面八端点指派即授权 + 审批附件登录上传口 (见上注)
            "/api/approval/form/apply", "/api/approval/form/approve", "/api/approval/form/reject",
            "/api/approval/form/undo", "/api/approval/form/urge", "/api/approval/form/resubmit",
            "/api/approval/form/transfer",
            "/api/file/upload-approval",
            // 任务中心 (2026-10-30): 发起/编辑/完成/撤回四端点不挂功能点 —— 用户拍板「任何人可向
            // 任何人发起」, 谁能动某条任务由当事人业务闸判 (initiator_id/assignee_id), admin 不免;
            // 与审批解耦刀「指派即授权」同口径 (TaskWriteService 类注释)
            "/api/task/dispatch", "/api/task/edit", "/api/task/complete", "/api/task/retract",
            // 工作汇报 (V203): 提交/保存默认配置两写端点不挂功能点 —— 全员填报, 端点只动
            // 会话人自己的行 (submit 落会话人名下, receiver-cfg 存自己的配置), 当事人业务闸
            // 是真闸; 附件汇报专口 /api/file/upload-report 照 approval 专口同批入列
            "/api/work-report/submit", "/api/work-report/receiver-cfg", "/api/file/upload-report",
            // 基地日报 (V219): 在册成员自填 + 任务负责人代改, 当事人业务闸是真闸
            // (BaseAccessValidator.requireDailyAuthor + checkDaily 在册/未结月校验), 照任务中心同口径
            "/api/base/task/daily",
            // 客户结算保存 (2026-12-18): 业务闸 requireBizViewer (biz_owners + admin) 在 service,
            // 不新增权限点; 读口/写口同口径, 供应商会话服务闸拒 STL-0039
            "/api/settle/customer-save",
            // 客户结算周期保存 (reconcile ticket 03): 同一客户共用一种周期, 业务闸 requireBizViewer 在 service
            "/api/settle/customer-cycle-save",
            // 客户结算调整归属月 (pricing-monthly-settlement ticket 07): 业务闸 requireBizViewer 在 service
            "/api/settle/customer-move-month",
            // AI 接入刀1 (2026-12-21): 个人密钥自助建/撤两写端点, 全员自助, 闸在「只动会话人自己的行」
            "/api/aiKeys/create", "/api/aiKeys/revoke",
            // AI 基础查询刀 (2026-12-21) 棒①: 客户批量匹配只读口, 权限闸在 ReadGate 读键收窄链
            // (AiAccessValidator, 不可读整键不发 → AI-0008), 非会话写闸面
            "/api/ai/v1/customers/resolve",
            // AI 基础查询刀 (2026-12-21) 棒②: 员工批量匹配只读口, 同客户解析口径
            "/api/ai/v1/employees/resolve",
            // AI 项目预检与批量创建刀 (2026-12-21) 棒①: 项目预检写口, AI Bearer 链鉴权,
            // 业务闸在 AI 层 PointGate.holds(project.create), 非会话写闸面
            "/api/ai/v1/projects/preview",
            // 同刀棒②: 项目批量创建写口, 同预检口径 (AI Bearer 链 + AI 层 project.create 点闸)
            "/api/ai/v1/projects/batch-create",
            // 外部 Agent 需求预检/正式提交 (external agent demand): AI Bearer 链鉴权,
            // 业务闸在 AI 层 PointGate.holds(demand.use), 非会话写闸面
            "/api/ai/v1/demands/preview", "/api/ai/v1/demands/submit",
            // 外部 Agent 经营查询与敏感金额护栏 (operating-accounts ticket 10): 读口复用 OA ReadGate 读键;
            // 确认守卫一律拒绝不写库 (敏感金额须有权人员在 OA 正式确认), 非会话写闸面
            "/api/ai/v1/operating/confirm",
            // 外部 Agent 项目检索 + 商务退回预检/批量执行 (settle-biz-batch-return): AI Bearer 链鉴权,
            // 业务闸在 AI 层 (ReadGate projects / PointGate settle.reject + 快照与幂等), 非会话写闸面
            "/api/ai/v1/projects/resolve",
            "/api/ai/v1/settle/applies/return-preview",
            "/api/ai/v1/settle/applies/return-batch");

    /** 写闸单源收供应商基线的端点 (2026-10-20 拍板: 结算单发起只能由供应商在门户发起,
     *  内部不留主动或代发入口, admin 也不例外); 修数/演示造数 = 门户账号或运行期临时授点 */
    private static final List<String> SUPPLIER_ONLY_PATHS = List.of("/api/settle/bill-generate");

    /** 供应商自己就该看见自己的结算单与报销 (SRC 词表映射本仓键) */
    private static final List<String> MONEY_EXEMPT = List.of(
            "settleApplies", "settleBills", "reimbursements", "flowInsts");
    /**
     * fieldAcl 登记簿单源 = 注解 (B1b, bootstrap退役计划 §七 Q-4): 扫每个带 {@code @Masked}
     * 字段的类 (ArchUnit 钉其必带单键 {@code @PolicyKey}), 键 = 类级 readKey, 格 = 字段 wire 名
     * ({@code @JsonProperty} 改名生效), 态/分类取自注解。手写三 Map (FIELD_HIDE/MASK/VISIBLE)
     * 退役; 死登记 (键指向行内不存在的 wire 名, 如旧 receivables.tax/suppliers.tax) 从根上消失 ——
     * 登记长在字段身上, 不存在「登记了没有的字段」。
     */
    private static final Pattern POLICY_KEY_VIEW =
            Pattern.compile("@PolicyKey\\(\\s*keys\\s*=\\s*(\\{[^}]*\\}|[^)]+)\\)");
    /** @Masked 字段声明: 参数须含全限定态 Masked.Mode.* (排掉 javadoc {@code @Masked(HIDE)} 散文);
     *  后随注解群 (@JsonProperty 改 wire 名) + 组件类型 + 组件名 */
    private static final Pattern MASKED_FIELD = Pattern.compile(
            "@Masked\\(([^)]*Masked\\.Mode\\.\\w+[^)]*)\\)\\s*((?:@\\w+\\s*\\([^)]*\\)\\s*|@\\w+\\s+)*)"
                    + "([\\w.]+(?:\\s*<[^;,)]*>)?\\s+(\\w+)\\s*[,;)])");
    private static final Pattern MASKED_MODE = Pattern.compile("Masked\\.Mode\\.(\\w+)");
    private static final Pattern MASKED_CATEGORY = Pattern.compile("category\\s*=\\s*(?:\"([^\"]*)\"|([A-Za-z]\\w*)\\.(\\w+))");
    private static final Pattern JSON_PROPERTY = Pattern.compile("@JsonProperty\\(\"([^\"]+)\"\\)");

    /** 单格登记: 态 (HIDE/MASK/VISIBLE) + 二级分类 (空串 = 未分类) + 类短名 (冲突检测报错指路) */
    private record Cell(String mode, String category, String cls) {
    }

    /** 读键 {键: 格序} —— 键序 = 首扫序(跨平台确定, 排序口径见 generate()), 格内字段渲染时排序, 输出稳定可逐字节比对 */
    private static final Map<String, Map<String, Cell>> FIELD_REGISTRY = new TreeMap<>();

    /**
     * 一个 View 类的 @Masked 字段登记入册: 键 = 类级 @PolicyKey 单键 (多键即炸, ArchUnit 同钉);
     * 同键同字段跨类重复登记 = 生成器红 (态或分类不一致即冲突; 一致 = 行/详情两视图同格共用,
     * §七-2: 判定键与 Java 类无关, 想要独立开关 = 换 wire 名拆两格)。
     */
    private static void registerMaskedFields(Path file, String src) {
        Matcher first = MASKED_FIELD.matcher(src);
        if (!first.find()) {
            return;  // 剥注释后无真 @Masked 字段声明 (javadoc/报错文案散文) = 与登记簿无关, 跳过
        }
        Matcher pk = POLICY_KEY_VIEW.matcher(src);
        if (!pk.find()) {
            throw new IllegalStateException(file + ": 带 @Masked 字段却没 @PolicyKey (ArchUnit 同判红)");
        }
        List<String> keys = resolveItems(pk.group(1));
        if (keys.size() != 1) {
            throw new IllegalStateException(file + ": @Masked 类的 @PolicyKey 必须单键: " + keys);
        }
        String key = keys.get(0);
        Map<String, Cell> cells = FIELD_REGISTRY.computeIfAbsent(key, k -> new TreeMap<>());
        Matcher m = MASKED_FIELD.matcher(src);
        while (m.find()) {
            String mode = MASKED_MODE.matcher(m.group(1)).results().findFirst()
                    .orElseThrow(() -> new IllegalStateException(file + ": @Masked 缺 Masked.Mode 态")).group(1);
            String category = categoryOf(file, m.group(1));
            Matcher jp = JSON_PROPERTY.matcher(m.group(2));
            String field = jp.find() ? jp.group(1) : m.group(4);
            Cell cell = new Cell(mode, category, file.getFileName().toString().replace(".java", ""));
            Cell prev = cells.put(field, cell);
            if (prev != null && (!prev.mode().equals(mode) || !prev.category().equals(category))) {
                throw new IllegalStateException("字段登记冲突: " + key + "." + field + " 在 "
                        + prev.cls() + " 与 " + cell.cls() + " 态/分类不一致 ("
                        + prev.mode() + "/" + prev.category() + " vs " + mode + "/" + category + ")");
            }
        }
    }

    /** category 实参: 字面量直取 / 常量引用走 CONSTANTS 解析 (查不到即炸); 缺省 = 未分类 */
    private static String categoryOf(Path file, String args) {
        Matcher m = MASKED_CATEGORY.matcher(args);
        if (!m.find()) {
            return "";
        }
        if (m.group(1) != null) {
            return m.group(1);
        }
        Map<String, String> fields = CONSTANTS.get(m.group(2));
        String value = fields == null ? null : fields.get(m.group(3));
        if (value == null) {
            throw new IllegalStateException("无法解析分类常量: " + file + " " + m.group(2) + "." + m.group(3));
        }
        return value;
    }

    /** 剥掉注释后的源码 (防 javadoc 里的 @Masked/@PolicyKey 散文混进扫描) */
    private static String stripComments(String src) {
        String noBlock = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL).matcher(src).replaceAll(" ");
        return Pattern.compile("//.*").matcher(noBlock).replaceAll(" ");
    }

    /** mine 角色收窄时按可见项目集连带裁剪的键 (本仓有 proj 列的表/行; settleBills 2026-12-17 并集裁行进本表) */
    private static final List<String> PROJECT_SCOPE_KEYS = List.of(
            "contracts", "settleApplies", "reimbursements", "receivables", "invoices", "costs",
            "settleBills", "finCashExpense", "bizTimeline", "settlePayableRows", "receipts",
            "reconInvoiceDiffs", "reconcileLedger", "reconcileExceptions", "pricingHistory", "expenses",
            "projectForecast", "operatingOverview");

    /** 类级前缀: @RequestMapping("/api/x") 或 value=/path= 形 (缺省 = 无前缀, 方法级写全路径) */
    private static final Pattern CLASS_MAPPING =
            Pattern.compile("@RequestMapping\\(\\s*(?:(?:value|path)\\s*=\\s*)?\"([^\"]*)\"");
    /** 方法级写映射行 (行首 @; javadoc 的 * 行与 // 行天然不中); group(2) = 括号起的剩余部分 */
    private static final Pattern METHOD_MAPPING =
            Pattern.compile("^\\s*@(Post|Put|Delete|Patch)Mapping\\b(.*)$");
    /** 写映射实参三形: 字面量 / value=|path= 字面量 / 常量引用 (多路径数组与拼接不支持, 遇到即炸) */
    private static final Pattern MAPPING_LITERAL =
            Pattern.compile("^\\(\\s*(?:(?:value|path)\\s*=\\s*)?\"([^\"]*)\"");
    private static final Pattern MAPPING_CONSTANT =
            Pattern.compile("^\\(\\s*(?:(?:value|path)\\s*=\\s*)?([A-Za-z]\\w*)\\.(\\w+)\\s*[,)]");
    private static final Pattern REQUIRES_POINT = Pattern.compile("@RequiresPoint\\(([^)]*)\\)");
    private static final Pattern PRE_AUTHORIZE = Pattern.compile("@perm\\.has\\('([^']+)'\\)");
    private GenPermissionPolicy() {
    }

    public static void main(String[] args) throws IOException {
        boolean check = args.length > 0 && "--check".equals(args[0]);
        String json = generate();
        if (check) {
            String disk = Files.readString(POLICY, StandardCharsets.UTF_8);
            if (!disk.equals(json)) {
                System.err.println("permission-policy.json 与代码漂移: 请重跑 java tools/GenPermissionPolicy.java 并提交");
                System.exit(1);
            }
            System.out.println("permission-policy.json 与代码同源 (--check 通过)");
            return;
        }
        Files.writeString(POLICY, json, StandardCharsets.UTF_8);
        System.out.println("已生成 " + POLICY);
    }

    /** 生成 policy 全文 (含结尾换行); 顺序稳定 → 逐字节可比对 */
    public static String generate() throws IOException {
        List<Path> files = new ArrayList<>();
        try (var stream = Files.walk(SOURCES)) {
            // 排序必须跨平台确定: Path 自然序在 Windows 走 compareToIgnoreCase(不区分大小写),
            // 在 Linux 走字节序(区分大小写) —— 同一份代码两平台首扫序不同, 读键区(首扫序)
            // 键序随之不同 → 产物字节不一致 → PermissionPolicyFreshTest 逐字节比对跨平台红。
            // 口径: 归一化分隔符后按字符串自然序(区分大小写)排序, 与 Linux 旧序完全一致。
            stream.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".java"))
                    .sorted(Comparator.comparing(p -> p.toString().replace('\\', '/')))
                    .forEach(files::add);
        }
        Map<String, String> readAcl = new LinkedHashMap<>();
        Map<String, List<String>> writeAcl = new TreeMap<>();
        List<String> warnings = new ArrayList<>();
        for (Path file : files) {
            String src = Files.readString(file, StandardCharsets.UTF_8);
            // 剥注释后再扫: javadoc 里的 @Masked/@PolicyKey 散文不算 (common/permission 多处提及)
            String stripped = stripComments(src);
            if (src.contains("@Masked")) {
                registerMaskedFields(file, stripped);
            }
            if (stripped.contains("@PolicyKey(")) {
                readKeysOf(file, stripped).forEach(key -> readAcl.put(key, scopeOf(key)));
            }
            if (src.contains("@RestController")) {
                endpointsOf(file, src, writeAcl, warnings);
            }
        }
        List<String> unknownScope = new ArrayList<>(SERVER_FILTERED_KEYS);
        unknownScope.removeAll(readAcl.keySet());
        if (!unknownScope.isEmpty()) {
            throw new IllegalStateException("serverFiltered 名单里有未登记的读键 (@PolicyKey 改键没同步生成器): "
                    + unknownScope);
        }
        PROJECT_SCOPE_KEYS.forEach(key -> {
            if (!readAcl.containsKey(key)) {
                throw new IllegalStateException("projectScopeKeys 引用了不存在的读键: " + key);
            }
        });
        MONEY_EXEMPT.forEach(key -> {
            if (!readAcl.containsKey(key)) {
                throw new IllegalStateException("moneyExempt 引用了不存在的读键: " + key);
            }
        });
        DENY_BASES.forEach((key, bases) -> {
            if (!readAcl.containsKey(key)) {
                throw new IllegalStateException("denyBases 引用了不存在的读键: " + key);
            }
        });
        List<String> unknownMine = MINE_KEYS.stream()
                .filter(key -> !readAcl.containsKey(key)).toList();
        if (!unknownMine.isEmpty()) {
            throw new IllegalStateException("scope=mine 引用了不存在的读键: " + unknownMine);
        }
        List<String> unknownFieldKeys = new ArrayList<>(FIELD_REGISTRY.keySet());
        unknownFieldKeys.removeAll(readAcl.keySet());
        if (!unknownFieldKeys.isEmpty()) {
            throw new IllegalStateException("fieldAcl 登记引用了不存在的读键 (View 类 @PolicyKey 改键没同步读端点壳): "
                    + unknownFieldKeys);
        }
        // 衍生键的连带判据 = 行真带 proj 列; 两名单不一致即生成器红 (不静默发一个裁不了行的键)
        List<String> projKeys = new ArrayList<>(MINE_KEYS.stream()
                .filter(k -> !k.equals("projects") && !List.of("urgeLogs").contains(k))
                .sorted().toList());
        List<String> declaredProjKeys = new ArrayList<>(PROJECT_SCOPE_KEYS.stream().sorted().toList());
        if (!projKeys.equals(declaredProjKeys)) {
            throw new IllegalStateException("MINE_KEYS 衍生段与 PROJECT_SCOPE_KEYS 不一致: "
                    + projKeys + " vs " + declaredProjKeys);
        }
        report(readAcl, writeAcl, warnings);
        return render(readAcl, writeAcl, warnings);
    }

    /** 注解参数逐项解析: 字面量与常量引用可混用 ({FlowConstants.A, "b"}); 查不到即炸, 防静默丢键 */
    private static List<String> resolveItems(String argsBlock) {
        List<String> items = new ArrayList<>();
        for (String arg : argsBlock.replace("{", "").replace("}", "").split(",")) {
            String item = arg.strip();
            if (item.isEmpty()) {
                continue;
            }
            if (item.startsWith("\"") && item.endsWith("\"")) {
                items.add(item.substring(1, item.length() - 1));
                continue;
            }
            Matcher cst = Pattern.compile("([A-Za-z]\\w*)\\.(\\w+)").matcher(item);
            if (!cst.matches()) {
                throw new IllegalStateException("无法解析权限点注解参数: " + item);
            }
            Map<String, String> fields = CONSTANTS.get(cst.group(1));
            String value = fields == null ? null : fields.get(cst.group(2));
            if (value == null) {
                throw new IllegalStateException("无法解析权限点常量: " + item);
            }
            items.add(value);
        }
        return items;
    }

    private static List<String> readKeysOf(Path file, String src) {
        Matcher m = POLICY_KEY_VIEW.matcher(src);
        if (!m.find()) {
            throw new IllegalStateException(file + ": 声明读键的类未挂 @PolicyKey (生成器扫描口径错)");
        }
        return resolveItems(m.group(1));
    }

    private static String scopeOf(String key) {
        if (SERVER_FILTERED_KEYS.contains(key)) {
            return "serverFiltered";
        }
        return MINE_KEYS.contains(key) ? "mine" : "all";
    }

    /** 一个控制器文件: 类级 base + 方法级写映射 → "/api/域/动作" → 功能点列表。
     *  审计覆盖刀 (2026-10-31): 写映射行一律解析, 解析不出即炸 —— 此前正则只认 @PostMapping("字面量"),
     *  value=/常量引用两种写法共 14 端点被静默跳过 (写闸 fail-open + 切面不入账双静默);
     *  无类级前缀也不再整文件跳过 (方法级写全路径同样合法)。 */
    private static void endpointsOf(Path file, String src, Map<String, List<String>> writeAcl,
            List<String> warnings) {
        Matcher base = CLASS_MAPPING.matcher(stripComments(src));
        String prefix = base.find() ? base.group(1) : "";
        List<String> lines = List.of(src.split("\n", -1));
        for (int i = 0; i < lines.size(); i++) {
            Matcher path = METHOD_MAPPING.matcher(lines.get(i));
            if (!path.find()) {
                continue;
            }
            String full = prefix + mappingPathOf(file, i + 1, path.group(2).strip());
            List<String> points = pointsOfMethod(lines, i);
            writeAcl.put(full, points);
            if (points.isEmpty() && !NO_GATE_PATHS.contains(full)) {
                warnings.add(full);
            }
        }
    }

    /** 写映射实参 → 路径: 无实参 = 空串 (只用类级前缀); 字面量直取; 常量引用走 CONSTANTS; 其余形态炸 */
    private static String mappingPathOf(Path file, int line, String rest) {
        if (!rest.startsWith("(")) {
            return "";
        }
        Matcher literal = MAPPING_LITERAL.matcher(rest);
        if (literal.find()) {
            return literal.group(1);
        }
        Matcher constant = MAPPING_CONSTANT.matcher(rest);
        if (constant.find()) {
            Map<String, String> fields = CONSTANTS.get(constant.group(1));
            String value = fields == null ? null : fields.get(constant.group(2));
            if (value == null) {
                throw new IllegalStateException(file + ":" + line + " 写映射路径常量无法解析: "
                        + constant.group(1) + "." + constant.group(2));
            }
            return value;
        }
        throw new IllegalStateException(file + ":" + line
                + " 写映射路径无法解析 (只支持字面量 / value= / 常量引用, 多路径与拼接不支持): " + rest);
    }

    /**
     * 本方法的功能点: 注解块可能紧贴在映射行上方或下方 (本仓 sysadmin 域即写在下方),
     * 两端都扫、遇空行或方法体即停 —— 不做「整文件正则就近匹配」,
     * 那会把上一个端点的 @PreAuthorize 串给下一个端点。
     */
    private static List<String> pointsOfMethod(List<String> lines, int mappingLine) {
        List<String> window = new ArrayList<>();
        scanSide(lines, mappingLine - 1, -1, window);
        scanSide(lines, mappingLine, 1, window);
        String block = String.join("\n", window);
        List<String> points = new ArrayList<>();
        Matcher rp = REQUIRES_POINT.matcher(block);
        while (rp.find()) {
            // 逐项解析: 字面量与常量引用可混用 (@RequiresPoint({ArConstants.A, "b"}))
            points.addAll(resolveItems(rp.group(1)));
        }
        Matcher pa = PRE_AUTHORIZE.matcher(block);
        while (pa.find()) {
            points.add(pa.group(1));
        }
        return points.stream().distinct().sorted().toList();
    }

    /**
     * 单侧注解收集 (dir=-1 从映射行向上 / +1 向下): @ 行整段收入 window;
     * 注解折行 (组常量化超 160 列必折, 2026-10-11) 时续行不以 @ 开头 ——
     * 头行括号未闭合就沿源码向下吞到平衡; 起步撞到非 @ 行时先判它是不是
     * 上方折行头的续行 (向上最近 @ 行拼到本行不平衡 = 是), 是则整段收,
     * 否则断块。空行永远断块, 防把下一个端点的注解串进来。
     */
    private static void scanSide(List<String> lines, int start, int dir, List<String> window) {
        int j = start;
        while (j >= 0 && j < lines.size()) {
            String t = lines.get(j).trim();
            if (t.isEmpty()) {
                return;
            }
            if (!t.startsWith("@")) {
                if (dir == 1) {
                    return;  // 映射行下方非注解行 = 方法体; 下方折行续行由 @ 头分支向下吞
                }
                int k = j;
                while (k >= 0 && !lines.get(k).trim().startsWith("@")) {
                    k--;
                }
                // 上方最近 @ 头行自身括号未闭合 → 本行是它的折行续行, 整段收; 否则断块
                if (k < 0 || openMinusClose(List.of(lines.get(k).trim())) <= 0) {
                    return;
                }
                insertRange(window, lines, k, j, dir);
                j = k - 1;
                continue;
            }
            int depth = openMinusClose(List.of(t));
            int end = j;
            while (depth > 0 && end + 1 < lines.size()) {
                end++;
                depth += openMinusClose(List.of(lines.get(end).trim()));
            }
            insertRange(window, lines, j, end, dir);
            j = dir == -1 ? j - 1 : end + 1;
        }
    }

    /** 括号净计数 (( 与 { 为正, ) 与 } 为负) —— 判注解头行是否折行/段是否闭合 */
    private static int openMinusClose(List<String> seg) {
        int depth = 0;
        for (String line : seg) {
            for (char c : line.toCharArray()) {
                if (c == '(' || c == '{') {
                    depth++;
                } else if (c == ')' || c == '}') {
                    depth--;
                }
            }
        }
        return depth;
    }

    /** 段 [from..to] 按源码序并入 window (dir=-1 头插保持顺序) */
    private static void insertRange(List<String> window, List<String> lines, int from, int to, int dir) {
        List<String> seg = new ArrayList<>();
        for (int x = from; x <= to; x++) {
            seg.add(lines.get(x));
        }
        if (dir == -1) {
            window.addAll(0, seg);
        } else {
            window.addAll(seg);
        }
    }

    private static void report(Map<String, String> readAcl, Map<String, List<String>> writeAcl,
            List<String> warnings) {
        System.out.println("读键 " + readAcl.size() + " 个 / 写端点 " + writeAcl.size() + " 个");
        if (!warnings.isEmpty()) {
            System.out.println("WARN: " + warnings.size() + " 个写端点未挂功能点 (判为仅 admin, 批 3 清零):");
            warnings.forEach(w -> System.out.println("  - " + w));
        }
    }

    private static String render(Map<String, String> scopes, Map<String, List<String>> writeAcl,
            List<String> warnings) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"readAcl\": {\n");
        List<String> keys = new ArrayList<>(scopes.keySet());
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            sb.append("    ").append(str(key)).append(": { \"readRoles\": ")
                    .append(arr(READ_ROLES.getOrDefault(key, READ_ROLES_ALL))).append(", \"denyBases\": ")
                    .append(arr(DENY_BASES.getOrDefault(key, List.of())))
                    .append(", \"scope\": ").append(str(scopes.get(key))).append(" }");
            sb.append(i == keys.size() - 1 ? "\n" : ",\n");
        }
        sb.append("  },\n");
        sb.append("  \"writeAcl\": {\n");
        List<String> paths = new ArrayList<>(writeAcl.keySet());
        for (int i = 0; i < paths.size(); i++) {
            List<String> points = writeAcl.get(paths.get(i));
            List<String> bases = NO_GATE_PATHS.contains(paths.get(i)) ? List.of("*")
                    : SUPPLIER_ONLY_PATHS.contains(paths.get(i)) ? List.of("supplier") : List.of("admin");
            sb.append("    ").append(str(paths.get(i))).append(": { \"points\": ").append(arr(points))
                    .append(", \"bases\": ").append(arr(bases)).append(" }");
            sb.append(i == paths.size() - 1 ? "\n" : ",\n");
        }
        sb.append("  },\n");
        sb.append("  \"moneyExempt\": ").append(arr(MONEY_EXEMPT)).append(",\n");
        sb.append("  \"fieldAcl\": {\n");
        List<String> aclKeys = new ArrayList<>(FIELD_REGISTRY.keySet());
        for (int i = 0; i < aclKeys.size(); i++) {
            String key = aclKeys.get(i);
            Map<String, Cell> cells = FIELD_REGISTRY.get(key);
            sb.append("    ").append(str(key)).append(": { \"hide\": ")
                    .append(arr(fieldsOfMode(cells, "HIDE")))
                    .append(", \"mask\": ").append(arr(fieldsOfMode(cells, "MASK")))
                    .append(", \"visible\": ").append(arr(fieldsOfMode(cells, "VISIBLE")));
            Map<String, String> categories = new TreeMap<>();
            cells.forEach((field, cell) -> {
                if (!cell.category().isEmpty()) {
                    categories.put(field, cell.category());
                }
            });
            if (!categories.isEmpty()) {
                sb.append(", \"categories\": {");
                List<String> catFields = new ArrayList<>(categories.keySet());
                for (int c = 0; c < catFields.size(); c++) {
                    sb.append(str(catFields.get(c))).append(": ").append(str(categories.get(catFields.get(c))));
                    sb.append(c == catFields.size() - 1 ? "" : ", ");
                }
                sb.append(" }");
            }
            sb.append(" }");
            sb.append(i == aclKeys.size() - 1 ? "\n" : ",\n");
        }
        sb.append("  },\n");
        sb.append("  \"projectScopeKeys\": ").append(arr(PROJECT_SCOPE_KEYS)).append(",\n");
        sb.append("  \"warnings\": ").append(arr(warnings.stream().sorted().toList())).append("\n");
        sb.append("}\n");
        return sb.toString();
    }

    /** 某态栏的字段名序 (格内字母序, 输出稳定) */
    private static List<String> fieldsOfMode(Map<String, Cell> cells, String mode) {
        return cells.entrySet().stream().filter(e -> e.getValue().mode().equals(mode))
                .map(Map.Entry::getKey).sorted().toList();
    }

    /** mask 栏: money 与 customer 可并存 (customers 两样都标) */
    private static String arr(List<String> values) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            sb.append(str(values.get(i)));
            if (i < values.size() - 1) {
                sb.append(", ");
            }
        }
        return sb.append("]").toString();
    }

    private static String str(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
