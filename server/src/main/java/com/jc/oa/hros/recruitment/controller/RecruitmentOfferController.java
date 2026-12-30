package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferReplyRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferView;
import com.jc.oa.hros.recruitment.service.RecruitmentOfferWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Offer 链写端点 (V116 深化第二刀): POST /api/recruitment/offer/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (REC-1xxx)。
 * 新建只许 50 录用档候选人 (REC-1071) 且一人一张有效 offer (REC-1072, partial unique 兜底);
 * 编辑只许待发草稿 (REC-1075); 动作状态机 send/accept/decline/withdraw 非法源态显式拒 (REC-1076);
 * 已接受 Offer 是候选人 50→53 跃迁前置闸证据 (闸在 candidate/transition, REC-1077)。
 * Offer 模板/触达通知/候选人门户自助回执不做 (recruitment.md 回填)。
 */
@Tag(name = "招聘-Offer", description = "Offer 签发/编辑、发送、接受、拒绝、撤回")
@RestController
@RequestMapping("/api/recruitment/offer")
@RequiredArgsConstructor
public class RecruitmentOfferController {

    private final RecruitmentOfferWriteService writeService;

    @RequiresPoint(RecruitmentConstants.OFFER_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "签发/编辑 Offer", description = "id 空 = 新建草稿 (恒 1 待发; 候选人非 50 录用档拒 REC-1071, "
            + "已有有效 offer 拒 REC-1072); 薪资文案+金额 (金额 0~999999.99 REC-1074)、预计入职日/有效期严格 "
            + "yyyy-MM-dd (REC-1073); 编辑仅待发窗口且不换候选人 (REC-1075)")
    public ApiResult<RecruitmentOfferView> save(@Valid @RequestBody RecruitmentOfferSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(RecruitmentConstants.OFFER_EDIT_POINT)
    @PostMapping("/send")
    @Operation(summary = "发送 Offer", description = "待发 → 已发待接受 (落发出时间); 其余源态拒 REC-1076")
    public ApiResult<RecruitmentOfferView> send(@Valid @RequestBody RecruitmentIdRequest req) {
        return ApiResult.ok(writeService.send(req));
    }

    @RequiresPoint(RecruitmentConstants.OFFER_EDIT_POINT)
    @PostMapping("/accept")
    @Operation(summary = "接受 Offer", description = "已发待接受 → 已接受 (终局定格); opinion = 候选人回复意见留痕; "
            + "已接受是 50→53 已入职跃迁的前置证据 (REC-1077)")
    public ApiResult<RecruitmentOfferView> accept(@Valid @RequestBody RecruitmentOfferReplyRequest req) {
        return ApiResult.ok(writeService.accept(req));
    }

    @RequiresPoint(RecruitmentConstants.OFFER_EDIT_POINT)
    @PostMapping("/decline")
    @Operation(summary = "拒绝 Offer", description = "已发待接受 → 已拒绝 (终局定格); opinion = 拒绝动因留痕")
    public ApiResult<RecruitmentOfferView> decline(@Valid @RequestBody RecruitmentOfferReplyRequest req) {
        return ApiResult.ok(writeService.decline(req));
    }

    @RequiresPoint(RecruitmentConstants.OFFER_EDIT_POINT)
    @PostMapping("/withdraw")
    @Operation(summary = "撤回 Offer", description = "待发或已发待接受 → 已撤回 (终局定格, 释放有效 offer 占位, "
            + "之后可再签新 Offer = 原站重发的等价形态); 终局态拒 REC-1076")
    public ApiResult<RecruitmentOfferView> withdraw(@Valid @RequestBody RecruitmentIdRequest req) {
        return ApiResult.ok(writeService.withdraw(req));
    }
}
