package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.WorkAreaBulkDeleteRequest;
import com.jc.oa.hros.org.dto.WorkAreaCreateRequest;
import com.jc.oa.hros.org.dto.WorkAreaRenameRequest;
import com.jc.oa.hros.org.dto.WorkAreaView;
import com.jc.oa.hros.org.service.OrgWorkAreaWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作区域写端点: POST /api/org/work-area/&lt;action&gt;
 * 对齐原站 /api/orgs/work_area/{create,update,bulk_delete} (§7.7; 沙箱改连字符命名)。
 * 层级上限 3 (第 4 级拦 10208 语义), 删除连带子树。
 */
@Tag(name = "组织架构-工作区域", description = "工作区域三级树维护")
@RestController
@RequestMapping("/api/org/work-area")
@RequiredArgsConstructor
public class OrgWorkAreaController {

    private final OrgWorkAreaWriteService writeService;

    @RequiresPoint(OrgConstants.WORKPLACE_EDIT_POINT)
    @PostMapping("/create")
    @Operation(summary = "新建工作区域", description = "原站 work_area/create: 必填 name, "
            + "parent_id 可空; 由上级推导层级, 第 4 级拦截")
    public ApiResult<WorkAreaView> create(@Valid @RequestBody WorkAreaCreateRequest req) {
        return ApiResult.ok(writeService.create(req));
    }

    @RequiresPoint(OrgConstants.WORKPLACE_EDIT_POINT)
    @PostMapping("/update")
    @Operation(summary = "工作区域改名", description = "原站 work_area/update: 改名称, 挂载关系不变")
    public ApiResult<WorkAreaView> update(@Valid @RequestBody WorkAreaRenameRequest req) {
        return ApiResult.ok(writeService.update(req));
    }

    @RequiresPoint(OrgConstants.WORKPLACE_EDIT_POINT)
    @PostMapping("/bulk-delete")
    @Operation(summary = "批量删除工作区域", description = "原站 work_area/bulk_delete {ids}: "
            + "连带子树一次清空")
    public ApiResult<Void> bulkDelete(@Valid @RequestBody WorkAreaBulkDeleteRequest req) {
        writeService.bulkDelete(req);
        return ApiResult.ok(null);
    }
}
