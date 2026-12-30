package com.jc.oa.flow.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.flow.FlowConstants;
import com.jc.oa.flow.dto.FlowInstsReadResult;
import com.jc.oa.flow.dto.FlowTypesReadResult;
import com.jc.oa.flow.service.FlowQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * flow 域只读历史端点 (V169 刀B 起引擎退役, 本控制器是 flow 包唯一 HTTP 面):
 * GET /api/flowTypes、/api/flowInsts —— 键名 = readKey = 现 policy 键, 经 {@link ReadGate}
 * 过闸出壳 {rows, hiddenColumns}; 数据源与 {@link FlowQueryService} 同一 (两口一源)。
 * 两键 scope=all readRoles=* 无行裁; 行内 by/byName/steps.who/acct/role 均为服务端已解析
 * (sys_user/sys_role 反查本域内完成), 无跨域显示键零 Q-C 落点; flowInsts 行包砍
 * defId/defVer/dept 三零消费死键 (Q-6, 两包有意不同不对拍)。消费方 = /flowrec
 * 「历史审批记录 (只读)」入口; 写侧十端点已随 V169 菜单/点退役全删 (flowHooks 端点同刀删)。
 */
@Tag(name = "自定义流程", description = "流程模板/审批实例 (只读历史)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FlowReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final FlowQueryService queryService;

    @GetMapping("/flowTypes")
    @Operation(summary = "流程模板定义行集",
            description = "ReadGate 过闸 (scope=all 全量直发); 行 11 键全活零可砍直发 "
                    + "(flow_form.id ASC; fields/nodes/hooks 动态 JSON 原样透传)")
    public ApiResult<FlowTypesReadResult> flowTypes() {
        return ApiResult.ok(gate.page(FlowConstants.KEY_FLOW_TYPES,
                queryService.typeRows(), roles.current(), FlowTypesReadResult::new));
    }

    @GetMapping("/flowInsts")
    @Operation(summary = "审批实例行集",
            description = "ReadGate 过闸 (scope=all 全量直发); 行包 15 键 (Q-6 砍 defId/defVer/dept "
                    + "三零消费死键, 聚合/写回读详情 View 全量不动); flow_instance.id DESC 顶新")
    public ApiResult<FlowInstsReadResult> flowInsts() {
        return ApiResult.ok(gate.page(FlowConstants.KEY_FLOW_INSTS,
                queryService.instRowViews(), roles.current(), FlowInstsReadResult::new));
    }
}
