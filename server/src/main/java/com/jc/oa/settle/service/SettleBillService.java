package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.settle.SettleConstants.BILL_STATUS_PENDING_UPLOAD;
import static com.jc.oa.settle.SettleConstants.BILL_STATUS_REJECTED;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.settle.SettleConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleBillApproveRequest;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleBillConfirmRequest;
import com.jc.oa.settle.dto.SettleBillPayNoteRequest;
import com.jc.oa.settle.dto.SettleBillUploadRequest;
import com.jc.oa.settle.dto.SettleBillUploadResult;
import com.jc.oa.settle.dto.SettleIdRequest;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.enums.SettleBillLogActionEnum;

/**
 * 结算单链动作面 (契约 §2 /bill-upload /bill-approve /bill-withdraw /bill-finance-confirm /bill-paynote;
 * 生成在 SettleBillGenService、付款面在 SettlePayService)。act 文案与 mock 逐字; 操作人 = 会话昵称 (A4), 门户 who 为业务字段 (SettleWhoGuard); data = 重读后的该行聚合。
 * 状态闸: upload 归属闸 STL-0032 + 仅待供应商上传确认、confirm 仅待财务确认 (STL-0002); paynote 无状态闸; 付款执行在 SettlePayService (/mark-paid)。
 */
@Service
@RequiredArgsConstructor
public class SettleBillService {

    private final SettleBillMapper billMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleWhoGuard who;
    private final SettleBillLogWriter logs;
    private final SettleQueryService queryService;
    private final SettleBillNotifier billNotifier;
    private final SettleBillUploadValidator uploadValidator;
    private final SettleBillWithdrawValidator withdrawValidator;
    private final SettleBillUploadSupport uploadSupport;
    private final SettleTrailWriter trailWriter;

    /** /bill-upload: 归属闸 STL-0032 (供应商会话只能传自己的单, 挂状态闸之前; 内部角色不设闸) → 仅待供应商上传确认 (0) 与已驳回 (5, 重传算新一轮 ver+1) */
    @Transactional
    public SettleBillView billUpload(SettleBillUploadRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        uploadValidator.checkOwnBill(bill.getSupplierId());
        if (!Integer.valueOf(BILL_STATUS_PENDING_UPLOAD).equals(bill.getStatus()) && !Integer.valueOf(BILL_STATUS_REJECTED).equals(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        String operator = who.checked(req.who(), bill.getSupplierId());
        SettleBillUploadResult bundle = uploadSupport.resolve(bill, req.files(), operator);
        // 驳回后重传才算新一轮 (/F78③: 前端 uploadPatch 同款, status=5 已驳回 → ver+1)
        int ver = (bill.getVersion() == null ? 1 : bill.getVersion()) + (Integer.valueOf(BILL_STATUS_REJECTED).equals(bill.getStatus()) ? 1 : 0);
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>().eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getStampFiles, OaJsonb.write(bundle.stampItems()))
                .set(SettleBillEntity::getStampCount, bundle.stampItems().size())
                .set(SettleBillEntity::getInvFiles, OaJsonb.write(bundle.invItems()))
                .set(SettleBillEntity::getInvoiceCount, bundle.invItems().size())
                .set(SettleBillEntity::getVersion, ver)
                .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
        logs.add(bill.getId(), SettleBillLogActionEnum.UPLOAD_CONFIRM, operator,
                String.format(SettleConstants.FMT_BILL_UPLOAD_TO, bundle.stampItems().size(), bundle.invItems().size()));
        updateStatus(bill.getId(), SettleConstants.BILL_STATUS_PENDING_FIN);
        trailWriter.billStatus(bill, bill.getStatus(), SettleConstants.BILL_STATUS_PENDING_FIN,
                "UPDATE", "", OaTime.today());
        billNotifier.pendingFinance(bill);
        return queryService.billRowOf(bill.getId());
    }

    /** /bill-finance-confirm (/F78③ 扩 pass/note): 仅待财务确认。通过 → 待付款, 拆批**沿用成单时算死的
     * mid/end 不再重算** (BR-STL-16.4, 库 CHECK mid+end=amount 保自洽; note 非空进 payNoteLogs + payNote + detail);
     * 驳回 → 已驳回 (status=5)、意见必填 (STL-0003)、归档后重传算新一轮 (ver 仅在重传时 +1)
     */
    @Transactional
    public SettleBillView billFinanceConfirm(SettleBillConfirmRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        boolean pass = !Boolean.FALSE.equals(req.pass());
        if (!Integer.valueOf(SettleConstants.BILL_STATUS_PENDING_FIN).equals(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        if (pass) {
            String note = trim(req.note());
            LocalDateTime now = OaTime.now();
            LambdaUpdateWrapper<SettleBillEntity> update = new LambdaUpdateWrapper<SettleBillEntity>()
                    .eq(SettleBillEntity::getId, bill.getId()).set(SettleBillEntity::getUpdatedAt, now);
            if (!note.isEmpty()) {
                update.set(SettleBillEntity::getPayNote, note)
                        .set(SettleBillEntity::getPayNoteLogs, OaJsonb.write(payNoteAppend(bill, note, now)));
            }
            billMapper.update(null, update);
            logs.add(bill.getId(), SettleBillLogActionEnum.FIN_CONFIRM, SettleSession.currentName(),
                    String.format(SettleConstants.FMT_BILL_FIN_CONFIRM, SettleMapping.group(nvl(bill.getAmountMid())),
                            SettleMapping.group(nvl(bill.getAmountEnd())), note.isEmpty() ? EMPTY : SettleConstants.NOTE_SEP + note));
        updateStatus(bill.getId(), SettleConstants.BILL_STATUS_UNPAID);
        trailWriter.billStatus(bill, bill.getStatus(), SettleConstants.BILL_STATUS_UNPAID,
                "CONFIRM", note, OaTime.today());
        billNotifier.pendingPay(bill);
            return queryService.billRowOf(bill.getId());
        }
        if (trim(req.note()).isEmpty()) {
            throw SettleErrorCode.REJECT_NOTE_REQUIRED.of();
        }
        rejectMaterials(bill, trim(req.note()));
        return queryService.billRowOf(bill.getId());
    }

    /** 财务确认驳回: 当轮材料归档进 rounds (轮次序号=已归档轮数+1) 并清空材料列表与份数,
     *  驳回留痕轮次序号与归档一致; 版本号不动 (仅供应商重传时 +1, 与 Web 1→2→3 一致) */
    private void rejectMaterials(SettleBillEntity bill, String note) {
        List<Map<String, Object>> rounds = OaJsonb.readList(bill.getRounds());
        int round = rounds.size() + 1;
        LocalDateTime now = OaTime.now();
        Map<String, Object> archived = new LinkedHashMap<>();
        archived.put("ver", round);
        archived.put("at", now.format(OaTime.DATE_TIME));
        archived.put("by", SettleSession.currentName());
        archived.put("result", SettleConstants.BILL_REJECTED);
        archived.put("note", note);
        archived.put("stampFiles", OaJsonb.readAnyList(bill.getStampFiles()));
        archived.put("invFiles", OaJsonb.readAnyList(bill.getInvFiles()));
        rounds.add(archived);
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>().eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getStatus, SettleConstants.BILL_STATUS_REJECTED)
                .set(SettleBillEntity::getRejectNote, note)
                .set(SettleBillEntity::getRounds, OaJsonb.write(rounds))
                .set(SettleBillEntity::getStampFiles, "[]")
                .set(SettleBillEntity::getStampCount, 0)
                .set(SettleBillEntity::getInvFiles, "[]")
                .set(SettleBillEntity::getInvoiceCount, 0)
                .set(SettleBillEntity::getUpdatedAt, now));
        logs.add(bill.getId(), SettleBillLogActionEnum.FIN_REJECT, SettleSession.currentName(),
                String.format(SettleConstants.FMT_BILL_REJECT_TO, note, round));
        trailWriter.billStatus(bill, bill.getStatus(), SettleConstants.BILL_STATUS_REJECTED,
                "REJECT", note, OaTime.today());
        billNotifier.rejected(bill, note);
    }

    /** payNoteLogs 追加一条 (mark-paid/ 同款形状 {at,who,from,to}; from=现值||'—') */
    private List<Map<String, Object>> payNoteAppend(SettleBillEntity bill, String note, LocalDateTime now) {
        List<Map<String, Object>> items = OaJsonb.readList(bill.getPayNoteLogs());
        Map<String, Object> item = new LinkedHashMap<>();
        item.put(SettleConstants.AT, SettleMapping.minute(now));
        item.put(SettleConstants.WHO, SettleSession.currentName());
        item.put(SettleConstants.FROM, OaTexts.text(bill.getPayNote()).isEmpty() ? OaConstants.DASH : bill.getPayNote());
        item.put(SettleConstants.TO, note);
        items.add(item);
        return items;
    }

    /** /bill-approve (/F78②): 财务第一关, 仅待财务审批 (status=6)。
     * 通过 → 待供应商上传确认 (收款账户发起时已绑, 审批只读不改绑, 之后付款不再变);
     * 退回 → 已退回 (status=7): 单子作废、关联行物理删 = 申请释放 (uk(apply_id) 挡软删占号),
     */
    @Transactional
    public SettleBillView billApprove(SettleBillApproveRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        if (!Integer.valueOf(SettleConstants.BILL_STATUS_PENDING_APPROVAL).equals(bill.getStatus())) {
            throw SettleErrorCode.BAD_STATE.of();
        }
        if (Boolean.FALSE.equals(req.pass())) {
            if (trim(req.note()).isEmpty()) {
                throw SettleErrorCode.REJECT_NOTE_REQUIRED.of();
            }
            List<SettleBillApplyEntity> links = billApplyMapper.selectList(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                            .eq(SettleBillApplyEntity::getBillId, bill.getId()));
            trailWriter.billStatus(bill, bill.getStatus(), 7, "REJECT", trim(req.note()),
                    OaTime.today());
            billApplyMapper.delete(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                    .eq(SettleBillApplyEntity::getBillId, bill.getId()));
            billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>().eq(SettleBillEntity::getId, bill.getId())
                    .set(SettleBillEntity::getStatus, 7)
                    .set(SettleBillEntity::getRejectNote, trim(req.note()))
                    .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
            logs.add(bill.getId(), SettleBillLogActionEnum.FIN_RETURN, SettleSession.currentName(),
                    String.format(SettleConstants.FMT_BILL_RETURN_TO, trim(req.note()), links.size()));
            billNotifier.returned(bill, trim(req.note()));
            return queryService.billRowOf(bill.getId());
        }
        if (!hasText(bill.getAccountSnapshot())) {
            throw SettleErrorCode.APPROVE_ACCT_REQUIRED.of();
        }
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>().eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getStatus, 0)
                .set(SettleBillEntity::getRejectNote, EMPTY)
                .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
        logs.add(bill.getId(), SettleBillLogActionEnum.FIN_APPROVE, SettleSession.currentName(),
                String.format(SettleConstants.FMT_BILL_APPROVE_TO,
                        OaTexts.text(bill.getBankSnapshot()), OaTexts.text(bill.getAccountSnapshot())));
        trailWriter.billStatus(bill, bill.getStatus(), 0, "PASS", "", OaTime.today());
        billNotifier.approved(bill);
        return queryService.billRowOf(bill.getId());
    }

    /** /bill-withdraw: 与财务审批退回同构 —— 单作废、关联申请释放可重发; 供应商只在待财务审批窗口撤回, 不填理由 */
    @Transactional
    public SettleBillView billWithdraw(SettleIdRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        uploadValidator.checkOwnBill(bill.getSupplierId());
        withdrawValidator.checkWithdrawable(bill);
        List<SettleBillApplyEntity> links = billApplyMapper.selectList(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                .eq(SettleBillApplyEntity::getBillId, bill.getId()));
        trailWriter.billStatus(bill, bill.getStatus(), SettleConstants.BILL_STATUS_RETURNED,
                "WITHDRAW", SettleConstants.BILL_WITHDRAW_NOTE, OaTime.today());
        billApplyMapper.delete(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                .eq(SettleBillApplyEntity::getBillId, bill.getId()));
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>()
                .eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getStatus, SettleConstants.BILL_STATUS_RETURNED)
                .set(SettleBillEntity::getRejectNote, SettleConstants.BILL_WITHDRAW_NOTE)
                .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
        logs.add(bill.getId(), SettleBillLogActionEnum.WITHDRAW, SettleSession.currentName(),
                String.format(SettleConstants.FMT_BILL_WITHDRAW_TO, links.size()));
        return queryService.billRowOf(bill.getId());
    }

    /** /bill-paynote: 照 mock payNotePatch —— from=现值||'—' → to 追 payNoteLogs 并覆写 */
    @Transactional
    public SettleBillView billPayNote(SettleBillPayNoteRequest req) {
        SettleBillEntity bill = requireBill(req.id());
        String from = OaTexts.text(bill.getPayNote()).isEmpty() ? OaConstants.DASH : bill.getPayNote();
        String to = trim(req.note());
        if (from.equals(to.isEmpty() ? OaConstants.DASH : to)) {
            return queryService.billRowOf(bill.getId());
        }
        LocalDateTime now = OaTime.now();
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>().eq(SettleBillEntity::getId, bill.getId())
                .set(SettleBillEntity::getPayNote, to)
                .set(SettleBillEntity::getPayNoteLogs, OaJsonb.write(payNoteAppend(bill, to.isEmpty() ? OaConstants.DASH : to, now)))
                .set(SettleBillEntity::getUpdatedAt, now));
        return queryService.billRowOf(bill.getId());
    }

    /** 写服务共用入口: 按单号取结算单并加排他行锁 (缺/非法 → STL-0001; 单号已唯一) */
    public SettleBillEntity requireBill(String code) {
        return SettleErrorCode.NOT_FOUND.require(!hasText(code) ? null : billMapper.selectOne(Wrappers.<SettleBillEntity>lambdaQuery()
                        .eq(SettleBillEntity::getCode, trim(code)).last(OaConstants.SQL_FOR_UPDATE)));
    }

    // ---------- 共用小部件 ----------

    private void updateStatus(long billId, int status) {
        billMapper.update(null, new LambdaUpdateWrapper<SettleBillEntity>().eq(SettleBillEntity::getId, billId)
                .set(SettleBillEntity::getStatus, status)
                .set(SettleBillEntity::getUpdatedAt, OaTime.now()));
    }
}
