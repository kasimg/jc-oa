package com.jc.oa.supplier.controller;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.supplier.dto.SupplierDeleteApplyRequest;
import com.jc.oa.supplier.dto.SupplierDeleteApplyResult;
import com.jc.oa.supplier.dto.SupplierIdRequest;
import com.jc.oa.supplier.dto.SupplierInviteView;
import com.jc.oa.supplier.dto.SupplierInviteRequest;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.dto.SupplierRowView;
import com.jc.oa.supplier.dto.SupplierReviewRequest;
import com.jc.oa.supplier.service.SupplierChangeService;
import com.jc.oa.supplier.service.SupplierDeleteWriteService;
import com.jc.oa.supplier.service.SupplierSaveService;
import com.jc.oa.supplier.service.SupplierWriteService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供应商域写端点 (契约 §2) —— 动作式 POST /api/supplier/&lt;action&gt;, 动作名 = 契约
 * 「前端函数」列 (inviteSupplier/resendInvite/saveSupplier/submitChangeReq/reviewChangeReq/
 * toggleSupplierStatus)。HTTP 恒 200, 业务失败走 envelope code (SUP-0001~0008);
 * 返回 data = 重读后的该行聚合 (/invite 例外: 邀约信息 {id,url,token,expiresAt,account})。
 * 操作人一律会话 sys_user.nickname (A4), 请求体不含 who。
 *
 * <p>返回行端点脱敏走 Jackson 三件套 (PR4-4.3): SupplierRowView 顶层 capital/lastRevenue/
 * revShare + 嵌套 exp[].amount 挂 @Masked(HIDE), money=false 基线序列化期整字段不发 ——
 * 逐字节由 golden-face1 存真钉 (老链 narrowKey 平价轨随 FA2 末刀退役)。invite/resend 返回邀约
 * 信息非供应商行, 不接。</p>
 */
@Tag(name = "供应商管理", description = "邀约流/主档维护/变更双通道/停启用")
@RestController
@RequestMapping("/api/supplier")
@RequiredArgsConstructor
public class SupplierController {

    private final SupplierWriteService writeService;
    private final SupplierSaveService saveService;
    private final SupplierChangeService changeService;
    private final SupplierDeleteWriteService deleteWriteService;

    @RequiresPoint(SupplierConstants.EDIT_POINT)
    @PostMapping("/invite")
    public ApiResult<SupplierInviteView> invite(@Valid @RequestBody SupplierInviteRequest req) {
        return ApiResult.ok(writeService.invite(req));
    }

    @RequiresPoint(SupplierConstants.EDIT_POINT)
    @PostMapping("/resend-invite")
    public ApiResult<SupplierInviteView> resendInvite(@Valid @RequestBody SupplierIdRequest req) {
        return ApiResult.ok(writeService.resend(req));
    }

    @RequiresPoint(SupplierConstants.EDIT_POINT)
    @PostMapping("/save")
    public ApiResult<SupplierRowView> save(@Valid @RequestBody SupplierProfileRequest req) {
        return ApiResult.ok(saveService.save(req));
    }

    @RequiresPoint(SupplierConstants.SELF_EDIT_POINT)
    @PostMapping("/change-submit")
    public ApiResult<SupplierRowView> changeSubmit(@Valid @RequestBody SupplierProfileRequest req) {
        return ApiResult.ok(changeService.submit(req));
    }

    /** 草稿口 (丙4): 跳过全部校验存 draft_payload; 会话模式照 /change-submit (供应商自助点) */
    @RequiresPoint(SupplierConstants.SELF_EDIT_POINT)
    @PostMapping("/draft-save")
    public ApiResult<SupplierRowView> draftSave(@Valid @RequestBody SupplierProfileRequest req) {
        return ApiResult.ok(writeService.saveDraft(req));
    }

    @RequiresPoint(SupplierConstants.EDIT_POINT)
    @PostMapping("/change-review")
    public ApiResult<SupplierRowView> changeReview(@Valid @RequestBody SupplierReviewRequest req) {
        return ApiResult.ok(changeService.review(req));
    }

    @RequiresPoint(SupplierConstants.EDIT_POINT)
    @PostMapping("/toggle")
    public ApiResult<SupplierRowView> toggle(@Valid @RequestBody SupplierIdRequest req) {
        return ApiResult.ok(writeService.toggle(req));
    }

    @RequiresPoint(SupplierConstants.DELETE_POINT)
    @PostMapping("/delete-apply")
    public ApiResult<SupplierDeleteApplyResult> deleteApply(
            @Valid @RequestBody SupplierDeleteApplyRequest req) {
        return ApiResult.ok(deleteWriteService.applyDelete(req));
    }
}
