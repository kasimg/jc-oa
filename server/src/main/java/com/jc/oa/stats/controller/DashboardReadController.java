package com.jc.oa.stats.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.stats.DashboardConstants;
import com.jc.oa.stats.dto.PersonnelStatsReadResult;
import com.jc.oa.stats.service.DashboardPersonnelStatsQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * stats 报表域·仪表盘读端点 (B9b 唯一读轨; 2026-11-07 自 hros.dashboard 迁入, URL 不变):
 * GET /api/dashboard/* 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 读键 readAcl=["*"]
 * (登录即可读), scope=all —— 对齐其余 hros 域口径。
 * 工作台汇总卡端点已随工作台退役删除 (2026-11-15 员工中心优化: 管理端首页改为员工中心, 六卡不搬家),
 * 本域现存唯一读面 = 人事仪表盘基础统计。
 */
@Tag(name = "仪表盘", description = "人事仪表盘基础统计 (只读聚合)")
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final DashboardPersonnelStatsQueryService personnelStatsQueryService;

    @GetMapping("/personnel-stats")
    @Operation(summary = "人事仪表盘基础统计", description = "部门在职人数分布(降序) + 在职状态五档占比 + "
            + "用工性质五档占比 + 近 N 自然月入职/离职趋势 (months 缺省 6, 夹在 1~24); "
            + "全部走现表聚合 SQL, 趋势月桶服务端补 0")
    public ApiResult<PersonnelStatsReadResult> personnelStats(
            @RequestParam(required = false, defaultValue = "6") int months) {
        return ApiResult.ok(gate.page(DashboardConstants.KEY_PERSONNEL_STATS,
                personnelStatsQueryService.personnelStats(months), roles.current(),
                PersonnelStatsReadResult::new));
    }
}
