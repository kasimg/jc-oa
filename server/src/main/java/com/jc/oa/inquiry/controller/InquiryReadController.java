package com.jc.oa.inquiry.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.inquiry.InquiryConstants;
import com.jc.oa.inquiry.dto.InquiriesReadResult;
import com.jc.oa.inquiry.dto.InquiryView;
import com.jc.oa.inquiry.service.InquiryQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 询报价读端点: GET /api/inquiries (读键 inquiries) —— ReadGate 过闸出壳 {rows, hiddenColumns};
 * 执行侧 PM/员工/人事/供应商基线整键不发; 客户名称与报价金额/单价按字段权限脱敏.
 */
@Tag(name = "询报价记录", description = "立项前询报价与项目追溯 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class InquiryReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final InquiryQueryService queryService;

    @GetMapping("/inquiries")
    @Operation(summary = "询报价记录行集",
            description = "支持 project(按项目编号追溯)/status/customer/keyword/id 过滤; "
                    + "ReadGate 过闸 (denyBases employee/pm/supplier/hr) + fieldAcl 脱敏")
    public ApiResult<InquiriesReadResult> inquiries(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long id) {
        List<InquiryView> rows = queryService.list(project, status, customer, keyword, id);
        return ApiResult.ok(gate.page(InquiryConstants.READ_KEY, rows, roles.current(),
                InquiriesReadResult::new));
    }
}
