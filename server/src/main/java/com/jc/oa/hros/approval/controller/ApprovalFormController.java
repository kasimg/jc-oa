package com.jc.oa.hros.approval.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.approval.dto.ApprovalActRequest;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.approval.dto.ApprovalRejectRequest;
import com.jc.oa.hros.approval.dto.ApprovalResubmitRequest;
import com.jc.oa.hros.approval.dto.ApprovalUrgeRequest;
import com.jc.oa.hros.approval.dto.ApprovalUndoRequest;
import com.jc.oa.hros.approval.service.ApprovalCustomTypeValidator;
import com.jc.oa.hros.approval.service.ApprovalInitiatorScopeValidator;
import com.jc.oa.hros.approval.service.ApprovalWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审批单写端点: 动作式 POST /api/approval/form/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (APR-1xxx)。
 *
 * <p>权限口径 (2026-10-29 用户拍板「审批流与权限系统解耦, 指派即授权」): 流转面六端点
 * (发起/同意/驳回/撤销/催办/重提) 不挂功能点 —— 发起全员 (APR-1094 退役; 树内
 * initiator 条件只做路由, 发起侧只剩类型行 apply_hidden 停发闸 APR-1134),
 * 谁能动作由链内节点指派判 (APR-1030 族业务闸); 老功能点 approval.form.apply/review 是
 * 伪造的第二道授权模型 (FX6 同判, 老 flow 域 ArchUnit 白名单同款先例), 点行清理另立刀。
 * 设计器/流程配置写口 (flowdef/customtype) 仍挂点 —— 配流程是管理职能, 不随指派走。
 * 历史补录 /backfill (V277) 挂 approval.form.backfill 点 (仅 admin 基线持有), 并叠服务端 admin 闸。</p>
 */
@Tag(name = "审批-动作", description = "发起/同意/驳回/撤销")
@RestController
@RequestMapping("/api/approval/form")
@RequiredArgsConstructor
public class ApprovalFormController {

    private final ApprovalWriteService writeService;
    private final ApprovalCustomTypeValidator customTypeValidator;
    private final ApprovalInitiatorScopeValidator initiatorScopeValidator;

    @PostMapping("/apply")
    @Operation(summary = "发起审批", description = "类型内置三型 (9请假/10外出/12加班): "
            + "请假/加班起止必填, 外出仅起始日; 审批链显式指定 sys_user id 有序列表 1~10 级; "
            + "发起人取当前会话, 提交即「审批中」(无草稿态); 类型行 apply_hidden=true 拒 APR-1134; "
            + "流程首配发起申请节点且未命中当前操作人拒 APR-1094; 离职单强制本人 (APR-1140/1141)")
    public ApiResult<ApprovalDetailView> apply(@Valid @RequestBody ApprovalApplyRequest req) {
        customTypeValidator.checkApplyHidden(req.formType());
        initiatorScopeValidator.checkCurrentUserAllowed(req.formType());
        return ApiResult.ok(writeService.applySelf(req));
    }

    @RequiresPoint({ "approval.form.backfill" }) // 历史补录点 (V277; 一期仅 admin 基线持有)
    @PostMapping("/backfill")
    @Operation(summary = "历史补录 (仅管理员)", description = "企微导入试点 D4: 原申请人 applicantUserId + "
            + "原发起时间 applyTime (ISO yyyy-MM-ddTHH:mm) + 导入批次 importBatch 必填; "
            + "补录单按原时间落 created_at, 今日考勤/发起范围闸不重跑, 全链静默不发通知; "
            + "非 admin 拒 APR-1144, 申请人须可用账号 (APR-1145/1146)")
    public ApiResult<ApprovalDetailView> backfill(@Valid @RequestBody ApprovalApplyRequest req) {
        return ApiResult.ok(writeService.backfill(req));
    }

    @PostMapping("/approve")
    @Operation(summary = "同意", description = "仅当前节点应处理人 (APR-1030); 意见可空; "
            + "全链过完单据终局「已通过」")
    public ApiResult<ApprovalDetailView> approve(@Valid @RequestBody ApprovalActRequest req) {
        return ApiResult.ok(writeService.approve(req));
    }

    @PostMapping("/reject")
    @Operation(summary = "驳回", description = "仅当前节点应处理人; 意见必填 (APR-1050); "
            + "驳回即单据终局 (一期不做退回修改)")
    public ApiResult<ApprovalDetailView> reject(@Valid @RequestBody ApprovalRejectRequest req) {
        return ApiResult.ok(writeService.reject(req));
    }

    @PostMapping("/undo")
    @Operation(summary = "撤销", description = "仅发起人 (APR-1040) + 审批中 + 未审前 "
            + "(任一节点已动作 APR-1041 拒); 撤销原因 ≤50 字")
    public ApiResult<ApprovalDetailView> undo(@Valid @RequestBody ApprovalUndoRequest req) {
        return ApiResult.ok(writeService.undo(req));
    }

    @PostMapping("/urge")
    @Operation(summary = "催办 (V162)", description = "仅发起人 (APR-1089) + 审批中; 当前节点"
            + "未处理审批行每人一条站内信 (留痕即 sys_message 落库), 回提醒人数; "
            + "无人待处理 APR-1090")
    public ApiResult<Integer> urge(@Valid @RequestBody ApprovalUrgeRequest req) {
        return ApiResult.ok(writeService.urge(req));
    }

    @PostMapping("/resubmit")
    @Operation(summary = "重新提交 (V162)", description = "仅发起人 (APR-1091) + 仅「已驳回」"
            + "终局单 (APR-1092); 按旧单类型重走发起链路 (路由按当前配置现解析), "
            + "新单 resubmit_from_id 指回旧单, 旧单留痕原样保留")
    public ApiResult<ApprovalDetailView> resubmit(@Valid @RequestBody ApprovalResubmitRequest req) {
        return ApiResult.ok(writeService.resubmit(req));
    }
}
