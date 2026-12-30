package com.jc.oa.hros.approval.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefView;
import com.jc.oa.hros.approval.mapping.ApprovalMapping;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 流程定义写端点 (V163 刀A): 画布整树保存, 每型一条 upsert。审批闸 = 功能点
 * approval.flowdef.edit (admin 基线持有); 树结构/维度元数据闸在保存口显式拒
 * (APR-1093 族)。route 保存口退役只读后, 本端点是流程配置唯一写口; 刀2 起变体体系与
 * 流程级发起范围双退役, 树内 initiator 条件只做路由分流 (发起全员)。
 */
@Tag(name = "审批-流程设计", description = "流程定义树整树保存 (V163 企微同款画布)")
@RestController
@RequestMapping("/api/approval/flowdef")
@RequiredArgsConstructor
public class ApprovalFlowDefController {

    private final ApprovalFlowDefWriteService writeService;

    @RequiresPoint(ApprovalConstants.FLOW_DEF_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "保存流程模板 (刀2 变体/发起范围退役)", description = "每型恰一默认行"
            + "按型 upsert; 整树校验: 分支必配默认/条件分支、嵌套深度≤5、每组≤10 条件分支、"
            + "节点≤30、条件维度 ∈ 预设集 (按类型/控件/组件推导; condDims 开关退役, 发起人条件"
            + "三型载荷闸) 与链级配置码闸; 树内 initiator 条件只做路由分流 (发起全员); "
            + "非法显式拒 APR-1093 族")
    public ApiResult<ApprovalFlowDefView> save(@Valid @RequestBody ApprovalFlowDefSaveRequest req) {
        return ApiResult.ok(ApprovalMapping.flowDefView(writeService.save(req)));
    }
}
