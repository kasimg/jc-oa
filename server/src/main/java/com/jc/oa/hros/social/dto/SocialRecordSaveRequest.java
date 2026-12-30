package com.jc.oa.hros.social.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;

/**
 * POST /api/social/record/save 请求体 (登记/编辑合一)。
 * id 空 = 登记; status 只允许 1 正常 / 2 欠缴 (3 已停缴不经本口, SOC-1004);
 * 三金额可空 = 新增落 DB 默认 0 / 编辑保留原值 (同薪酬 defaultAmount 口径), 负数/越界 SOC-1005。
 */
public record SocialRecordSaveRequest(
        String id,
        @NotBlank(message = "员工为必填") String employeeId,
        @Min(value = 1970, message = "缴纳年过早") @Max(value = 2100, message = "缴纳年过晚") Integer statYear,
        @Min(value = 1, message = "缴纳月非法") @Max(value = 12, message = "缴纳月非法") Integer statMonth,
        Integer fundKind,
        BigDecimal baseAmount,
        BigDecimal companyAmount,
        BigDecimal personalAmount,
        Integer status) {
}
