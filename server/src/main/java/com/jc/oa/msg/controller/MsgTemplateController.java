package com.jc.oa.msg.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.msg.MsgConstants;
import com.jc.oa.msg.dto.MsgTemplateRequest.Restore;
import com.jc.oa.msg.dto.MsgTemplateRequest.Save;
import com.jc.oa.msg.dto.MsgTemplateView.ListResult;
import com.jc.oa.msg.dto.MsgTemplateView.Row;
import com.jc.oa.msg.service.MsgTemplateQuery;
import com.jc.oa.msg.service.MsgTemplateWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 消息模板管理端点 —— GET /api/msg/templates (列表 + 变量契约 + 留痕);
 * POST /api/msg/template-save (保存标题/正文) 与 /api/msg/template-restore (恢复默认)。
 * HTTP 恒 200, 业务失败走 envelope code (MSG-0003 ~ MSG-0010)。
 */
@Tag(name = "消息中心", description = "消息模板管理与变量契约校验")
@RestController
@RequestMapping("/api/msg")
@RequiredArgsConstructor
public class MsgTemplateController {

    private final MsgTemplateQuery query;
    private final MsgTemplateWriteService writeService;

    @GetMapping("/templates")
    @Operation(summary = "模板列表", description = "含代码侧变量契约 (label/type/sample) 与编辑留痕; 未注册模板 editable=false")
    @PreAuthorize("@perm.has('system:msgtemplate:list')")
    public ApiResult<ListResult> list() {
        return ApiResult.ok(query.list());
    }

    @PostMapping("/template-save")
    @Operation(summary = "保存模板", description = "标题/正文必填; 占位符集合必须与代码变量契约完全一致")
    @RequiresPoint(MsgConstants.TPL_UPDATE_POINT)
    public ApiResult<Row> save(@RequestBody Save req) {
        return ApiResult.ok(writeService.save(req));
    }

    @PostMapping("/template-restore")
    @Operation(summary = "恢复默认模板", description = "标题/正文回 default_* 种子; 追加留痕")
    @RequiresPoint(MsgConstants.TPL_UPDATE_POINT)
    public ApiResult<Row> restore(@RequestBody Restore req) {
        return ApiResult.ok(writeService.restore(req));
    }
}
