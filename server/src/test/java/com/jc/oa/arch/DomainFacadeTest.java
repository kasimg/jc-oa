package com.jc.oa.arch;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;

/**
 * 总纲 19d 跨域 bean 注入面闸 (2026-11-06 跨域边界规范刀): 跨域注入 @Service/@Component/
 * {@code @Repository} bean 与配置类只许指向共享内核 (common / hros.org / hros.datascope) 或
 * FACADE 清单点名类 —— 清单登记 = 该域公开契约, 新增一行必须带评审注释。
 * 域段与 DomainBoundaryTest 同粒度 (hros 按第二段子包细分)。
 * 不在射程: 别域 mapper/entity (19b 管数据面)、SPI 实现/继承 (writeback Handler 实现
 * approval 接口是钦定协作形态)、跨域调用对方公开方法 (文档口径 + review 管)。
 * 2026-11-07 从严刀: @ConfigurationProperties 配置类进射程 (读别域配置 = 依赖别域语义, 不是常量)。
 * 存量见 CROSS_DOMAIN_BEAN_INJECTION_ALLOWLIST (只减不增)。
 * 首跑收割 (2026-11-06): 22 对, 分布 = msg×9 (NotifyWriteService 统一发送口) / system×7
 * (角色挂接与账号绑写) / attendance×3 (checkin 打卡联动) / approval×2 (审批发起写) / contract×1。
 * 同日数据域清欠期②: 冻结清单与门面清单陈旧即红 (facade_lists_must_not_hold_stale_entries); 本类进 fast。
 */
class DomainFacadeTest {

    private final JavaClasses classes = ArchFixtures.mainClasses();

    /** 共享内核: 基础设施 (common) + 组织底座 (hros.org) + 数据范围底座 (hros.datascope),
     *  「被依赖」豁免 = 所有域注入内核 bean 不算跨域 (总纲 19d); 2026-11-07 从严刀起源侧不再豁免
     *  (内核类注入别域 bean 照查, 见 crossDomainInjection)。 */
    private static final Set<String> SHARED_KERNEL = Set.of("common", "hros.org", "hros.datascope");

    /** 门面清单: 允许被跨域注入的非内核 bean (简名; 登记 = 该类全部 public 面即域公开契约)。新跨域需求出现时,
     *  把承接域的门面类登记到这里, 行尾注释写评审结论 (消费域/用途) 才放行; 已无跨域注入方 = 陈旧红。
     *  - AttendanceLeaveDurationQuery 曾因 checkin 自助打卡免卡段读口登记 (V222 统一结算刀), 期2 包A
     *    数据面收口后 checkin 改经 AttendanceCheckinQuery 窗口消费, 实现类已无跨域注入方, 行删 (2026-11-07);
     *    approval 域消费走本域端口接口, 不在本闸射程。AttendanceEmployeeSource 同刀删行 (消费方全在 attendance 域内)。 */
    private static final Set<String> FACADE_ALLOWLIST = Set.of(
            // 数据域清欠期② 包1 (人事/组织/行政资产) 口径窗口:
            "AdminAssetHolderQuery",  // 评审注释: personnel 异动台账「数据资产」列消费 adminass 在用资产按持有人计数 (K 型口径窗口, 只读)
            // 数据域清欠期② 包2 (审批侧) 口径窗口:
            // 数据域清欠期② 包3 (考勤/薪酬侧) 口径窗口:
            "ApprovalLeaveFormQuery",  // 期②包3 K 型: 审批单口径窗口 (overtimeCounts/overtimeFormStartDates 归属域单源; 消费域 attendance 月报加班计数 + 加班折单据日期维;
                // unpaidLeaveDays 读法 2026-11-07 算薪口径 B 刀退役)
            "PersonnelLeaveDateQuery",  // 期②包3 K 型: 人事「已确认离职日」口径窗口 (confirmedLastWorkDay 单源;
                // 消费域 attendance —— AttendanceEmployeeSource 在职区间截断/配给在职闸;
                // V284 起 payroll —— 离职折算扣款 kind 15 与月度单圈人)
            "PersonnelAgeQueryService",  // 2026-12-23 工龄司龄刀: 人事「年资档用工龄年数」口径窗口 (手改/工作经历/参加工作时间/回退司龄单源;
                // 消费域 attendance —— AttendanceLeaveAutoGrantRunner 年资档匹配; 首配/病假超档仍归考勤 hire_date)
            "AttendanceShouldDaysQuery",  // 2026-11-10 薪酬折算扣款刀 (C 刀) K 型: 考勤「员工×月全月应出勤天数」读窗口 (工作日历逐日判, 与日结生成同锚
                // workShiftFor, 不做在职截断; 消费域 payroll 算薪 —— 入职折算扣款 kind 10 与事假/病假日工资分母, 薪酬不自算节假日)
            "AttendanceReportCalendarQuery",  // 2026-11-30 日报结算刀 K 型: 考勤「成员 × 区间日历事实」读窗口 (上班/排班制从未排班/整天请假,
                // 口径复用本域 workShiftFor + latestSource + AttendanceLeaveUtils; 消费域 report 日报结算判定与填报状态行/提醒, 单源不抄)
            // 数据域清欠期② 包4 (财务/报销/结算) 载体写门面:
            // SupplierAgreementWriteService 已随 2026-11-25 结算单模板刀退役 (回写口删除, 协议号唯一维护口 = 供应商档案)
            "SysFieldCarrierWriteService",  // 评审注释：消费域 fin/ar/settle 三家载体写 (sys_field_data 公共值表唯一出口, 簇D; 期1 载体刀 ar/settle 自备载体 mapper 退役改调窗口)
            // 数据域清欠期④ 包A (供应商门户账号窗口):
            "SysPortalAccountWriteService",  // 评审注释: 消费域 supplier 门户开号/改密/登录失败计数, 窄窗口不开放管理员建号与任意改密
            // 数据域清欠期④ 包B (打卡联动窗口):
            "AttendanceCheckinQuery",  // 评审注释（消费域 checkin 考勤联动唯一读口: 身份/班次锚/打卡点/免卡段, 期2 包A 收口为窗口自有 record 出包）
            "AttendanceCheckinPunchWriteService",  // 评审注释（消费域 checkin App 打卡镜像考勤流水，同事务强一致）
            // 数据域清欠期③ 包G (编号/档案/账号口径窗口):
            "ProjectNoQuery",  // 评审注释: 消费域 ar/settle 供应商编号 D-sup 口径窗口 ("S-"+4 位零填充单源; ar 发票进项 customer 列 + settle 许可/结算单编号与供应商显示列兜底)
            "SupplierGateQuery",  // 评审注释: 消费域 project/settle 供应商档案口径窗口 (启用码/状态中文/材料过期判定单源; 项目供应商闸 PRJ-0032/0034 与结算发起闸 STL-0021/0022)
            "SupplierAgreementQuery",  // 结算域在锁定供应商主档后查询可成单协议，协议归属和可选条件由供应商域维护
            "SysPortalAccountQuery",  // 评审注释: 消费域 supplier 门户登录闸账号启用判定 (sys_user status=0 启用码单源, 与 SysPortalAccountWriteService 读写分窗)
            // 数据域清欠期④ 主 agent (消息/审批直登 + 人事账号窗口 + 合同记录窗口):
            "NotifyWriteService",  // 期④: 消息域统一发送口 (发送只此 public send, 业务域只构造 vars+scope; 消费域 approval/attendance/payroll/report/settle/supplier/task 九处)
                // 2026-11-07 加 public render = send 的前半段 (只渲染不发), 结算催办发前预览与实发同源
            "ApprovalApplyWriteService",  // 包C 窄门面 (2026-11-07): 跨域只许「发起」
                // (19e 直调形态; 消费域 payroll 调薪/发放批 ×2、personnel 四型 ×1;
                // 同意/驳回/撤销/催办/重提是审批域自交互不出域, 全功能 ApprovalWriteService 不再登记)
            "SysAccountLinkWriteService",  // 期④: 人事账号联动窄窗口 (岗位变更换绑角色 + 离职停号/复职启号; 不开放岗位→角色映射维护与账号管理)
            "ContractEmployeeRecordQuery",  // 期④: 员工合同记录只读窄窗口 (人事全详情页合同块; 不开放合同域主查询 9 个读口)
            // 期2包D (2026-11-07 域边界从严) 项目跨域写窗口:
            "ProjectCrossWriteService",  // 评审注释: 消费域 ar (开票/确认收款推进项目状态+留痕, ar.md §0) 与 settle (结算单创建留痕,
            // settles.md §2 /create) —— 项目状态机与留痕动作词收归项目域, 默认传播同事务窄写 (原跨域 SQL 特批 W5 三行同刀清零)
            // 域边界从严刀 期3 包E (2026-11-07, org→system 胶水搬 personnel):
            "PostRoleLinkWriteService",  // 评审注释: 消费域 personnel 岗位对应角色维护 (POST /api/org/position/role
            // 随写服务自 org 迁入, URL/权限点逐字保留; 比照 PersonnelAccountBindWriteService 先例)
            // 域边界从严刀 期3 包H (2026-11-07, ocr 业务词归 supplier + stats 业务枚举改走归属域词表窗口):
            "OcrExtractService",  // 评审注释: 消费域 supplier 材料识别端点 (POST /api/ocr/extract 随控制器自 ocr 迁入,
            // URL/权限点逐字保留; 附件关联域由端点按权限点传入, ocr 只留识别基建不认业务域)
            "PersonnelVocabularyQuery",  // 评审注释: 消费域 stats 看板分布行词表，0 也出行 (在职状态统计五档 / 用工性质全量)
            // 看板后台化同批 (2026-11-07, D3②b 消费承接) fin 按单核销合计只读窗口:
            "FinFlowMatchQuery",  // 评审注释: 消费域 settle 结算单行 flowMatched (该单被流水核销合计,
                // 支出归集行后台化 —— 原始 bankFlows 已收五档名单, 归属域 fin 单源窄窗口只放按单合计一读)
            "SocialWriteService",  // 社保台账落账窗口 (V227 起; 1a 刀 V248 五险并入项目后仍用它):
                // 消费域 payroll 生成计薪单同事务按险类聚合 UPSERT 台账 (upsertContribution 窄口收原始
                // 参数不出本域形态, MANDATORY 只在生成事务内; source=2 联动行只写自己, source=1 手录行不碰)
            "SysDictMirrorWriteService",  // 评审注释: 消费域 baseoperating 维护基地支出分类后同事务同步 sys_dict_data 镜像供审批 dictPick 使用 (ticket 10)
            "ProjectAiCreateWriteService",  // 评审注释: 消费域 ai (项目预检/批量创建), 项目域窄写窗口只放 create
            "ProjectAiLookupQuery",  // 评审注释: 消费域 ai (项目核验 GET /projects/{id}), 项目域窄读窗口只放 rowOfCode
            "DemandAiPreviewQuery",  // 评审注释: 消费域 ai (需求预检 POST /demands/preview), 需求域窄读窗口只放 preview
            "DemandAiWriteService",  // 评审注释: 消费域 ai (需求正式提交 POST /demands/submit), 需求域窄写窗口只放 submit
            "DemandAiLookupQuery",  // 评审注释: 消费域 ai (需求进度跟踪 GET /demands/{code}), 需求域窄读窗口只放 detailByCode
            "PricingHistoryWriter",  // 评审注释: ticket 06 历史计价台账唯一写门面 (消费域 inquiry/project/settle 钩子自动沉淀报价/参考价/结算快照, 历史只追加)
            "ReconcileDiffRecheckWriteService",  // 评审注释: 消费域 ar/settle 写链 (开票/关联/解除关联/发票更正/客户结算更正后)
            "ArInvoiceLinkWriteService",  // 评审注释: 消费域 settle 客户结算更正后同事务同步 fin_invoice_settle_link.link_amount (ticket 02)
            "ProjectAccountingWriteService",  // 评审注释: 消费域 settle/reim/expense/project 写链 (客户结算/供应商结算/报销/费用/项目状态变更后同事务重算项目经营核算; ticket 07)
            "InquiryProjectUnlinkWriteService",  // 评审注释: 消费域 project 更换所属客户时同事务解除原客户成交询报价与本项目关联 (仅清 project_id, 保留原记录/客户归属/历史; ticket 06)
            "SettleOperatingQueryService",  // 评审注释: 消费域 ai (经营总览/汇总查询), 结算域经营总览读口 (ticket 10; 只读)
            "SettleOperatingAnalysisQueryService",  // 评审注释: 消费域 ai (多维经营分析查询), 行裁在服务内 (ticket 10; 只读)
            "SettleReconcileDetailQueryService",  // 评审注释: 消费域 ai (经营来源单据下钻), 与台账共用权限/脱敏 (ticket 10; 只读)
            "SettleAiQueryService",  // 评审注释: 消费域 ai (结算申请筛选查询), 结算域只读窄窗口
            "SettleBizReturnService",  // 评审注释: 消费域 ai (商务退回预检/幂等批量执行), 复用 OA 同源业务规则
            "ProjectForecastQueryService",  // 评审注释: 消费域 settle 经营总览/分析读口复用项目全期预估与经营核算结果 (ticket 08; 只读)
            "SettleCustomerCycleWriteService",  // 评审注释: 消费域 customer 客户逻辑删除时同事务清理客户结算周期子表 (ticket 05)
            "AttendanceBaseOperatingQuery",  // 评审注释: 消费域 baseoperating 基地考勤只读门面 (按基地归属与封账快照固化 base_id 查询; ticket 02)
            "AttendanceAiScheduleImportService",  // 评审注释: 消费域 ai (排班 Excel 对外导入预检/执行), 考勤域窄门面只放 preview/importSchedule
            "AttendanceBaseOperatingWriteService",  // 评审注释: 消费域 baseoperating 基地考勤写门面 (考勤组/排班/改判/代确认/封账/导出; ticket 02)
            "BaseTaskCrossWriteService",  // 评审注释: 消费域 baseoperating 管理基地经营任务写链与行锁（base_task/member/daily/daily_log 归 base 域，不暴露实体/mapper；ticket 04）
            "PayrollBaseOperatingQuery",  // 评审注释: 消费域 baseoperating 基地薪酬只读门面 (按 zone=2, base_id 三层隔离查询; ticket 07)
            "PayrollBaseOperatingWriteService");  // 评审注释: 消费域 base/baseoperating 基地薪酬初始化与写门面 (初始化标准项/模板, 定薪/导入/算薪; ticket 07)
            // 同事务触发逐票结算开票差异重核 (ticket 07; 窄门面只放 recheckInvoice/recheckForSettle/recheckRequired)

    /** 存量豁免 (2026-11-06 首跑冻结 22 对): 「源类短名 -> 目标类短名」(全仓类名零重复, 短名无歧义),
     *  只减不增 —— 迁移方向 = 收敛到门面, 触碰即迁。2026-11-07 清欠期④清零: msg×9/approval×2 目标直登门面清单、
     *  人事账号/合同记录/checkin 打卡联动 (读写两窗) /供应商门户账号各开窄窗口登记。
     *  2026-11-07 从严刀补闸现形 7 对重新冻结 (内核反向 4 对 + 配置类互注 3 对), 同日期3 清零 (包E org 端口翻转与
     *  胶水迁 personnel 清 4 对, 包F 审批考勤 consult 端口与试算防呆自持清 3 对) —— 清单空 = 终态;
     *  新跨域注入一律走 FACADE_ALLOWLIST 评审登记, 本清单不接收新增。 */
    private static final Set<String> CROSS_DOMAIN_BEAN_INJECTION_ALLOWLIST = Set.of();

    @Test
    void cross_domain_bean_injection_goes_through_declared_facades() {
        facadeInjectionRule().check(classes);
    }

    static ArchRule facadeInjectionRule() {
        return fields().that().areDeclaredInClassesThat().resideInAPackage("com.jc.oa..")
                .should(new ArchCondition<>("only inject cross-domain beans from SHARED_KERNEL or FACADE_ALLOWLIST") {
                    @Override
                    public void check(JavaField field, ConditionEvents events) {
                        Injection injection = crossDomainInjection(field);
                        if (injection != null && !FACADE_ALLOWLIST.contains(injection.target())
                                && !CROSS_DOMAIN_BEAN_INJECTION_ALLOWLIST.contains(injection.pair())) {
                            events.add(SimpleConditionEvent.violated(field, injection.pair()
                                    + " —— 跨域注入: 只许共享内核/门面清单 (总纲 19d)"));
                        }
                    }
                })
                .because("跨域注入面收敛到门面清单 (总纲 19d): 跨域只有一个可 import 的名字")
                .allowEmptyShould(true);
    }

    /** 清单精确 (2026-11-06 数据域清欠期②, 与 SQL 闸基线精确同口径): 冻结清单每一对须仍有对应注入、门面清单
     *  每个类须仍被跨域注入 (登记了没人用 = 白开口子), 陈旧即红; 冻结对的目标已登门面 = 冗余行, 同红。 */
    @Test
    void facade_lists_must_not_hold_stale_entries() {
        Set<String> pairs = new TreeSet<>();
        Set<String> targets = new TreeSet<>();
        for (JavaClass owner : classes) {
            for (JavaField field : owner.getFields()) {
                Injection injection = crossDomainInjection(field);
                if (injection != null) {
                    pairs.add(injection.pair());
                    targets.add(injection.target());
                }
            }
        }
        Set<String> stalePairs = new TreeSet<>(CROSS_DOMAIN_BEAN_INJECTION_ALLOWLIST);
        stalePairs.removeAll(pairs);
        Set<String> staleFacades = new TreeSet<>(FACADE_ALLOWLIST);
        staleFacades.removeAll(targets);
        Set<String> redundant = new TreeSet<>();
        CROSS_DOMAIN_BEAN_INJECTION_ALLOWLIST.stream()
                .filter(pair -> FACADE_ALLOWLIST.contains(pair.substring(pair.indexOf(" -> ") + 4)))
                .forEach(redundant::add);
        assertThat(stalePairs).as("冻结清单陈旧行 (注入已不存在, 同 commit 删行)").isEmpty();
        assertThat(staleFacades).as("门面清单陈旧类 (已无跨域注入方)").isEmpty();
        assertThat(redundant).as("冻结清单冗余行 (目标已登门面清单)").isEmpty();
    }

    /** 两名单条目互斥 (2026-11-07 从严刀): 同一类不得既登门面清单又进数据面特批表 —— 两份名单都以
     *  「登记 = 合法通道」放行, 双登 = 口径分裂。类短名撞车由 DomainBoundaryTest.class_simple_names_must_not_collide 管。 */
    @Test
    void facade_and_data_allowlists_must_not_share_entries() {
        Set<String> clash = new TreeSet<>(FACADE_ALLOWLIST);
        clash.retainAll(DomainBoundaryTest.namedDataTargets());
        assertThat(clash).as("门面清单与数据面特批表双登的类短名").isEmpty();
    }

    /** 跨域注入: 目标异域且非共享内核、目标是 Spring bean (门面清单不在此判); 否则 null。
     *  2026-11-07 从严刀: 源侧内核豁免全撤 —— 内核域 (common/hros.org/hros.datascope) 注入别域 bean
     *  同样要登记 (内核是「被依赖豁免」不是「依赖豁免」; common/datascope 已核实零存量, org 两笔转明账)。 */
    static Injection crossDomainInjection(JavaField field) {
        String srcDomain = DomainSegments.of(field.getOwner().getPackageName());
        if (srcDomain == null
                || !(field.getRawType() instanceof JavaClass target) || !isSpringBean(target)) {
            return null;
        }
        String targetDomain = DomainSegments.of(target.getPackageName());
        if (targetDomain == null || targetDomain.equals(srcDomain) || SHARED_KERNEL.contains(targetDomain)) {
            return null;
        }
        return new Injection(field.getOwner().getSimpleName(), target.getSimpleName());
    }

    record Injection(String source, String target) {
        String pair() {
            return source + " -> " + target;
        }
    }

    private static boolean isSpringBean(JavaClass target) {
        return target.isAnnotatedWith(Service.class)
                || target.isAnnotatedWith(Component.class)
                || target.isAnnotatedWith(Repository.class)
                || target.isAnnotatedWith(ConfigurationProperties.class);
    }
}
