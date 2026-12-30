package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalancesView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveEstimateView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveInflightView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfCalendarReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceSelfLeaveBalanceReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceSelfLeaveEstimateReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceSelfMonthlyConfirmRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSelfMonthlyReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceSelfPunchRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSelfReadResult;
import com.jc.oa.hros.attendance.service.AttendanceLeaveBalanceQueryService;
import com.jc.oa.hros.attendance.service.AttendanceLeaveDurationQuery;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyQueryService;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyWriteService;
import com.jc.oa.hros.attendance.service.AttendancePunchWriteService;
import com.jc.oa.hros.attendance.service.AttendanceQueryService;
import com.jc.oa.hros.attendance.service.AttendanceSelfCalendarQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤自助端点 (原 portal/ 员工自助门户首刀, 2026-11-05 门户并入主站员工中心) —— 服务端身份闸形态。
 *
 * <p>偏离登记 (复刻收口口径, 相对「复用管理面 punch/record」的原始设想): 既有
 * POST /api/attendance/punch/record 是管理面 HR 代打卡口, 请求体收任意 employeeId,
 * 自助面直接复用即越权通道; 也不在管理面原口上加「非 admin 强制折自己」的分叉闸
 * (判据分叉会把管理面代打卡能力一起搅浑)。钦定形态 = 自助独立口 + 独立功能点
 * attendance.punch.self (V112 carrier 授 approval_staff), 与 attendance.punch.edit 互不包含;
 * 员工 id 只从会话 sys_user_id 桥接列反查 (查无 ATT-1040), 打卡时刻恒服务端时钟。</p>
 *
 * <p>「本月我的日汇总」不加新读口: 复用 GET /api/attendance/dailies?employeeId=自己
 * (一期读侧人人可登记径, employeeId 由本控制器总览回显后前端指回自己 —— 读面无越权写语义)。</p>
 */
@Tag(name = "考勤-门户自助", description = "自助总览(身份/班次/今日卡) + 自助打卡 (主站员工中心)")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceSelfController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AttendanceQueryService queryService;
    private final AttendancePunchWriteService writeService;
    private final AttendanceMonthlyQueryService monthlyQueryService;
    private final AttendanceMonthlyWriteService monthlyWriteService;
    private final AttendanceLeaveBalanceQueryService balanceQueryService;
    private final AttendanceSelfCalendarQueryService calendarQueryService;
    private final AttendanceLeaveDurationQuery leaveDurationQuery;

    @GetMapping("/self")
    @Operation(summary = "自助总览", description = "会话反查身份行 + 考勤组班次基准 + 当日上下班首末卡; "
            + "date 空 = 今天, 指定日期则算该日班次基准 (补卡发起按所选日期取班段); "
            + "账号未绑定员工档案 ATT-1040")
    public ApiResult<AttendanceSelfReadResult> self(@RequestParam(required = false) String date) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SELF,
                queryService.selfOverview(OaTime.parseDate(date)), roles.current(),
                AttendanceSelfReadResult::new));
    }

    @GetMapping("/self/monthly")
    @Operation(summary = "我的月报", description = "身份由会话反查 (照 /self 手法, 禁前端传他人 id, 结构上不吃 id 参数); "
            + "复用管理面单人月明细视图 + 年 ATT-1035/月 ATT-1036 严闸; 无月行 ATT-1037")
    public ApiResult<AttendanceSelfMonthlyReadResult> selfMonthly(@RequestParam(required = false) String year,
            @RequestParam(required = false) String month) {
        AttendanceMonthlyDetailView detail = monthlyQueryService.monthlyDetail(
                String.valueOf(queryService.selfEmployeeId()), year, month);
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SELF_MONTHLY, detail,
                roles.current(), AttendanceSelfMonthlyReadResult::new));
    }

    @GetMapping("/self/leave-balance")
    @Operation(summary = "我的假期余额", description = "身份由会话反查, 只按自己员工 id 过滤 (禁前端传他人 id, "
            + "结构上不吃 id 参数); year 可选筛选; 授予落表 + 已用/剩余派生 (V117 假种归因 + 半天粒度); "
            + "刀B B3 起 inflight 携审批中单在途占用 (按假种聚合折天/折分钟, 与发起预检同口径)")
    public ApiResult<AttendanceSelfLeaveBalanceReadResult> selfLeaveBalance(
            @RequestParam(required = false) String year) {
        AttendanceLeaveBalancesView balances = balanceQueryService.balances(
                year, String.valueOf(queryService.selfEmployeeId()), null, null);
        List<AttendanceLeaveInflightView> inflight =
                leaveDurationQuery.inflightOfEmployee(queryService.selfEmployeeId());
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SELF_LEAVE_BALANCE, balances,
                roles.current(),
                (rows, hidden) -> new AttendanceSelfLeaveBalanceReadResult(rows, inflight, hidden)));
    }

    @GetMapping("/self/leave-estimate")
    @Operation(summary = "请假时长试算", description = "刀B B4: 起止日期/半档 → 考勤日历精算 "
            + "(逐出勤日 × 当日班次实际段, 休息日折 0), 表单字段一变即算; 身份由会话反查, "
            + "end 空 = 单日; 结束早于开始 ATT-1031; 与发起预检/批准回写同一算法")
    public ApiResult<AttendanceSelfLeaveEstimateReadResult> selfLeaveEstimate(
            @RequestParam String start,
            @RequestParam(required = false) String end,
            @RequestParam(required = false) Integer startSlot,
            @RequestParam(required = false) Integer endSlot,
            @RequestParam(required = false) String startTime,
            @RequestParam(required = false) String endTime) {
        AttendanceLeaveEstimateView estimate = leaveDurationQuery.estimateOf(
                queryService.selfEmployeeId(), start, end, startSlot, endSlot, startTime, endTime);
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SELF_LEAVE_ESTIMATE, estimate,
                roles.current(), AttendanceSelfLeaveEstimateReadResult::new));
    }

    @GetMapping("/self/calendar")
    @Operation(summary = "我的月打卡日历", description = "身份由会话反查 (禁前端传他人 id, 结构上不吃 id 参数); "
            + "月汇总+当月日结行复用 /self/monthly 同源口径 (年 ATT-1035/月 ATT-1036/无月行 ATT-1037 同回); "
            + "逐日应上班次锚与日结引擎同构 (固定制: 特殊日期>节假日>位图; 排班制: 排班矩阵); "
            + "month 空 = 本月, 非法 YYYY-MM 格式 ATT-1116; 作废卡不出 (逻辑删自动过滤)")
    public ApiResult<AttendanceSelfCalendarReadResult> selfCalendar(
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SELF_CALENDAR,
                calendarQueryService.selfCalendar(month), roles.current(),
                AttendanceSelfCalendarReadResult::new));
    }

    @RequiresPoint(AttendanceConstants.SELF_CONFIRM_POINT)
    @PostMapping("/self/monthly/confirm")
    @Operation(summary = "自助确认我的月考勤", description = "员工确认「自己」的某月已重算月汇总 "
            + "(身份由会话反查, 禁前端传 id, 未绑定 ATT-1040; 月行查无 ATT-1037); 封账月拒 ATT-1116; "
            + "确认不锁后续重算 (重算命中回未确认); 取消确认限管理端, 自助面不提供; 回显更新后的月汇总行")
    public ApiResult<AttendanceMonthlyView> selfConfirmMonthly(
            @Valid @RequestBody AttendanceSelfMonthlyConfirmRequest req) {
        return ApiResult.ok(monthlyWriteService.confirmSelf(req));
    }

    @RequiresPoint(AttendanceConstants.SELF_PUNCH_POINT)
    @PostMapping("/self/punch")
    @Operation(summary = "自助打卡", description = "类型 1上班/2下班; 身份=会话桥接反查 (禁前端传 id), "
            + "时刻=服务端时钟; 同刻重复拒 ATT-1020; 未挂考勤组拒 ATT-1090 (G5); "
            + "不设可打卡时段闸 (G6 企微口径: 时段外照落流水, 异常交日结); "
            + "回显流水行, 门户今日状态由前端重拉 GET /self 单源刷新")
    public ApiResult<AttendancePunchView> punch(@Valid @RequestBody AttendanceSelfPunchRequest req) {
        return ApiResult.ok(writeService.recordSelf(req));
    }
}
