package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobChannelSaveRequest;
import com.jc.oa.hros.org.dto.JobChannelView;
import com.jc.oa.hros.org.dto.JobGroupSaveRequest;
import com.jc.oa.hros.org.dto.JobGroupView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.service.OrgJobChannelWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 职级通道/分组写端点: POST /api/org/job-{channel,group}/&lt;action&gt;
 * (原站 job_level/channel/* 与 job_level/group/*, 路径改沙箱 /api/org 风格)。
 */
@Tag(name = "组织架构-职级通道", description = "职级通道与分组维护")
@RestController
@RequestMapping("/api/org")
@RequiredArgsConstructor
public class OrgJobChannelController {

    private final OrgJobChannelWriteService writeService;

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/job-channel/save")
    @Operation(summary = "新增职级通道", description = "名称必填且未删行内唯一; is_group 服务端不约束")
    public ApiResult<JobChannelView> saveChannel(@Valid @RequestBody JobChannelSaveRequest req) {
        return ApiResult.ok(writeService.addChannel(req));
    }

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/job-channel/delete")
    @Operation(summary = "删除职级通道", description = "通道下还有分组或职级即拒")
    public ApiResult<Void> deleteChannel(@Valid @RequestBody OrgIdRequest req) {
        writeService.deleteChannel(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/job-group/save")
    @Operation(summary = "新增职级分组", description = "所属通道必填; 同通道内分组名唯一")
    public ApiResult<JobGroupView> saveGroup(@Valid @RequestBody JobGroupSaveRequest req) {
        return ApiResult.ok(writeService.addGroup(req));
    }

    @RequiresPoint(OrgConstants.JOB_LEVEL_EDIT_POINT)
    @PostMapping("/job-group/delete")
    @Operation(summary = "删除职级分组", description = "分组下还有职级即拒")
    public ApiResult<Void> deleteGroup(@Valid @RequestBody OrgIdRequest req) {
        writeService.deleteGroup(req);
        return ApiResult.ok(null);
    }
}
