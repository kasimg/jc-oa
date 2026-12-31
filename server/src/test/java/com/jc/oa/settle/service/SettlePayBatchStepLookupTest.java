package com.jc.oa.settle.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleMarkPaidRequest;
import com.jc.oa.settle.dto.SettleUpdatedView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyStepEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SettlePayService#markPaid} 付款步骤批量去重单测 (工单 08): 消除 appendPaySteps 循环查库 N+1。
 */
class SettlePayBatchStepLookupTest {

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "settle");
        TableInfoHelper.initTableInfo(assistant, SettleBillEntity.class);
        TableInfoHelper.initTableInfo(assistant, SettleBillPaymentEntity.class);
        TableInfoHelper.initTableInfo(assistant, SettleBillApplyEntity.class);
        TableInfoHelper.initTableInfo(assistant, SettleApplyStepEntity.class);
    }

    @Test
    @DisplayName("结清关联 2 张申请的结算单时, 仅执行 1 次 stepMapper.selectList 批查去重并补齐缺失付款节点")
    void appendPayStepsQueriesExistingStepsInBatch() {
        SettleBillMapper billMapper = mock(SettleBillMapper.class);
        SettleBillApplyMapper billApplyMapper = mock(SettleBillApplyMapper.class);
        SettleBillPaymentMapper paymentMapper = mock(SettleBillPaymentMapper.class);
        SettleApplyMapper applyMapper = mock(SettleApplyMapper.class);
        SettleApplyStepMapper stepMapper = mock(SettleApplyStepMapper.class);
        SettleRefMapper refMapper = mock(SettleRefMapper.class);
        SettleBillLogWriter logs = mock(SettleBillLogWriter.class);
        SettleQueryService queryService = mock(SettleQueryService.class);
        SettleFactory factory = mock(SettleFactory.class);
        SettleBillNotifier billNotifier = mock(SettleBillNotifier.class);
        SettleBillPayValidator payValidator = mock(SettleBillPayValidator.class);
        SettleTrailWriter trailWriter = mock(SettleTrailWriter.class);

        SettleBillEntity bill = unpaidBill(1L, "BILL-1", new BigDecimal("100.00"));
        SettleApplyStepEntity existingPayStep = payStep(101L);
        SettleApplyStepEntity newPayStep = payStep(102L);

        when(billMapper.selectList(any())).thenReturn(List.of(bill));
        when(payValidator.requirePositiveUnpaid(bill)).thenReturn(new BigDecimal("100.00"));
        when(factory.payment(org.mockito.ArgumentMatchers.anyLong(), any(), any(), any(), any()))
                .thenReturn(new SettleBillPaymentEntity());
        when(billApplyMapper.selectList(any())).thenReturn(List.of(billApply(1L, 101L), billApply(1L, 102L)));
        when(applyMapper.selectBatchIds(List.of(101L, 102L))).thenReturn(List.of(apply(101L), apply(102L)));
        when(stepMapper.selectList(any())).thenReturn(List.of(existingPayStep));
        when(factory.step(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyInt(),
                any(), org.mockito.ArgumentMatchers.anyInt(), any(), any()))
                .thenReturn(newPayStep);

        SettlePayService service = new SettlePayService(billMapper, billApplyMapper, paymentMapper,
                applyMapper, stepMapper, refMapper, logs, queryService, factory,
                billNotifier, payValidator, trailWriter);
        SettleUpdatedView view = service.markPaid(new SettleMarkPaidRequest(List.of("BILL-1"), "ok"));

        assertThat(view.updated()).isEqualTo(1);
        verify(stepMapper, times(1)).selectList(any());
        verify(stepMapper, times(1)).insert(newPayStep);
    }

    private static SettleBillEntity unpaidBill(long id, String code, BigDecimal amount) {
        SettleBillEntity bill = new SettleBillEntity();
        bill.setId(id);
        bill.setCode(code);
        bill.setStatus(SettleConstants.BILL_STATUS_UNPAID);
        bill.setAmount(amount);
        bill.setPaidAmount(BigDecimal.ZERO);
        return bill;
    }

    private static SettleBillApplyEntity billApply(long billId, long applyId) {
        SettleBillApplyEntity ba = new SettleBillApplyEntity();
        ba.setBillId(billId);
        ba.setApplyId(applyId);
        return ba;
    }

    private static SettleApplyEntity apply(long id) {
        SettleApplyEntity a = new SettleApplyEntity();
        a.setId(id);
        a.setVersion(1);
        return a;
    }

    private static SettleApplyStepEntity payStep(long applyId) {
        SettleApplyStepEntity step = new SettleApplyStepEntity();
        step.setApplyId(applyId);
        step.setNode(SettleConstants.NODE_PAY);
        return step;
    }
}
