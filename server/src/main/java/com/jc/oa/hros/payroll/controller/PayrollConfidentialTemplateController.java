package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.service.PayrollTemplateWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工资表模板写端点 (薪酬第一刀): POST /api/payroll/template/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (SAL-1xxx)。
 * 模板 = 项目有序列定义 (第二刀建月度表时快照进表头); 删除受组引用守卫。
 */
@Tag(name = "薪酬-工资表模板", description = "工资表模板新增/编辑、删除")
@RestController
@RequestMapping("/api/payroll-confidential/template")
@RequiredArgsConstructor
public class PayrollConfidentialTemplateController {

    private final PayrollTemplateWriteService writeService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_TEMPLATE_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑工资表模板", description = "id 空 = 新增; 模板名未删行内唯一 (SAL-1012); "
            + "itemIds 项目 id 有序数组去重保序落列定义, 逐个须为未删项目 (SAL-1013, 停用允许快照引用)")
    public ApiResult<PayrollTemplateView> save(@Valid @RequestBody PayrollTemplateSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_TEMPLATE_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除工资表模板", description = "逻辑删; 仍被薪资组挂载拒删 SAL-1014 (先改组或删除组)")
    public ApiResult<Void> delete(@Valid @RequestBody PayrollIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
