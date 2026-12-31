package com.jc.oa.common.trail.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.trail.dto.TimelineQuery;
import com.jc.oa.common.trail.dto.TimelineReadResult;
import com.jc.oa.common.trail.service.BizTrailQueryService;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统一业务时间线读端点 (ticket 02): GET /api/bizTimeline。
 * 读键 bizTimeline 经 ReadGate pageByProjectTabs 过闸 (scope=serverFiltered 按项目页签权限点裁行 + 供应商 self 白名单不变);
 * 服务内先做角色可见范围 (客户敏感侧/供应商可见) 与字段脱敏, 响应壳 {rows, hiddenColumns}。
 */
@Tag(name = "业务留痕", description = "统一业务时间线与当次变更详情 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class BizTimelineController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final BizTrailQueryService queryService;

    @GetMapping("/bizTimeline")
    @Operation(summary = "统一业务时间线",
            description = "按项目/单据/单据类型/操作人/时间/事件类型筛选; 四类留痕 (原始凭证及识别结果/字段变更/"
                    + "状态流转/对账确认快照) 带详情; 服务端按角色裁客户敏感侧与脱敏金额/说明")
    public ApiResult<TimelineReadResult> bizTimeline(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String doc,
            @RequestParam(required = false) String docType,
            @RequestParam(required = false) String operator,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String event) {
        RoleView role = roles.current();
        TimelineQuery query = TimelineQuery.of(project, doc, docType, operator, from, to, event);
        return ApiResult.ok(gate.pageByProjectTabs(BootstrapKeys.BIZ_TIMELINE,
                queryService.timeline(query, role), role, pointGate, TimelineReadResult::new));
    }
}
