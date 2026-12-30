package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.service.PayrollItemWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工资项目写端点 (薪酬第一刀): POST /api/payroll/item/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (SAL-1xxx)。
 * 系统项目标记只由播种产生 (写侧恒 false, 差异②); 删除双守卫 = 系统禁删 + 被模板引用拒删。
 */
@Tag(name = "薪酬-工资项目", description = "工资项目新增/编辑、启停、删除")
@RestController
@RequestMapping("/api/payroll-confidential/item")
@RequiredArgsConstructor
public class PayrollConfidentialItemController {

    private final PayrollItemWriteService writeService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_ITEM_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑工资项目", description = "id 空 = 新增; 名称未删行内唯一 (SAL-1002); "
            + "类别 1 应发/2 扣项 (SAL-1003); 排序 0~9999 (SAL-1006); 四布尔属性未传回落默认口径; "
            + "is_system/enabled 不吃 save (启停只走 toggle)")
    public ApiResult<PayrollItemView> save(@Valid @RequestBody PayrollItemSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_ITEM_EDIT_POINT)
    @PostMapping("/toggle")
    @Operation(summary = "启用/停用工资项目", description = "翻转启停单列 (停用 = 展示位口径, "
            + "既有模板快照引用不清退〔自研定案〕); 查无/非数字 SAL-1001; 回显项目行")
    public ApiResult<PayrollItemView> toggle(@Valid @RequestBody PayrollIdRequest req) {
        return ApiResult.ok(writeService.toggle(req));
    }

    @RequiresPoint(PayrollConfidentialConstants.CONF_ITEM_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除工资项目", description = "逻辑删; 系统内置项目禁删 SAL-1005; "
            + "仍被模板列定义引用拒删 SAL-1004 (先改模板)")
    public ApiResult<Void> delete(@Valid @RequestBody PayrollIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
