package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleBillVoidRequest;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.enums.SettleBillLogActionEnum;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 作废结算单 (/bill-void): 可逆区间到首笔付款登记为止 (ADR 0001)。
 * 闸序: 单存在 (行锁) → 状态属待上传/待财务确认/待付款/已驳回 (STL-0002) →
 * 净已付为零 (STL-0047) → 意见必填 (STL-0003)。
 * 效果: 物理删挂单关联行、状态置已退回、退回意见落库、留痕「作废结算单」、通知供应商。
 */
@Service
@RequiredArgsConstructor
public class SettleBillVoidWriteService {

    private final SettleBillService billService;
    private final SettleBillMapper billMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillLogWriter logs;
    private final SettleQueryService queryService;
    private final SettleBillNotifier billNotifier;
    private final SettleBillVoidValidator voidValidator;
    private final SettleTrailWriter trailWriter;

    @Transactional
    public SettleBillView voidBill(SettleBillVoidRequest req) {
        SettleBillEntity bill = billService.requireBill(req.id());
        voidValidator.checkState(bill);
        voidValidator.checkUnpaid(bill);
        String note = voidValidator.requireNote(req.note());
        List<SettleBillApplyEntity> links = billApplyMapper.selectList(
                Wrappers.<SettleBillApplyEntity>lambdaQuery()
                        .eq(SettleBillApplyEntity::getBillId, bill.getId()));
        trailWriter.billStatus(bill, bill.getStatus(), SettleConstants.BILL_STATUS_RETURNED,
                "VOID", note, OaTime.today());
        billApplyMapper.delete(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                .eq(SettleBillApplyEntity::getBillId, bill.getId()));
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>()
                .eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getStatus, SettleConstants.BILL_STATUS_RETURNED)
                .set(SettleBillEntity::getRejectNote, note)
                .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
        logs.add(bill.getId(), SettleBillLogActionEnum.VOID, SettleSession.currentName(),
                String.format(SettleConstants.FMT_BILL_RETURN_TO, note, links.size()));
        billNotifier.returned(bill, note);
        return queryService.billRowOf(bill.getId());
    }
}
