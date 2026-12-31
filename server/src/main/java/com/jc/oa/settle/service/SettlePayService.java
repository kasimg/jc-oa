package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTime;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleBillMarkResultRequest;
import com.jc.oa.settle.dto.SettleBillPayRegisterRequest;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleUpdatedView;
import com.jc.oa.settle.dto.SettleBillRepayRequest;
import com.jc.oa.settle.dto.SettleMarkPaidRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyStepEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleApplyStepMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.trim;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.nvl;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.enums.SettleBillLogActionEnum;

/**
 * 付款执行面 (契约 §2 /bill-pay-register 分次登记 + /mark-paid 批量 + /bill-mark-result /bill-repay 单行)。
 * 分次付款 (V319): 财务登记「日期+金额」→ 台账 settle_bill_payment (append-only) + paid_amount 同事务累加;
 * 部分 → status 8 支付中 (留痕「登记付款」), 待付为 0 → status 3 支付成功 + costAt=付清那笔付款日、
 * costNode=E2-4 (V19 快照列, 现金口径支出计入时点) + logs「付款结果」+ 挂申请补「付款」节点去重 + 通知。
 * 批量 /mark-paid 与 bill-mark-result ok=true = 一次登记「日期=今天、金额=全部待付」(AP/app 形状不变);
 * 非本域 id (报销单) 静默跳过 —— AP 页对报销 id 并行调 /api/reim/mark-paid (§5-B 双端点)。
 * 失败腿 (F78④⑤): /bill-mark-result ok=false 置支付失败 (status=4, 待付款/支付中均可标, 已付保留)
 * **不落成本快照** —— 计入时点是打款完成, 没打出去就不算成本; /bill-repay 失败原因必填 (STL-0008), 净已付 > 0 回支付中, = 0 回待付款。
 */
@Service
@RequiredArgsConstructor
public class SettlePayService {

    private final SettleBillMapper billMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillPaymentMapper paymentMapper;
    private final SettleApplyMapper applyMapper;
    private final SettleApplyStepMapper stepMapper;
    private final SettleRefMapper refMapper;
    private final SettleBillLogWriter logs;
    private final SettleQueryService queryService;
    private final SettleFactory factory;
    private final SettleBillNotifier billNotifier;
    private final SettleBillPayValidator payValidator;
    private final SettleTrailWriter trailWriter;

    /** /mark-paid: 返回 {updated: n} (批量无单行语义, reim 先例); 按结算单 id 升序逐张加排他行锁 */
    @Transactional
    public SettleUpdatedView markPaid(SettleMarkPaidRequest req) {
        if (SettleMapping.safe(req.ids()).isEmpty()) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        String note = trim(req.note());
        List<String> codes = req.ids().stream().filter(c -> hasText(c)).map(c -> trim(c)).distinct().toList();
        List<SettleBillEntity> bills = codes.isEmpty() ? List.of()
                : billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                        .in(SettleBillEntity::getCode, codes)
                        .orderByAsc(SettleBillEntity::getId).last(OaConstants.SQL_FOR_UPDATE));
        int updated = 0;
        for (SettleBillEntity bill : bills) {
            if (!payableState(bill.getStatus())) {
                continue;
            }
            applyPayment(bill, payValidator.requirePositiveUnpaid(bill), OaTime.today(), note);
            updated++;
        }
        return new SettleUpdatedView(updated);
    }

    /** /bill-pay-register: 分次付款登记 (日期+金额); 部分 → 支付中, 付清 → 支付成功 (同一成本落法) */
    @Transactional
    public SettleBillView registerPay(SettleBillPayRegisterRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        payValidator.checkState(bill);
        LocalDate date = payValidator.checkDate(req.date());
        BigDecimal amount = payValidator.checkAmount(bill, req.amount());
        applyPayment(bill, amount, date, trim(req.note()));
        return queryService.billRowOf(bill.getId());
    }

    /** 可登记态 = 待付款/支付中 (批量闸与失败闸共用判据) */
    private static boolean payableState(Integer status) {
        return Integer.valueOf(SettleConstants.BILL_STATUS_UNPAID).equals(status)
                || Integer.valueOf(SettleConstants.BILL_STATUS_PAYING).equals(status);
    }

    /** 付款落库单点 (分次登记/批量整额/ok=true 共用): 台账行 + paid_amount 累加 + 态;
     *  付清腿落成本快照 (costAt=剩余有效正向付款的最晚实际打款日) + 付款节点 + 通知, 部分腿留痕「登记付款」 */
    private void applyPayment(SettleBillEntity bill, BigDecimal amount, LocalDate date, String note) {
        BigDecimal cents = OaMoneyUtils.cents(amount);
        LocalDateTime now = OaTime.now();
        BigDecimal paid = nvl(bill.getPaidAmount()).add(cents);
        BigDecimal total = nvl(bill.getAmount());
        boolean settled = paid.compareTo(total) >= 0;
        Integer oldStatus = bill.getStatus();
        Integer newStatus = settled
                ? SettleConstants.BILL_STATUS_PAY_SUCCESS : SettleConstants.BILL_STATUS_PAYING;
        SettleBillPaymentEntity payment = factory.payment(bill.getId(), date, cents, note, null);
        paymentMapper.insert(payment);
        LambdaUpdateWrapper<SettleBillEntity> up = new LambdaUpdateWrapper<SettleBillEntity>()
                .eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getPaidAmount, paid)
                .set(SettleBillEntity::getStatus, newStatus)
                .set(SettleBillEntity::getUpdatedAt, now);
        if (settled) {
            settleCost(bill, total, date, up, now);
        }
        billMapper.update(null, up);
        trailWriter.paymentStatus(bill, payment, "", "已登记", "PAY_REGISTER", note, date);
        trailWriter.billStatus(bill, oldStatus, newStatus, "PAY_REGISTER", note, date);
        String extra = note.isEmpty() ? EMPTY : String.format(SettleConstants.FMT_PAY_NOTE_EXTRA, note);
        if (settled) {
            logs.add(bill.getId(), SettleBillLogActionEnum.PAY_RESULT, SettleSession.currentName(),
                    String.format(SettleConstants.FMT_PAY_SUCCESS_TO, extra));
            appendPaySteps(bill.getId(), note);
            billNotifier.paid(bill);
        } else {
            logs.add(bill.getId(), SettleBillLogActionEnum.PAY_REGISTER, SettleSession.currentName(),
                    String.format(SettleConstants.FMT_PAY_REGISTER_TO, SettleMapping.money(cents), date,
                            SettleMapping.money(paid), SettleMapping.money(total.subtract(paid))));
        }
        if (!note.isEmpty()) {
            payNoteLog(bill, note, now);
        }
    }

    /** 付清成本快照: 成本挂点 + 归账日=剩余有效正向付款的最晚实际打款日 */
    private void settleCost(SettleBillEntity bill, BigDecimal total, LocalDate date,
            LambdaUpdateWrapper<SettleBillEntity> up, LocalDateTime now) {
        up.set(SettleBillEntity::getPaidAt, now)
                .set(SettleBillEntity::getCostNodeId, refMapper.expNodeIdByCode(SettleConstants.COST_NODE_CODE));
        List<SettleBillPaymentEntity> pays = paymentMapper.selectList(
                Wrappers.<SettleBillPaymentEntity>lambdaQuery()
                        .eq(SettleBillPaymentEntity::getBillId, bill.getId()));
        LocalDate settledOn = SettlePaidDateSupport.latestValidPayDate(pays, total);
        up.set(SettleBillEntity::getCostAt, settledOn == null ? date : settledOn);
    }

    /** /bill-mark-result (/F78④, 单行): ok=true = 整额登记 (与 mark-paid 同法);
     *  ok=false 置支付失败 (待付款/支付中均可标, 已付记录与金额保留)
     */
    @Transactional
    public SettleBillView billMarkResult(SettleBillMarkResultRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        if (!payableState(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        if (!Boolean.FALSE.equals(req.ok())) {
            applyPayment(bill, payValidator.requirePositiveUnpaid(bill), OaTime.today(), trim(req.note()));
            return queryService.billRowOf(bill.getId());
        }
        LocalDateTime now = OaTime.now();
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>()
                .eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getStatus, SettleConstants.BILL_STATUS_PAY_FAILED)
                .set(SettleBillEntity::getUpdatedAt, now));
        String note = trim(req.note());
        logs.add(bill.getId(), SettleBillLogActionEnum.PAY_RESULT, SettleSession.currentName(),
                SettleConstants.PAY_FAILED + (note.isEmpty() ? EMPTY : SettleConstants.COLON + note));
        trailWriter.billStatus(bill, bill.getStatus(), SettleConstants.BILL_STATUS_PAY_FAILED,
                "UPDATE", note, OaTime.today());
        billNotifier.payFailed(bill);
        return queryService.billRowOf(bill.getId());
    }

    /** /bill-repay (/F78⑤): 支付失败 → 净已付 > 0 回支付中, = 0 回待付款; 失败原因必填 (STL-0008, 前端 checkRepay
    */
    @Transactional
    public SettleBillView billRepay(SettleBillRepayRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        String note = trim(req.note());
        if (note.isEmpty()) {
            throw SettleErrorCode.REPAY_NOTE_REQUIRED.of();
        }
        if (!Integer.valueOf(SettleConstants.BILL_STATUS_PAY_FAILED).equals(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        int next = nvl(bill.getPaidAmount()).signum() > 0
                ? SettleConstants.BILL_STATUS_PAYING : SettleConstants.BILL_STATUS_UNPAID;
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>()
                .eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getStatus, next)
                .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
        logs.add(bill.getId(), SettleBillLogActionEnum.PAY_RETRY, SettleSession.currentName(), note);
        trailWriter.billStatus(bill, bill.getStatus(), next, "UPDATE", note, OaTime.today());
        billNotifier.repayPending(bill);
        return queryService.billRowOf(bill.getId());
    }

    /** 写服务共用入口: 按单号取结算单并加排他行锁 (缺/非法 → STL-0001) */
    private SettleBillEntity requireBill(String code) {
        return SettleErrorCode.NOT_FOUND.require(!hasText(code) ? null
                : billMapper.selectOne(Wrappers.<SettleBillEntity>lambdaQuery()
                        .eq(SettleBillEntity::getCode, trim(code)).last(OaConstants.SQL_FOR_UPDATE)));
    }

    /** 打款备注留痕 (from=现 payNote||'—' → to=note; payNote 本列不覆写, 照 mock) */
    private void payNoteLog(SettleBillEntity bill, String note, LocalDateTime now) {
        List<Map<String, Object>> items = OaJsonb.readList(bill.getPayNoteLogs());
        Map<String, Object> item = new LinkedHashMap<>();
        item.put(SettleConstants.AT, SettleMapping.minute(now));
        item.put(SettleConstants.WHO, SettleSession.currentName());
        item.put(SettleConstants.FROM, OaTexts.text(bill.getPayNote()).isEmpty() ? OaConstants.DASH : bill.getPayNote());
        item.put(SettleConstants.TO, note);
        items.add(item);
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>()
                .eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getPayNoteLogs, OaJsonb.write(items)));
    }

    /** 挂申请补「付款」节点 (ok·财务; 按 node 去重, 照 mock markPaid; 批查消除 N+1) */
    private void appendPaySteps(Long billId, String note) {
        List<Long> applyIds = billApplyMapper.selectList(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                        .eq(SettleBillApplyEntity::getBillId, billId))
                .stream().map(SettleBillApplyEntity::getApplyId).toList();
        if (applyIds.isEmpty()) {
            return;
        }
        Set<Long> paidApplyIds = stepMapper.selectList(Wrappers.<SettleApplyStepEntity>lambdaQuery()
                        .in(SettleApplyStepEntity::getApplyId, applyIds)
                        .eq(SettleApplyStepEntity::getNode, SettleConstants.NODE_PAY))
                .stream().map(SettleApplyStepEntity::getApplyId)
                .collect(Collectors.toSet());
        for (SettleApplyEntity apply : applyMapper.selectBatchIds(applyIds)) {
            if (paidApplyIds.contains(apply.getId())) {
                continue;
            }
            stepMapper.insert(factory.step(apply.getId(), apply.getVersion(), SettleConstants.NODE_PAY, 2,
                    SettleSession.currentName(), note));
        }
    }

}
