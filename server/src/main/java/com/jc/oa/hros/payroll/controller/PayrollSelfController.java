package com.jc.oa.hros.payroll.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollSelfMonthlyReadResult;
import com.jc.oa.hros.payroll.service.PayrollMonthlyQueryService;
import com.jc.oa.hros.payroll.service.PayrollQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 薪酬域自助读端点 (原 portal/ 员工门户「我的工资条」V121 只看刀, 2026-11-05 并入主站员工中心) ——
 * 身份闸形态照抄 AttendanceSelfController: self 口结构上不吃员工 id 参数,
 * 会话 sys_user → hros_employee.sys_user_id 桥接列反查 (未绑定 SAL-1052),
 * 请求里塞别人 employeeId 也无对应参数可吃 (越权通道结构性不存在)。
 *
 * <p>口径: 只出「已确认锁定」(status=3) 计薪单 —— 待计算/已计算月不上员工面
 * (自研定案: 本刀只看型, 发放/电子工资条推送后置); 无已确认单 = 空列表 (正常业务态
 * 不报错); 列表逐行携带列值快照 (照任务裁决「列表带快照列省一口」, 不再另开详情口)。
 * 读键 payrollSelfMonthly 走 ReadGate 轨 (readAcl=["*"] + 身份闸), 非 @RequiresPoint。</p>
 */
@Tag(name = "薪酬-门户自助", description = "自助工资条列表 (主站员工中心, 仅已确认锁定)")
@RestController
@RequestMapping("/api/payroll")
@RequiredArgsConstructor
public class PayrollSelfController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyQueryService monthlyQueryService;

    @GetMapping("/self/monthly")
    @Operation(summary = "我的工资条列表", description = "身份由会话反查 (禁前端传他人 id, 结构上不吃任何参数); "
            + "仅已确认锁定单, 年月倒序, 每行含逐列快照与应发/个税/实发合计; 无已确认单返回空列表; "
            + "账号未绑定员工档案 SAL-1052")
    public ApiResult<PayrollSelfMonthlyReadResult> selfMonthly() {
        return ApiResult.ok(gate.page(PayrollConstants.KEY_SELF_MONTHLY,
                monthlyQueryService.selfMonthlies(queryService.selfEmployeeId()),
                roles.current(), PayrollSelfMonthlyReadResult::new));
    }
}
