package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.DepartmentCloseRequest;
import com.jc.oa.hros.org.dto.DepartmentEmployeeBatchChangeRequest;
import com.jc.oa.hros.org.dto.DepartmentLeaderRequest;
import com.jc.oa.hros.org.dto.DepartmentMergeRequest;
import com.jc.oa.hros.org.dto.DepartmentOpenRequest;
import com.jc.oa.hros.org.dto.DepartmentSaveRequest;
import com.jc.oa.hros.org.dto.DepartmentView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.OrgSortRequest;
import com.jc.oa.hros.org.service.OrgDepartmentEmployeeBatchWriteService;
import com.jc.oa.hros.org.service.OrgDepartmentLeaderWriteService;
import com.jc.oa.hros.org.service.OrgDepartmentLifecycleWriteService;
import com.jc.oa.hros.org.service.OrgDepartmentMergeWriteService;
import com.jc.oa.hros.org.service.OrgDepartmentWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 部门写端点: 动作式 POST /api/org/department/&lt;action&gt; (id 空 = 新增);
 * HTTP 恒 200, 业务失败走 envelope code (ORG-1xxx)。
 */
@Tag(name = "组织架构-部门", description = "部门树维护")
@RestController
@RequestMapping("/api/org/department")
@RequiredArgsConstructor
public class OrgDepartmentController {

    private final OrgDepartmentWriteService writeService;
    private final OrgDepartmentLifecycleWriteService lifecycleWriteService;
    private final OrgDepartmentLeaderWriteService leaderWriteService;
    private final OrgDepartmentMergeWriteService mergeWriteService;
    private final OrgDepartmentEmployeeBatchWriteService employeeBatchService;

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑部门", description = "编码未删行内唯一; 换父带环校验; parentId 空 = 根")
    public ApiResult<DepartmentView> save(@Valid @RequestBody DepartmentSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除部门", description = "二连校验: 有子部门/岗位引用任一即拒")
    public ApiResult<Void> delete(@Valid @RequestBody OrgIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/sort")
    @Operation(summary = "部门移动排序", description = "一期只更新 sort 值 (换位由前端算好提交)")
    public ApiResult<Void> sort(@Valid @RequestBody OrgSortRequest req) {
        writeService.updateSort(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/close")
    @Operation(summary = "停用部门", description = "停用整棵子树; closeDate 必填, closeReason 可空; 每节点写留痕")
    public ApiResult<Void> close(@Valid @RequestBody DepartmentCloseRequest req) {
        lifecycleWriteService.close(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/open")
    @Operation(summary = "还原部门", description = "单节点还原; name 须与停用前一致; 父链须已启用")
    public ApiResult<Void> open(@Valid @RequestBody DepartmentOpenRequest req) {
        lifecycleWriteService.open(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/leader")
    @Operation(summary = "设置组织负责人", description = "empId 空 = 卸任; 姓名快照由员工档案回读, 留痕一句")
    public ApiResult<Void> leader(@Valid @RequestBody DepartmentLeaderRequest req) {
        leaderWriteService.updateLeader(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/branch-leader")
    @Operation(summary = "设置分管领导", description = "empId 空 = 卸任; 姓名快照由员工档案回读, 留痕一句")
    public ApiResult<Void> branchLeader(@Valid @RequestBody DepartmentLeaderRequest req) {
        leaderWriteService.updateBranchLeader(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/merge")
    @Operation(summary = "合并部门", description = "只迁源部门在职员工到目标部门; 源部门保留启用, 不写留痕")
    public ApiResult<Void> merge(@Valid @RequestBody DepartmentMergeRequest req) {
        mergeWriteService.merge(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/employee-batch-change")
    @Operation(summary = "部门员工批量调动", description = "所选员工须全部在职且非全员已在目标部门; "
            + "改挂由人事域事件监听完成, 与本次请求同事务")
    public ApiResult<Void> employeeBatchChange(
            @Valid @RequestBody DepartmentEmployeeBatchChangeRequest req) {
        employeeBatchService.change(req);
        return ApiResult.ok(null);
    }
}
