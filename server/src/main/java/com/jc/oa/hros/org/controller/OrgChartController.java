package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.AgencyCreateRequest;
import com.jc.oa.hros.org.dto.CompanyLeaderRequest;
import com.jc.oa.hros.org.dto.OrgChartDetailReadResult;
import com.jc.oa.hros.org.dto.OrgChartNodeView;
import com.jc.oa.hros.org.dto.OrgChartStatInfoReadResult;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.service.OrgChartQueryService;
import com.jc.oa.hros.org.service.OrgChartWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 组织形态层 4a 段 1 端点: 架构图 detail / stat-info (读, ReadGate 出壳) +
 * 管理机构 create/delete + 公司负责人 (写, @RequiresPoint 过闸; 业务失败 HTTP 200 + ORG-1xxx)。
 * 写权限复用组织编辑点 org.department.edit (原站功能粒度 = 组织域 edit 一档, §7.8)。
 */
@Tag(name = "组织架构-架构图", description = "架构图简版 / 统计卡 / 管理机构 / 公司负责人")
@RestController
@RequestMapping("/api/org/chart")
@RequiredArgsConstructor
public class OrgChartController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final OrgChartQueryService queryService;
    private final OrgChartWriteService writeService;

    @GetMapping("/detail")
    @Operation(summary = "架构图详情", description = "公司根 + 部门递归树 + 管理机构; "
            + "部门 count 含兼任负责人, fullCount 含子树")
    public ApiResult<OrgChartDetailReadResult> detail() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_ORG_CHART,
                queryService.detail(), roles.current(), OrgChartDetailReadResult::new));
    }

    @GetMapping("/stat-info")
    @Operation(summary = "架构图统计卡", description = "在职总数 / 部门数 (含公司根) / 部门最大层级")
    public ApiResult<OrgChartStatInfoReadResult> statInfo() {
        return ApiResult.ok(gate.page(OrgConstants.KEY_ORG_CHART,
                queryService.statInfo(), roles.current(), OrgChartStatInfoReadResult::new));
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/agency")
    @Operation(summary = "新建管理机构", description = "原站 agency/create 只收 name; "
            + "服务端固定 type=4, 副职数组恒空")
    public ApiResult<OrgChartNodeView> createAgency(@Valid @RequestBody AgencyCreateRequest req) {
        return ApiResult.ok(writeService.createAgency(req));
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/agency/delete")
    @Operation(summary = "删除管理机构", description = "逻辑删; 查无/非数字 id 折 ORG-1088")
    public ApiResult<Void> deleteAgency(@Valid @RequestBody OrgIdRequest req) {
        writeService.deleteAgency(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/company-leader")
    @Operation(summary = "设置公司负责人", description = "empId 空 = 卸任; 非空须命中员工 (ORG-1056); "
            + "姓名/职务由员工档案回读")
    public ApiResult<Void> companyLeader(@Valid @RequestBody CompanyLeaderRequest req) {
        writeService.updateCompanyLeader(req);
        return ApiResult.ok(null);
    }
}
