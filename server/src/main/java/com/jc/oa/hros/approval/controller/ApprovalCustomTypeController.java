package com.jc.oa.hros.approval.controller;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeDeleteRequest;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeReadResult;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeSaveRequest;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeSortRequest;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeToggleRequest;
import com.jc.oa.hros.approval.dto.ApprovalCustomTypeView;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import com.jc.oa.hros.approval.service.ApprovalCustomTypeWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 自定义审批类型端点 (本刀): 用户自建审批类型 (form_type 2000+ 服务端发号) 的
 * 读列表 + 新建/改名/启停/删除。写点全挂 {@code approval.flowdef.edit} —— 与流程
 * 定义同属「流程设计」页签配置面, 不另开权限点 (树点数不变)。删除守卫 = 该型已有
 * 审批单拒删 (APR-1096); 停用 = 不可再发起 (发起闸 ApprovalFactory APR-1095)。
 */
@Tag(name = "审批-自定义类型", description = "自定义审批类型管理 (2000+ 码段, 服务端发号)")
@RestController
@RequestMapping("/api/approval/customtype")
@RequiredArgsConstructor
public class ApprovalCustomTypeController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final ApprovalCustomTypeWriteService writeService;

    @GetMapping
    @Operation(summary = "自定义类型全集", description = "启用+停用全量行 (form_type 升序, 无分页), "
            + "登录即可读; 发起下拉/流程设计 chips/列表筛选共用")
    public ApiResult<ApprovalCustomTypeReadResult> list() {
        return ApiResult.ok(gate.page(ApprovalConstants.KEY_CUSTOM_TYPE,
                views(writeService.listAll()), roles.current(), ApprovalCustomTypeReadResult::new));
    }

    @RequiresPoint(ApprovalConstants.FLOW_DEF_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新建/改名/表单/组件绑定", description = "id 空 = 新建 (form_type 2000 起服务端发号), "
            + "id 非空 = 改名/备注; 名称必填 ≤100 字; controls 与 meta 成对整体替换表单 "
            + "(controls null = 表单不动), 未知控件 APR-1099 拒; component 三态 (null 不动/"
            + "空串解绑/键绑定), 换绑 APR-1102 拒")
    public ApiResult<ApprovalCustomTypeView> save(@Valid @RequestBody ApprovalCustomTypeSaveRequest req) {
        ApprovalCustomTypeEntity saved = !OaTexts.hasText(req.id())
                ? writeService.create(req.name(), req.remark(), req.controls(), req.meta(),
                        req.controlsFirst(), req.component())
                : writeService.rename(req.id(), req.name(), req.remark(), req.controls(),
                        req.meta(), req.controlsFirst(), req.component());
        return ApiResult.ok(ApprovalCustomTypeMapping.customTypeView(saved));
    }

    @RequiresPoint(ApprovalConstants.FLOW_DEF_EDIT_POINT)
    @PostMapping("/toggle")
    @Operation(summary = "启用/停用", description = "停用 = 不可再发起 (发起闸 APR-1095), "
            + "存量单与流程定义不受影响")
    public ApiResult<ApprovalCustomTypeView> toggle(
            @Valid @RequestBody ApprovalCustomTypeToggleRequest req) {
        return ApiResult.ok(ApprovalCustomTypeMapping.customTypeView(
                writeService.toggle(req.id(), req.enabled())));
    }

    @RequiresPoint(ApprovalConstants.FLOW_DEF_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除", description = "该型已有审批单 (含历史) 时拒删 APR-1096, 引导走停用; "
            + "删后码位不复用")
    public ApiResult<ApprovalCustomTypeView> delete(
            @Valid @RequestBody ApprovalCustomTypeDeleteRequest req) {
        return ApiResult.ok(ApprovalCustomTypeMapping.customTypeView(
                writeService.delete(req.id())));
    }

    @RequiresPoint(ApprovalConstants.FLOW_DEF_EDIT_POINT)
    @PostMapping("/sort")
    @Operation(summary = "列表重排 (刀3)", description = "{formType, sort} 数组一次性全量重排 "
            + "(同事务, 拖拽端按新序 1..n 落库); form_type 无未删行拒 APR-1133")
    public ApiResult<Void> sort(@Valid @RequestBody ApprovalCustomTypeSortRequest req) {
        writeService.reorder(req);
        return ApiResult.ok(null);
    }

    private static List<ApprovalCustomTypeView> views(List<ApprovalCustomTypeEntity> rows) {
        return rows.stream().map(ApprovalCustomTypeMapping::customTypeView).toList();
    }
}
