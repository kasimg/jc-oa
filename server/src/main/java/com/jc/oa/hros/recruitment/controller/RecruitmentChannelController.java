package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelView;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.service.RecruitmentChannelWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 渠道写端点: POST /api/recruitment/channel/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (REC-1xxx)。
 * 一期渠道 = save 携带启停 (不另设 toggle 端点, YAGNI) + 删除守卫;
 * 颜色列/外部招聘网站对接不做 (V110 注释)。
 */
@Tag(name = "招聘-渠道", description = "渠道新增/编辑 (含启停) 与删除")
@RestController
@RequestMapping("/api/recruitment/channel")
@RequiredArgsConstructor
public class RecruitmentChannelController {

    private final RecruitmentChannelWriteService writeService;

    @RequiresPoint(RecruitmentConstants.CHANNEL_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑渠道", description = "id 空 = 新增; 渠道名未删行内唯一 (REC-1002); "
            + "排序值域 0~9999 (REC-1003); enabled 未传默认启用")
    public ApiResult<RecruitmentChannelView> save(@Valid @RequestBody RecruitmentChannelSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(RecruitmentConstants.CHANNEL_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除渠道", description = "仍有未删候选人挂档不可删 (REC-1030, 先清/转候选人); 逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody RecruitmentIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
