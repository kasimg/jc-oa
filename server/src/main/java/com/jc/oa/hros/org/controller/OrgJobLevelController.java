package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobLevelBulkAddRequest;
import com.jc.oa.hros.org.dto.JobLevelBulkAddResultView;
import com.jc.oa.hros.org.dto.JobLevelSaveRequest;
import com.jc.oa.hros.org.dto.JobLevelTemplateRequest;
import com.jc.oa.hros.org.dto.JobLevelTemplateResultView;
import com.jc.oa.hros.org.dto.JobLevelView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.service.OrgJobLevelWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 职级写端点: POST /api/org/job-level/&lt;action&gt; (envelope 同部门侧)。 */
@Tag(name = "组织架构-职级", description = "职级 (序列 × 档级) 维护")
@RestController
@RequestMapping("/api/org/job-level")
@RequiredArgsConstructor
public class OrgJobLevelController {

    private final OrgJobLevelWriteService writeService;

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑职级", description = "名称+职等 (1~100) 必填; 挂通道/分组; 旧字段兼容")
    public ApiResult<JobLevelView> save(@Valid @RequestBody JobLevelSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/bulk-add")
    @Operation(summary = "按职等批量建级", description = "原站 job_level/bulk_add; 命名「分组名-职等」/「通道名-职等」")
    public ApiResult<JobLevelBulkAddResultView> bulkAdd(
            @Valid @RequestBody JobLevelBulkAddRequest req) {
        return ApiResult.ok(writeService.bulkAdd(req));
    }

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/templates")
    @Operation(summary = "套用职级模板", description = "原站 POST-only; 沙箱只落管理通道 6 级一套")
    public ApiResult<JobLevelTemplateResultView> applyTemplate(
            @Valid @RequestBody JobLevelTemplateRequest req) {
        return ApiResult.ok(writeService.applyTemplate(req));
    }

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除职级", description = "该职级已被岗位引用即拒 (需先改挂岗位)")
    public ApiResult<Void> delete(@Valid @RequestBody OrgIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
