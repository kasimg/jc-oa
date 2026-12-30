package com.jc.oa.hros.payroll.controller;

import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.PayrollGroupDetailView;
import com.jc.oa.hros.payroll.dto.PayrollGroupSaveRequest;
import com.jc.oa.hros.payroll.service.PayrollGroupWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤组薪资配置写端点 (V291 合组刀): POST /api/payroll/group/save;
 * HTTP 恒 200, 业务失败走 envelope code (SAL-1xxx)。
 * 薪资配置挂在考勤组上: 按 attendanceGroupId upsert, 无改绑/启停/删除端点
 * (成员挂摘与组删停统一在考勤组页面)。
 */
@Tag(name = "薪酬-薪资配置", description = "考勤组薪资设置新增/编辑")
@RestController
@RequestMapping("/api/payroll-confidential/group")
@RequiredArgsConstructor
public class PayrollConfidentialGroupController {

    private final PayrollGroupWriteService writeService;

    @RequiresPoint(PayrollConfidentialConstants.CONF_GROUP_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑考勤组薪资设置", description = "按 attendanceGroupId upsert "
            + "(该考勤组没有配置即新增, 已有即编辑); 考勤组须未删存在 (SAL-1026); "
            + "发薪日与计薪周期起止 1~31 (SAL-1023, 周期允许跨月口径); 模板须未删 (SAL-1022); "
            + "组名/启用位取绑定考勤组")
    public ApiResult<PayrollGroupDetailView> save(@Valid @RequestBody PayrollGroupSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }
}
