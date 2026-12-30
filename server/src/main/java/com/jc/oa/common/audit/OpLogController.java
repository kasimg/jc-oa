package com.jc.oa.common.audit;

import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作审计读端点 (轮6 ③): GET /api/sys/op-log 分页。
 * 读闸走 @PreAuthorize (红线 3: @RequiresPoint 只管写), 权限点 system:oplog:list
 * = V37 种子仅授 admin —— 无前端页面, 先给接口排查用, 页面二期。
 */
@Tag(name = "操作审计", description = "全站写端点审计查询")
@RestController
@RequestMapping("/api/sys/op-log")
@RequiredArgsConstructor
public class OpLogController {

    private final OpLogQuery query;

    @GetMapping
    @Operation(summary = "审计分页", description = "created_at 倒序; user/日期过滤")
    @PreAuthorize("@perm.has('system:oplog:list')")
    public ApiResult<OpLogPageView> page(@RequestParam(defaultValue = AuditConstants.PAGE_DEFAULT) long page,
            @RequestParam(defaultValue = AuditConstants.SIZE_DEFAULT) long size,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to) {
        return ApiResult.ok(query.page(page, size, userId, from, to));
    }
}
