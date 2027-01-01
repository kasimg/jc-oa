package com.jc.oa.baseoperating.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseExpenseLogEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper;
import com.jc.oa.baseoperating.mapper.BaseExpenseLogMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingAdjustmentMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.CreateAdjustmentRequest;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.SubmitApprovalRequest;
import com.jc.oa.common.web.BizException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * BasePortalExpenseWriteService 单元测试（09 号工单）：
 * 验证固定 10 项分类约束、自营工资支出禁手动发起审批、双线隔离 append-only 写入。
 */
@Tag("data-safety")
class BasePortalExpenseServiceTest {

    private BaseAccessScopeService accessScope;
    private BaseOperatingExpenseMapper expenseMapper;
    private BaseExpenseCategoryMapper categoryMapper;
    private BaseExpenseLogMapper expenseLogMapper;
    private BaseOperatingAdjustmentMapper adjustmentMapper;
    private BasePortalExpenseWriteService service;

    @BeforeEach
    void setUp() {
        accessScope = mock(BaseAccessScopeService.class);
        expenseMapper = mock(BaseOperatingExpenseMapper.class);
        categoryMapper = mock(BaseExpenseCategoryMapper.class);
        expenseLogMapper = mock(BaseExpenseLogMapper.class);
        adjustmentMapper = mock(BaseOperatingAdjustmentMapper.class);
        service = new BasePortalExpenseWriteService(
                accessScope, expenseMapper, categoryMapper, expenseLogMapper, adjustmentMapper);
    }

    @Test
    void submitApproval_blocksSelfOperatedPayrollCategory() {
        SubmitApprovalRequest req = new SubmitApprovalRequest(
                10L, "自营工资支出", new BigDecimal("5000.00"),
                LocalDate.of(2026, 12, 20), "2026-12", "尝试手动发起",
                "", "", "", "");

        BizException ex = assertThrows(BizException.class,
                () -> service.submitExpenseApproval(req, 1L, "tester"));
        assertEquals(BaseOperatingErrorCode.PORTAL_SELF_PAYROLL_APPROVAL_FORBIDDEN.code(), ex.getErrorCode().code());
        verify(expenseMapper, never()).insert(any(BaseOperatingExpenseEntity.class));
    }

    @Test
    void submitApproval_blocksCustomCategoryOutsideFixedTen() {
        SubmitApprovalRequest req = new SubmitApprovalRequest(
                10L, "自定义差旅", new BigDecimal("200.00"),
                LocalDate.of(2026, 12, 20), "2026-12", "非法分类",
                "", "", "", "");

        BizException ex = assertThrows(BizException.class,
                () -> service.submitExpenseApproval(req, 1L, "tester"));
        assertEquals(BaseOperatingErrorCode.PORTAL_EXPENSE_CATEGORY_INVALID.code(), ex.getErrorCode().code());
        verify(expenseMapper, never()).insert(any(BaseOperatingExpenseEntity.class));
    }

    @Test
    void submitApproval_allowsRegularPayrollCategory() {
        SubmitApprovalRequest req = new SubmitApprovalRequest(
                10L, "常规工资支出", new BigDecimal("8500.00"),
                LocalDate.of(2026, 12, 20), "2026-12", "驻场行政人员常规工资",
                "", "", "", "");

        service.submitExpenseApproval(req, 1L, "tester");
        verify(accessScope).requireBaseAccess(10L);
        verify(expenseMapper).insert(any(BaseOperatingExpenseEntity.class));
        verify(expenseLogMapper).insert(any(BaseExpenseLogEntity.class));
    }

    @Test
    void createAdjustment_allowsSelfOperatedPayrollAndNeverTouchesExpenseTable() {
        CreateAdjustmentRequest req = new CreateAdjustmentRequest(
                10L, "2026-12", "自营工资支出", new BigDecimal("-320.50"), "跨月经营考核口径微调");

        service.createAdjustment(req, 2L, "manager");
        verify(accessScope).requireBaseAccess(10L);
        verify(adjustmentMapper).insert(any(BaseOperatingAdjustmentEntity.class));
        verify(expenseMapper, never()).updateById(any(BaseOperatingExpenseEntity.class));
        verify(expenseMapper, never()).insert(any(BaseOperatingExpenseEntity.class));
    }

    @Test
    void createAdjustment_rejectsZeroAmountAndBlankReason() {
        CreateAdjustmentRequest zeroReq = new CreateAdjustmentRequest(
                10L, "2026-12", "房租", BigDecimal.ZERO, "零值测试");
        BizException zeroEx = assertThrows(BizException.class,
                () -> service.createAdjustment(zeroReq, 2L, "manager"));
        assertEquals(BaseOperatingErrorCode.PORTAL_ADJUSTMENT_AMOUNT_ZERO.code(), zeroEx.getErrorCode().code());

        CreateAdjustmentRequest blankReq = new CreateAdjustmentRequest(
                10L, "2026-12", "房租", new BigDecimal("100.00"), "   ");
        BizException blankEx = assertThrows(BizException.class,
                () -> service.createAdjustment(blankReq, 2L, "manager"));
        assertEquals(BaseOperatingErrorCode.PORTAL_ADJUSTMENT_REASON_REQUIRED.code(), blankEx.getErrorCode().code());
        verify(adjustmentMapper, never()).insert(any(BaseOperatingAdjustmentEntity.class));
    }
}
