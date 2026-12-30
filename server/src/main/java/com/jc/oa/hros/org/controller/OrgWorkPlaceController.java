package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.WorkPlaceCreateRequest;
import com.jc.oa.hros.org.dto.WorkPlaceUpdateRequest;
import com.jc.oa.hros.org.dto.WorkPlaceView;
import com.jc.oa.hros.org.service.OrgWorkPlaceWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作地点写端点: POST /api/org/work-place/&lt;action&gt;
 * 对齐原站 /api/orgs/work_place/{create,update,delete} (§7.7; 沙箱改连字符命名)。
 */
@Tag(name = "组织架构-工作地点", description = "工作地点维护")
@RestController
@RequestMapping("/api/org/work-place")
@RequiredArgsConstructor
public class OrgWorkPlaceController {

    private final OrgWorkPlaceWriteService writeService;

    @RequiresPoint(OrgConstants.WORKPLACE_EDIT_POINT)
    @PostMapping("/create")
    @Operation(summary = "新建工作地点", description = "原站 work_place/create: 必填 name + address + "
            + "province_id; city_id 可空 (沙箱区划字典)")
    public ApiResult<WorkPlaceView> create(@Valid @RequestBody WorkPlaceCreateRequest req) {
        return ApiResult.ok(writeService.create(req));
    }

    @RequiresPoint(OrgConstants.WORKPLACE_EDIT_POINT)
    @PostMapping("/update")
    @Operation(summary = "编辑工作地点", description = "原站 work_place/update: 名称/地址/区划可改")
    public ApiResult<WorkPlaceView> update(@Valid @RequestBody WorkPlaceUpdateRequest req) {
        return ApiResult.ok(writeService.update(req));
    }

    @RequiresPoint(OrgConstants.WORKPLACE_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除工作地点", description = "原站 work_place/delete: 单条逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody OrgIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
