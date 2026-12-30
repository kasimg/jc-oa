package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollGroupOfEmployeeReadResult;
import com.jc.oa.hros.payroll.dto.PayrollGroupOptionsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollGroupReadResult;
import com.jc.oa.hros.payroll.dto.PayrollItemsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMembersReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthliesReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyStatsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditLogsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyGridReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyReadResult;
import com.jc.oa.hros.payroll.dto.PayrollSettleWarnReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.dto.PayrollTemplateOptionsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTemplateReadResult;
import com.jc.oa.hros.payroll.dto.PayrollTemplatesReadResult;
import com.jc.oa.hros.payroll.service.PayrollConfigTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyGridQueryService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyQueryService;
import com.jc.oa.hros.payroll.service.PayrollMonthlyTableQueryService;
import com.jc.oa.hros.payroll.service.PayrollQueryService;
import com.jc.oa.hros.payroll.service.PayrollSettleWarnQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪酬域读端点 (B9b 唯一读轨): GET /api/payroll/* 经 {@link ReadGate} 过闸出壳
 * {rows, hiddenColumns}; 读键全部 readAcl=["*"] (登录即可读), scope=all ——
 * 复刻一期无行级可见性差异 (对齐 org/personnel/approval/attendance/recruitment 口径)。
 * 第一刀配置面: 项目列表 / 模板分页与详情 / 薪资配置详情含考勤组成员 (id 或 attendanceGroupId 双入口) /
 * 配置候选 / 按员工反查配置 (V291 合组刀, 成员与组名全部取绑定考勤组投影);
 * 第二刀计薪单两读: 月度计薪单分页 (组×年月×状态过滤) / 单人计薪单详情 (逐项目金额明细)。
 * 筛选值非法同「未筛选」(同考勤口径); 详情类 id 查无走 envelope 业务码 (SAL-1011/1020/1044)。
 */
@Tag(name = "薪酬-查询", description = "工资项目/模板/考勤组薪资配置面读 + 计薪单读 (第一/二刀)")
@RestController
@RequestMapping({"/api/payroll", "/api/payroll-confidential"})
@RequiredArgsConstructor
public class PayrollReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyQueryService monthlyQueryService;
    private final PayrollMonthlyGridQueryService gridQueryService;
    private final PayrollSettleWarnQueryService warnQueryService;
    private final PayrollConfigTableQueryService configTableQuery;
    private final PayrollMonthlyTableQueryService monthlyTableQuery;

    @GetMapping("/items")
    @Operation(summary = "工资项目列表", description = "非分页 (下拉/定义面列表口径); sort_order 升序、id 升序; "
            + "含系统标记与四布尔属性, 停用行携带回显")
    public ApiResult<PayrollItemsReadResult> items(PayrollTableQueryParams q) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_ITEMS,
                configTableQuery.items(PayrollConstants.KEY_ITEMS,
                        q.colFilters(), q.sortKey(), q.sortDir()),
                roles.current(), PayrollItemsReadResult::new));
    }

    @GetMapping("/templates")
    @Operation(summary = "工资表模板分页", description = "keyword 模板名模糊; id 倒序; 行含项目列定义快照")
    public ApiResult<PayrollTemplatesReadResult> templates(PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_TEMPLATES,
                configTableQuery.templates(PayrollConstants.KEY_TEMPLATES, q.keyword(),
                        q.colFilters(), q.sortKey(), q.sortDir(), page, size),
                roles.current(), PayrollTemplatesReadResult::new));
    }

    @GetMapping("/template")
    @Operation(summary = "工资表模板详情", description = "模板行 (itemIds 有序列定义); 查无/非数字 SAL-1011")
    public ApiResult<PayrollTemplateReadResult> template(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_TEMPLATE,
                queryService.templateDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), PayrollTemplateReadResult::new));
    }

    @GetMapping("/templates/options")
    @Operation(summary = "模板候选 (数据源单源刀)", description = "全量未删模板, id 升序; 无分页 "
            + "(演示量级, 前端过滤) —— 薪资组「适用模板」下拉唯一数据源, 禁再借 /payroll/templates "
            + "分页读口拉候选")
    public ApiResult<PayrollTemplateOptionsReadResult> templateOptions() {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_TEMPLATE_OPTIONS,
                queryService.templateOptions(), roles.current(), PayrollTemplateOptionsReadResult::new));
    }

    @GetMapping("/groups/options")
    @Operation(summary = "薪资配置候选 (数据源单源刀)", description = "全量未删配置窄投影: id = 配置行 id, "
            + "名称/启用位取绑定考勤组 (含停用考勤组, 前端自裁), id 升序; 无分页 (演示量级, 前端过滤) "
            + "—— 全站薪资配置下拉唯一数据源")
    public ApiResult<PayrollGroupOptionsReadResult> groupOptions() {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_GROUP_OPTIONS,
                queryService.groupOptions(), roles.current(), PayrollGroupOptionsReadResult::new));
    }

    @GetMapping("/group")
    @Operation(summary = "薪资配置详情", description = "id = 配置行 id, 或 attendanceGroupId = 绑定考勤组 id; "
            + "回配置行 + 考勤组成员 (挂组时序); 查无/非数字 SAL-1020 (该考勤组还没有薪资配置同此码)")
    public ApiResult<PayrollGroupReadResult> group(@RequestParam(required = false) String id,
            @RequestParam(required = false) String attendanceGroupId) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_GROUP,
                queryService.groupDetail(OrgIdUtils.parseOrNull(id),
                        OrgIdUtils.parseOrNull(attendanceGroupId)),
                roles.current(), PayrollGroupReadResult::new));
    }

    @GetMapping("/members")
    @Operation(summary = "绑定考勤组成员列表", description = "非分页, 挂组行 id 升序 = 挂组时序; "
            + "配置查无 SAL-1020 (与「配置不存在则无成员」显式区分〔自研定案〕)")
    public ApiResult<PayrollMembersReadResult> members(@RequestParam(required = false) String groupId) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MEMBERS,
                queryService.membersOf(OrgIdUtils.parseOrNull(groupId)),
                roles.current(), PayrollMembersReadResult::new));
    }

    @GetMapping("/group-of-employee")
    @Operation(summary = "按员工反查所属薪资配置", description = "found=false = 未挂考勤组或无薪资配置 "
            + "(正常业务态不报错); 员工 id 非法/不存在同折 found=false (读侧「未筛选」口径); "
            + "id = 配置行 id, name = 考勤组名")
    public ApiResult<PayrollGroupOfEmployeeReadResult> groupOfEmployee(
            @RequestParam(required = false) String employeeId) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_GROUP_OF_EMPLOYEE,
                queryService.groupOfEmployee(employeeId),
                roles.current(), PayrollGroupOfEmployeeReadResult::new));
    }

    @GetMapping("/monthly-statistics")
    @Operation(summary = "月表统计头", description = "组×月: 在职组员/新入职/转正/离职/调薪计数 + "
            + "模板名 + 考勤未确认警示 (year/month 缺省折零计数)")
    public ApiResult<PayrollMonthlyStatsReadResult> monthlyStatistics(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLY_STATS,
                monthlyQueryService.monthStatistics(OrgIdUtils.parseOrNull(groupId),
                        intOrNull(year), intOrNull(month)),
                roles.current(), PayrollMonthlyStatsReadResult::new));
    }

    @GetMapping("/settle-warnings")
    @Operation(summary = "月结事前预警", description = "?groupId=&year=&month=(缺省当月); "
            + "定稿闸的事前版 (V239 刀A-2; V292 封账口径): rows = 组模板 kind 9 绑定项目下当月未点结任务清单 "
            + "(SAL-1120 同款查询), attWarns = 考勤组当月未封账名单 (SAL-1133 同款查询, 封账态单源); "
            + "settleWarn = 日报结算未确认固定文案 (V287 SAL-1128 事前版, null = 无); "
            + "组无 kind 9/不吃考勤/无日报扣款 = 对应清单恒空 (闸同判据不预警)")
    public ApiResult<PayrollSettleWarnReadResult> settleWarnings(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String year,
            @RequestParam(required = false) String month) {
        PayrollSettleWarnQueryService.WarnData data = warnQueryService.warnings(
                OrgIdUtils.parseOrNull(groupId), intOrNull(year), intOrNull(month));
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SETTLE_WARN,
                List.copyOf(data.rows()), roles.current(),
                (r, h) -> new PayrollSettleWarnReadResult(r, h, data.attWarns(), data.settleWarn())));
    }

    private Integer intOrNull(String raw) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return v == null ? null : v.intValue();
    }

    @GetMapping("/monthlies/periods")
    @Operation(summary = "月度计薪单有单期间集合", description = "去重升序 year/month/group升序; 无入参; "
            + "与 /monthlies 同读键 payrollMonthlies")
    public ApiResult<PayrollMonthlyPeriodsReadResult> monthlyPeriods() {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLIES,
                monthlyQueryService.periodOptions(), roles.current(),
                PayrollMonthlyPeriodsReadResult::new));
    }

    @GetMapping("/monthlies")
    @Operation(summary = "月度计薪单分页", description = "groupId/year/month/status 等值过滤 + keyword 员工姓名模糊 "
            + "(非法值同未筛选); id 倒序; 行含三项合计与考勤现值口径标注 attUnconfirmed (第二刀)")
    public ApiResult<PayrollMonthliesReadResult> monthlies(PayrollTableQueryParams q,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLIES,
                monthlyTableQuery.monthlies(PayrollConstants.KEY_MONTHLIES, q, page, size),
                roles.current(), PayrollMonthliesReadResult::new));
    }

    @GetMapping("/monthly")
    @Operation(summary = "单人计薪单详情", description = "列值快照逐项目金额明细 + 合计 (第二刀); "
            + "查无/非数字 SAL-1044")
    public ApiResult<PayrollMonthlyReadResult> monthly(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLY,
                monthlyQueryService.monthlyDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), PayrollMonthlyReadResult::new));
    }

    @GetMapping("/monthly-grid")
    @Operation(summary = "整表网格 (C-2 贴片刀)", description = "组×期全量行, 行=组内员工带列值快照全列 "
            + "(含贴片位 overridden/origAmount), 动态列由首行快照派生; groupId/year/month 必选 "
            + "(缺折空集); 数据范围口径同 monthlies")
    public ApiResult<PayrollMonthlyGridReadResult> monthlyGrid(PayrollTableQueryParams q) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLY_GRID,
                monthlyTableQuery.monthlyGrid(PayrollConstants.KEY_MONTHLY_GRID,
                        OrgIdUtils.parseOrNull(q.groupId()), intOrNull(q.year()), intOrNull(q.month()),
                        q.colFilters(), q.sortKey(), q.sortDir()),
                roles.current(), PayrollMonthlyGridReadResult::new));
    }

    @GetMapping("/monthly-edit-log")
    @Operation(summary = "行级编辑留痕 (C-2 贴片刀)", description = "单×列留痕最新在前 (值变即落痕不抵消, "
            + "direct/override/revert 三来源); 单不在数据范围/查无 SAL-1044")
    public ApiResult<PayrollMonthlyEditLogsReadResult> monthlyEditLog(
            @RequestParam(required = false) String monthlyId,
            @RequestParam(required = false) String itemId) {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_MONTHLY_EDIT_LOG,
                gridQueryService.monthlyEditLogs(OrgIdUtils.parseOrNull(monthlyId),
                        OrgIdUtils.parseOrNull(itemId)),
                roles.current(), PayrollMonthlyEditLogsReadResult::new));
    }
}
