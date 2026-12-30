package com.jc.oa.inquiry.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.inquiry.InquiryConstants;
import com.jc.oa.inquiry.dto.InquiryLinkRequest;
import com.jc.oa.inquiry.dto.InquiryLostRequest;
import com.jc.oa.inquiry.dto.InquirySaveRequest;
import com.jc.oa.inquiry.dto.InquiryView;
import com.jc.oa.inquiry.service.InquiryWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 询报价写端点: POST /api/inquiry/&lt;action&gt; (save/lost/link), 全挂 act:inquiry.edit;
 * HTTP 恒 200, 业务失败走 envelope code (INQ-0001~0005); 不产生应收应付等经营金额.
 */
@Tag(name = "询报价记录-写", description = "新建/编辑/标记未成交/关联项目")
@RestController
@RequestMapping("/api/inquiry")
@RequiredArgsConstructor
public class InquiryWriteController {

    private final InquiryWriteService writeService;

    @RequiresPoint(InquiryConstants.EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新建/编辑询报价记录",
            description = "无项目编号也可保存; 客户可填客户档案或潜在客户名称; 改价/改业务时间须带变更原因留痕")
    public ApiResult<InquiryView> save(@RequestBody InquirySaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(InquiryConstants.EDIT_POINT)
    @PostMapping("/lost")
    @Operation(summary = "标记未成交", description = "保留记录与可选原因; 长期可查且不影响任何经营金额; 已成交不可再标未成交")
    public ApiResult<InquiryView> lost(@RequestBody InquiryLostRequest req) {
        return ApiResult.ok(writeService.markLost(req));
    }

    @RequiresPoint(InquiryConstants.EDIT_POINT)
    @PostMapping("/link")
    @Operation(summary = "关联项目 (按项目编号)", description = "成交立项后把已有询报价记录关联到目标项目, 双向追溯最初条件; 已未成交不可关联")
    public ApiResult<InquiryView> link(@RequestBody InquiryLinkRequest req) {
        return ApiResult.ok(writeService.link(req));
    }
}
