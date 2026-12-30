package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgIdRequest;
import com.jc.oa.hros.org.dto.PositionDisableRequest;
import com.jc.oa.hros.org.dto.PositionLevelRangeRequest;
import com.jc.oa.hros.org.dto.PositionLevelRangeResultView;
import com.jc.oa.hros.org.dto.PositionMergeRequest;
import com.jc.oa.hros.org.dto.PositionReEnableRequest;
import com.jc.oa.hros.org.dto.PositionRelationUpdateRequest;
import com.jc.oa.hros.org.dto.PositionRelationView;
import com.jc.oa.hros.org.dto.PositionSaveRequest;
import com.jc.oa.hros.org.dto.PositionValidNameRequest;
import com.jc.oa.hros.org.dto.PositionValidNameView;
import com.jc.oa.hros.org.dto.PositionView;
import com.jc.oa.hros.org.service.OrgPositionLevelRangeWriteService;
import com.jc.oa.hros.org.service.OrgPositionLifecycleWriteService;
import com.jc.oa.hros.org.service.OrgPositionMergeWriteService;
import com.jc.oa.hros.org.service.OrgPositionQueryService;
import com.jc.oa.hros.org.service.OrgPositionRelationWriteService;
import com.jc.oa.hros.org.service.OrgPositionWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 岗位写端点: POST /api/org/position/&lt;action&gt; (envelope 同部门侧)。 */
@Tag(name = "组织架构-岗位", description = "岗位主档维护/停启/名称查重")
@RestController
@RequestMapping("/api/org/position")
@RequiredArgsConstructor
public class OrgPositionController {

    private final OrgPositionWriteService writeService;
    private final OrgPositionLifecycleWriteService lifecycleWriteService;
    private final OrgPositionMergeWriteService mergeWriteService;
    private final OrgPositionRelationWriteService relationWriteService;
    private final OrgPositionLevelRangeWriteService levelRangeWriteService;
    private final OrgPositionQueryService queryService;

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑岗位", description = "add 仅 name 必填; 全字段; 编号非空未删行内唯一; "
            + "类别/部门/职级可空但传了必须存在")
    public ApiResult<PositionView> save(@Valid @RequestBody PositionSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除岗位", description = "一期岗位无他表引用, 直接逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody OrgIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/disable")
    @Operation(summary = "停用岗位", description = "id 必填; 停用日期/原因可空; 重复停用幂等, 每次写留痕")
    public ApiResult<PositionView> disable(@Valid @RequestBody PositionDisableRequest req) {
        return ApiResult.ok(lifecycleWriteService.disable(req));
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/re-enable")
    @Operation(summary = "启用岗位", description = "id+name 必填; name 须与停用前一致 (改名式还原)")
    public ApiResult<PositionView> reEnable(@Valid @RequestBody PositionReEnableRequest req) {
        return ApiResult.ok(lifecycleWriteService.reEnable(req));
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/merge")
    @Operation(summary = "合并岗位", description = "srcId/destId 须存在且不同; 源岗位逻辑删后对外消失, "
            + "源岗位员工经领域事件改挂目标岗位, 目标岗位留痕「X 并入 Y」")
    public ApiResult<Void> merge(@Valid @RequestBody PositionMergeRequest req) {
        mergeWriteService.merge(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/relation")
    @Operation(summary = "保存汇报关系", description = "parentJobTitle/childrenJobTitle 必须为数组; "
            + "双向一致由关系边表保证; 成环 ORG-1085")
    public ApiResult<PositionRelationView> relation(
            @Valid @RequestBody PositionRelationUpdateRequest req) {
        return ApiResult.ok(relationWriteService.update(req));
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/level-range")
    @Operation(summary = "保存职级范围", description = "三键均为数组 (单值报 COMMON-0001); "
            + "元素须为存在的职级; 回显落库值与 relatedCount")
    public ApiResult<PositionLevelRangeResultView> levelRange(
            @Valid @RequestBody PositionLevelRangeRequest req) {
        return ApiResult.ok(levelRangeWriteService.update(req));
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/valid-exist-name")
    @Operation(summary = "岗位名称查重", description = "原站 valid_exist_name: isValid=true 表示查到同名行; "
            + "existObjs 带 id/name/status, 编辑态可传 id 排除自身")
    public ApiResult<PositionValidNameView> validExistName(
            @Valid @RequestBody PositionValidNameRequest req) {
        return ApiResult.ok(queryService.validName(req));
    }
}
