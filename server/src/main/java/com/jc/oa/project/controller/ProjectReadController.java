package com.jc.oa.project.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectTabsReadResult;
import com.jc.oa.project.dto.ProjectsReadResult;
import com.jc.oa.project.service.ProjectQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目域读端点 (B3, bootstrap 退役): GET /api/projects —— 键名 = readKey = 现 policy 键,
 * 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns}; 数据源与 {@link ProjectQueryService}
 * 同一 QueryService (B1a 两口一源先例, B9b 聚合退役后为唯一读轨)
 * 行裁/fieldAcl 语义与聚合同链零漂移 (ReadGateParityTest)。
 *
 * <p>行走聚合行 {@code ProjectRowView} 直发 (前端单数组架构: 列表/详情同吃一行, 契约 §1;
 * 行内 customerName/customerShort 两格为 Q-C 跨域显示铁律首刀, 前端断奶客户主档拼显示)。</p>
 */
@Tag(name = "项目域", description = "项目管理 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ProjectReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final ProjectQueryService projectQueryService;

    @GetMapping("/projects")
    @Operation(summary = "项目行集",
            description = "ReadGate 过闸 (readAcl/denyBases/mine scope 行裁 + supplier self 白名单) "
                    + "+ 聚合行直发; fieldAcl 序列化期 hide/mask 照常生效 "
                    + "(customerShort/customerName 两格独立开关, V59 pm 基线=简称可见/全称隐藏)")
    public ApiResult<ProjectsReadResult> projects() {
        return ApiResult.ok(gate.page(BootstrapKeys.PROJECTS,
                projectQueryService.rows(), roles.current(), ProjectsReadResult::new));
    }

    /**
     * 详情单行 (读模型三刀 K2): id = 项目编号 (code, 契约 §1 同写端点), 壳复用
     * {@link ProjectsReadResult} {rows:[单行], hiddenColumns} —— 前端解析零新契约。
     * 残集直通: ReadGateParityTest 单行对拍已钉「List.of(目标行) 过闸 ≡ 全量喂入取目标行」
     * (行谓词纯行内函数 + visibleProjects 恒取全量行源计算), 只组装目标一行省 CPU。
     * 权限判据与列表端点同链同源 (同一 ReadGate); 不可见/不存在折同一句 PRJ-0001
     * (ScopeRules 白名单方向「不可见 = 不存在」, 与写闸 requireTouchable 同律)。
     */
    @GetMapping("/projectTabs")
    @Operation(summary = "项目页签行集",
            description = "tab=pm|biz|member|assistant|all: 服务内判点 (act:project.tab.<tab>, 无点 PRJ-0067; "
                    + "非法/缺 tab PRJ-0066) + 按签裁行 (ProjectRowView 同 /api/projects); ReadGate 过闸, "
                    + "hiddenColumns 沿用 projects 口径")
    public ApiResult<ProjectTabsReadResult> projectTabs(@RequestParam(required = false) String tab) {
        return ApiResult.ok(gate.page(BootstrapKeys.PROJECT_TABS,
                projectQueryService.tabRows(tab), roles.current(), ProjectTabsReadResult::new));
    }

    @GetMapping("/project/{id}")
    @Operation(summary = "项目单行",
            description = "按编号取聚合行, ReadGate 过闸 (与列表端点同链同判据); "
                    + "行不可见或不存在统一 PRJ-0001")
    public ApiResult<ProjectsReadResult> projectOf(@PathVariable String id) {
        ProjectsReadResult out = gate.page(BootstrapKeys.PROJECTS,
                List.of(projectQueryService.rowOfCode(id)), roles.current(), ProjectsReadResult::new);
        if (!(out.rows() instanceof List<?> rows) || rows.isEmpty()) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
        return ApiResult.ok(out);
    }
}
