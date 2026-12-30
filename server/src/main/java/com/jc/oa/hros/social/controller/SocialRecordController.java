package com.jc.oa.hros.social.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.social.SocialConstants;
import com.jc.oa.hros.social.dto.SocialRecordIdRequest;
import com.jc.oa.hros.social.dto.SocialRecordSaveRequest;
import com.jc.oa.hros.social.dto.SocialRecordView;
import com.jc.oa.hros.social.service.SocialWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 社保公积金写端点 (台账桩): POST /api/social/record/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (SOC-1xxx)。
 * 〔台账桩刻意不做〕社保局/公积金中心缴费申报对接、欠缴催缴、基数年审联动 —— 只留登记/编辑/停缴。
 */
@Tag(name = "社保公积金-登记", description = "缴纳记录登记/编辑、停缴 (台账桩)")
@RestController
@RequestMapping("/api/social/record")
@RequiredArgsConstructor
public class SocialRecordController {

    private final SocialWriteService writeService;

    @RequiresPoint(SocialConstants.EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "登记/编辑缴纳记录", description = "id 空 = 登记; 员工×年月×险种未删行内唯一 (SOC-1002); "
            + "员工存在 SOC-1006; 险种枚举 SOC-1003; 金额非负且 ≤ 列宽 (SOC-1005), 未传 = 新增落 0/编辑保留原值; "
            + "请求状态只收 1 正常/2 欠缴 (SOC-1004); 已停缴拒改 SOC-1007")
    public ApiResult<SocialRecordView> save(@Valid @RequestBody SocialRecordSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(SocialConstants.EDIT_POINT)
    @PostMapping("/stop")
    @Operation(summary = "停缴", description = "正常/欠缴 → 已停缴 (终态, 不可再改值/重复停缴 SOC-1007); "
            + "查无 SOC-1001")
    public ApiResult<SocialRecordView> stop(@Valid @RequestBody SocialRecordIdRequest req) {
        return ApiResult.ok(writeService.stop(req));
    }
}
