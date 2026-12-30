package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.EmployeeLabelBindRequest;
import com.jc.oa.hros.org.dto.EmployeeLabelCreateRequest;
import com.jc.oa.hros.org.dto.EmployeeLabelMergeRequest;
import com.jc.oa.hros.org.dto.EmployeeLabelView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.service.OrgEmployeeLabelBindWriteService;
import com.jc.oa.hros.org.service.OrgEmployeeLabelWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工标签写端点: /api/org/employee-label/*
 * 对齐原站 company_setting/{employee_label,employee_label_to_one} (§7.6):
 * 删除原站是 DELETE 动词带 body {id}, 此处原样保留 (@DeleteMapping + @RequestBody)。
 */
@Tag(name = "组织架构-员工标签", description = "员工标签扁平字典维护")
@RestController
@RequestMapping("/api/org/employee-label")
@RequiredArgsConstructor
public class OrgEmployeeLabelController {

    private final OrgEmployeeLabelWriteService writeService;
    private final OrgEmployeeLabelBindWriteService bindWriteService;

    @RequiresPoint(OrgConstants.EMPLOYEE_LABEL_EDIT_POINT)
    @PostMapping("/add")
    @Operation(summary = "新建员工标签", description = "原站 POST employee_label; 重名拦 132222 语义")
    public ApiResult<EmployeeLabelView> add(
            @Valid @RequestBody EmployeeLabelCreateRequest req) {
        return ApiResult.ok(writeService.add(req));
    }

    @RequiresPoint(OrgConstants.EMPLOYEE_LABEL_EDIT_POINT)
    @DeleteMapping("/delete")
    @Operation(summary = "删除员工标签", description = "原站 DELETE employee_label, body {id} (原样复刻)")
    public ApiResult<Void> delete(@Valid @RequestBody OrgIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.EMPLOYEE_LABEL_EDIT_POINT)
    @PostMapping("/to-one")
    @Operation(summary = "合并员工标签", description = "原站 employee_label_to_one: 旧标签消失")
    public ApiResult<Void> merge(@Valid @RequestBody EmployeeLabelMergeRequest req) {
        writeService.merge(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.EMPLOYEE_LABEL_EDIT_POINT)
    @PostMapping("/bind")
    @Operation(summary = "标签挂人 (V158)", description = "一个标签一份全量名单整批覆盖写 "
            + "(空名单 = 清空); 名单内不存在员工整批拒 ORG-1099; 标签挂员工数同步回写; "
            + "绑定数据供审批路由「指定标签」选人源消费")
    public ApiResult<Integer> bind(@Valid @RequestBody EmployeeLabelBindRequest req) {
        return ApiResult.ok(bindWriteService.bind(req));
    }
}
