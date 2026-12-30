package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobCategoryAutoAddRequest;
import com.jc.oa.hros.org.dto.JobCategoryAutoAddResult;
import com.jc.oa.hros.org.dto.JobCategoryIdsView;
import com.jc.oa.hros.org.dto.JobCategorySaveRequest;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.OrgSortRequest;
import com.jc.oa.hros.org.service.OrgJobCategoryWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 岗位类别写端点: POST /api/org/job-category/&lt;action&gt; (envelope 同部门侧)。 */
@Tag(name = "组织架构-岗位类别", description = "岗位类别树维护/批量新建/一键生成/连带删除")
@RestController
@RequestMapping("/api/org/job-category")
@RequiredArgsConstructor
public class OrgJobCategoryController {

    private final OrgJobCategoryWriteService writeService;

    @RequiresPoint(OrgConstants.CATEGORY_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "批量新增岗位类别", description = "原站 add 批量制: 单发也要包 {groups:[{title, supJobTitleGroupId}]}, "
            + "回 ids[]; 上级可空但传了必须存在")
    public ApiResult<JobCategoryIdsView> save(@Valid @RequestBody JobCategorySaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(OrgConstants.CATEGORY_EDIT_POINT)
    @PostMapping("/auto-add")
    @Operation(summary = "按模板一键生成岗位类别", description = "原站 auto_add: template 嵌套直传, "
            + "partial 语义 {success:[ids], error:[{title,errmsg}]}")
    public ApiResult<JobCategoryAutoAddResult> autoAdd(
            @Valid @RequestBody JobCategoryAutoAddRequest req) {
        return ApiResult.ok(writeService.autoAdd(req));
    }

    @RequiresPoint(OrgConstants.CATEGORY_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除岗位类别", description = "整棵子树连带删 (原站无下级拦截); 子树内有岗位引用即拒")
    public ApiResult<Void> delete(@Valid @RequestBody OrgIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.CATEGORY_EDIT_POINT)
    @PostMapping("/sort")
    @Operation(summary = "类别移动排序", description = "一期只更新 sort 值")
    public ApiResult<Void> sort(@Valid @RequestBody OrgSortRequest req) {
        writeService.updateSort(req);
        return ApiResult.ok(null);
    }
}
