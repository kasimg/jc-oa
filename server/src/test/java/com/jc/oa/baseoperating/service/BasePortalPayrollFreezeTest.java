package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalPerfRuleBatchRequest.RuleDraft;
import com.jc.oa.common.web.BizException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 基地门户 07 号工单核心规则纯单元测试：
 * 1) 零产量不计绩效，有产量 = 基础绩效 + 超保底超额单价；
 * 2) 绩效规则参数校验与手动基本工资非负校验；
 * 3) 已入发薪批/已发薪拒绝反封账。
 */
@Tag("data-safety")
class BasePortalPayrollFreezeTest {

    @Test
    void calcPerfAmount_zeroYieldReturnsZeroAndOverFloorAddsExcess() {
        BigDecimal floor = new BigDecimal("100");
        BigDecimal base = new BigDecimal("500");
        BigDecimal overPrice = new BigDecimal("2.50");

        assertEquals(new BigDecimal("0.00"),
                BasePortalPerfRuleWriteService.calcPerfAmount(BigDecimal.ZERO, floor, base, overPrice));
        assertEquals(new BigDecimal("0.00"),
                BasePortalPerfRuleWriteService.calcPerfAmount(new BigDecimal("-5"), floor, base, overPrice));
        assertEquals(new BigDecimal("500.00"),
                BasePortalPerfRuleWriteService.calcPerfAmount(new BigDecimal("80"), floor, base, overPrice));
        assertEquals(new BigDecimal("600.00"),
                BasePortalPerfRuleWriteService.calcPerfAmount(new BigDecimal("140"), floor, base, overPrice));
    }

    @Test
    void validateDraft_rejectsNegativeOrInvalidCycle() {
        RuleDraft badFloor = new RuleDraft(1L, "MONTHLY", new BigDecimal("-1"), BigDecimal.TEN, BigDecimal.ONE, null);
        BizException ex1 = assertThrows(BizException.class, () -> BasePortalPerfRuleWriteService.validateDraft(badFloor));
        assertEquals(BaseOperatingErrorCode.PORTAL_PERF_RULE_INVALID.code(), ex1.getErrorCode().code());

        RuleDraft badCycle = new RuleDraft(1L, "WEEKLY", BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ONE, null);
        BizException ex2 = assertThrows(BizException.class, () -> BasePortalPerfRuleWriteService.validateDraft(badCycle));
        assertEquals(BaseOperatingErrorCode.PORTAL_PERF_RULE_INVALID.code(), ex2.getErrorCode().code());
    }

    @Test
    void assertUnsealAllowed_rejectsWhenInPayBatchOrPaid() {
        BizException ex1 = assertThrows(BizException.class,
                () -> BasePortalPayrollWriteService.assertUnsealAllowed("created", "pb-1"));
        assertEquals(BaseOperatingErrorCode.PORTAL_PAYROLL_IN_PAY_BATCH.code(), ex1.getErrorCode().code());

        BizException ex2 = assertThrows(BizException.class,
                () -> BasePortalPayrollWriteService.assertUnsealAllowed("paid", ""));
        assertEquals(BaseOperatingErrorCode.PORTAL_PAYROLL_IN_PAY_BATCH.code(), ex2.getErrorCode().code());

        // 未入发薪批允许反封账
        BasePortalPayrollWriteService.assertUnsealAllowed("none", "");
    }

    @Test
    void validateManualBaseSalary_rejectsNegative() {
        BizException ex = assertThrows(BizException.class,
                () -> BasePortalPayrollWriteService.validateManualBaseSalary(new BigDecimal("-0.01")));
        assertEquals(BaseOperatingErrorCode.PORTAL_BASE_SALARY_INVALID.code(), ex.getErrorCode().code());

        BasePortalPayrollWriteService.validateManualBaseSalary(new BigDecimal("3500"));
    }
}
