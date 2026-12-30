package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobPositionAddRequest;
import com.jc.oa.hros.org.dto.JobPositionBatchDeleteRequest;
import com.jc.oa.hros.org.dto.JobPositionMergeRequest;
import com.jc.oa.hros.org.dto.JobPositionSortRequest;
import com.jc.oa.hros.org.dto.JobPositionView;
import com.jc.oa.hros.org.service.OrgJobPositionWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 职务字典写端点: POST /api/org/job-position/&lt;action&gt;
 * 对齐原站 /api/orgs/job_position/{add,merge,delete,set_sort} (沙箱改连字符命名)。
 */
@Tag(name = "组织架构-职务", description = "职务扁平字典维护")
@RestController
@RequestMapping("/api/org/job-position")
@RequiredArgsConstructor
public class OrgJobPositionController {

    private final OrgJobPositionWriteService writeService;

    @RequiresPoint(OrgConstants.JOB_SYSTEM_EDIT_POINT)
    @PostMapping("/add")
    @Operation(summary = "新增职务", description = "原站 job_position/add: 必填 name, 重名不拦")
    public ApiResult<JobPositionView> add(@Valid @RequestBody JobPositionAddRequest req) {
        return ApiResult.ok(writeService.add(req));
    }

    @RequiresPoint(OrgConstants.JOB_SYSTEM_EDIT_POINT)
    @PostMapping("/merge")
    @Operation(summary = "合并职务", description = "原站 job_position/merge: 源职务对外消失, 目标保留")
    public ApiResult<Void> merge(@Valid @RequestBody JobPositionMergeRequest req) {
        writeService.merge(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.JOB_SYSTEM_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "批量删除职务", description = "原站 job_position/delete {ids:[]}")
    public ApiResult<Void> delete(@Valid @RequestBody JobPositionBatchDeleteRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.JOB_SYSTEM_EDIT_POINT)
    @PostMapping("/set-sort")
    @Operation(summary = "职务重排", description = "原站 job_position/set_sort; 载荷形状沙箱裁量 {sortList:[{id,sort}]}")
    public ApiResult<Void> setSort(@Valid @RequestBody JobPositionSortRequest req) {
        writeService.updateSort(req);
        return ApiResult.ok(null);
    }
}
