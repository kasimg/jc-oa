package com.jc.oa.settle.controller;

import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleApplyView;
import com.jc.oa.settle.dto.SettleBizReturnBatchView;
import com.jc.oa.settle.dto.SettleBizReturnPreviewView;
import com.jc.oa.settle.dto.SettleBizReturnRequest;
import com.jc.oa.settle.dto.SettleBillApproveRequest;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleGenerateView;
import com.jc.oa.settle.dto.SettleUpdatedView;
import com.jc.oa.settle.dto.SettleUrgeResultView;
import com.jc.oa.settle.dto.SettleBillConfirmRequest;
import com.jc.oa.settle.dto.SettleBillGenerateRequest;
import com.jc.oa.settle.dto.SettleBillMarkResultRequest;
import com.jc.oa.settle.dto.SettleBillPayRegisterRequest;
import com.jc.oa.settle.dto.SettleBillRepayRequest;
import com.jc.oa.settle.dto.SettleBillPayNoteRequest;
import com.jc.oa.settle.dto.SettleBillUploadRequest;
import com.jc.oa.settle.dto.SettleBillVoidRequest;
import com.jc.oa.settle.dto.SettleBillPayReverseRequest;
import com.jc.oa.settle.dto.SettleCreateBatchRequest;
import com.jc.oa.settle.dto.SettleCreateRequest;
import com.jc.oa.settle.dto.SettleDraftSubmitRequest;
import com.jc.oa.settle.dto.SettleIdRequest;
import com.jc.oa.settle.dto.SettleIdsRequest;
import com.jc.oa.settle.dto.SettleMarkPaidRequest;
import com.jc.oa.settle.dto.SettlePassRequest;
import com.jc.oa.settle.dto.SettleRejectRequest;
import com.jc.oa.settle.dto.SettleResubmitRequest;
import com.jc.oa.settle.dto.SettleUrgeRequest;
import com.jc.oa.settle.service.SettleApplyService;
import com.jc.oa.settle.service.SettleBizReturnService;
import com.jc.oa.settle.service.SettleBillGenService;
import com.jc.oa.settle.service.SettleBillService;
import com.jc.oa.settle.service.SettlePayService;
import com.jc.oa.settle.service.SettleBillVoidWriteService;
import com.jc.oa.settle.service.SettlePayReverseWriteService;
import com.jc.oa.settle.service.SettleUrgeService;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 结算域写端点 (契约 §2) —— 动作式 POST /api/settle/&lt;action&gt; 照契约
 * (create/draft-submit/draft-submit-batch/pass/reject/resubmit/withdraw/bill-generate/bill-upload/bill-void/bill-pay-reverse/
 * bill-approve/bill-withdraw/bill-finance-confirm/mark-paid/bill-mark-result/bill-repay/bill-paynote/urge-pm;
 * bill-paynote 是全仓首枚 PATCH 形态, 单字段部分更新语义, 写闸按 URI 判与动词无关;
 * 新六枚权限点全部复用点树既有点, 零新增点)。
 * HTTP 恒 200, 业务失败走 envelope code (STL-0001~0007); data = 重读后的该行聚合
 * (mark-paid 批量例外: {updated}, reim 先例)。操作人一律会话昵称 (A4), 请求体 who?
 * 为业务字段 (门户供应商动作的 main 联系人名, 服务端校验)。
 */
@Tag(name = "结算管理", description = "结算申请五节点/驳回回退/付款许可/结算单链/付款/催办")
@RestController
@RequestMapping("/api/settle")
@RequiredArgsConstructor
public class SettleController {

    private final SettleApplyService applyService;
    private final SettleBizReturnService bizReturnService;
    private final SettleBillVoidWriteService voidService;
    private final SettlePayReverseWriteService reverseService;
    private final SettleBillService billService;
    private final SettleBillGenService billGenService;
    private final SettlePayService payService;
    private final SettleUrgeService urgeService;

    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/create")
    public ApiResult<SettleApplyView> create(@RequestBody SettleCreateRequest req) {
        return ApiResult.ok(applyService.create(req));
    }

    /** 批量发起 (V236): items = /create 请求原样数组, 同事务全或无, data = 批内各行 */
    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/create-batch")
    public ApiResult<List<SettleApplyView>> createBatch(@RequestBody SettleCreateBatchRequest req) {
        return ApiResult.ok(applyService.createBatch(req));
    }

    /** 批量撤回 (V236): ids 全部待商务+本人, 全或无, data = {updated} */
    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/withdraw-batch")
    public ApiResult<SettleUpdatedView> withdrawBatch(@RequestBody SettleIdsRequest req) {
        return ApiResult.ok(applyService.withdrawBatch(req));
    }

    /** 草稿删除 (V236): ids 单张/整批同枚, 物理删, data = {updated} */
    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/draft-delete")
    public ApiResult<SettleUpdatedView> draftDelete(@RequestBody SettleIdsRequest req) {
        return ApiResult.ok(applyService.draftDelete(req));
    }

    /** 非草稿结算申请删除: ids 单张/整批同枚, 物理删, 挂独立可配置权限点 */
    @RequiresPoint(SettleConstants.DELETE_POINT)
    @PostMapping("/delete")
    public ApiResult<SettleUpdatedView> deleteSubmitted(@RequestBody SettleIdsRequest req) {
        return ApiResult.ok(applyService.deleteSubmitted(req));
    }

    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/draft-submit")
    public ApiResult<SettleApplyView> draftSubmit(@RequestBody SettleDraftSubmitRequest req) {
        return ApiResult.ok(applyService.draftSubmit(req));
    }

    /** 批量提交草稿: ids 各自解析成批取并集, 同事务全或无, data = {updated} */
    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/draft-submit-batch")
    public ApiResult<SettleUpdatedView> draftSubmitBatch(@RequestBody SettleIdsRequest req) {
        return ApiResult.ok(applyService.draftSubmitBatch(req));
    }

    @RequiresPoint({SettleConstants.BIZ_APPROVE_POINT, SettleConstants.CONFIRM_POINT, SettleConstants.APPROVE_POINT, SettleConstants.FIN_APPROVE_POINT})
    @PostMapping("/pass")
    public ApiResult<SettleApplyView> pass(@RequestBody SettlePassRequest req) {
        return ApiResult.ok(applyService.pass(req));
    }

    @RequiresPoint(SettleConstants.REJECT_POINT)
    @PostMapping("/reject")
    public ApiResult<SettleApplyView> reject(@RequestBody SettleRejectRequest req) {
        return ApiResult.ok(applyService.reject(req));
    }

    /** 商务退回预检: 零副作用, 展开 BT 连带供应商并逐项判定可退性/沟通确认缺口 */
    @RequiresPoint(SettleConstants.REJECT_POINT)
    @PostMapping("/biz-return-preview")
    public ApiResult<SettleBizReturnPreviewView> bizReturnPreview(
            @RequestBody SettleBizReturnRequest req) {
        return ApiResult.ok(bizReturnService.preview(req));
    }

    /** 商务退回批量执行: BT 整批原子, 多批逐项独立成败 (部分成功), 快照可选 */
    @RequiresPoint(SettleConstants.REJECT_POINT)
    @PostMapping("/biz-return-batch")
    public ApiResult<SettleBizReturnBatchView> bizReturnBatch(
            @RequestBody SettleBizReturnRequest req) {
        return ApiResult.ok(bizReturnService.execute(req, false));
    }

    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/resubmit")
    public ApiResult<SettleApplyView> resubmit(@RequestBody SettleResubmitRequest req) {
        return ApiResult.ok(applyService.resubmit(req));
    }

    @RequiresPoint(SettleConstants.APPLY_POINT)
    @PostMapping("/withdraw")
    public ApiResult<SettleApplyView> withdraw(@RequestBody SettleIdRequest req) {
        return ApiResult.ok(applyService.withdraw(req));
    }

    @RequiresPoint(SettleConstants.BILL_UPLOAD_POINT)
    @PostMapping("/bill-upload")
    public ApiResult<SettleBillView> billUpload(@RequestBody SettleBillUploadRequest req) {
        return ApiResult.ok(billService.billUpload(req));
    }

    @RequiresPoint(SettleConstants.BILL_CONFIRM_POINT)
    @PostMapping("/bill-finance-confirm")
    public ApiResult<SettleBillView> billFinanceConfirm(@RequestBody SettleBillConfirmRequest req) {
        return ApiResult.ok(billService.billFinanceConfirm(req));
    }

    @RequiresPoint(SettleConstants.FIN_APPROVE_POINT)
    @PostMapping("/bill-approve")
    public ApiResult<SettleBillView> billApprove(@RequestBody SettleBillApproveRequest req) {
        return ApiResult.ok(billService.billApprove(req));
    }

    /** 供应商撤回结算单 (= 财务退回同构; 仅待财务审批窗口, 复用 bill.gen 点) */
    @RequiresPoint(SettleConstants.BILL_GEN_POINT)
    @PostMapping("/bill-withdraw")
    public ApiResult<SettleBillView> billWithdraw(@RequestBody SettleIdRequest req) {
        return ApiResult.ok(billService.billWithdraw(req));
    }

    @RequiresPoint(SettleConstants.BILL_GEN_POINT)
    @PostMapping("/bill-generate")
    public ApiResult<SettleGenerateView> billGenerate(@RequestBody SettleBillGenerateRequest req) {
        return ApiResult.ok(billGenService.generate(req));
    }

    @RequiresPoint(SettleConstants.PAY_POINT)
    @PostMapping("/bill-mark-result")
    public ApiResult<SettleBillView> billMarkResult(@RequestBody SettleBillMarkResultRequest req) {
        return ApiResult.ok(payService.billMarkResult(req));
    }

    @RequiresPoint(SettleConstants.PAY_POINT)
    @PostMapping("/bill-repay")
    public ApiResult<SettleBillView> billRepay(@RequestBody SettleBillRepayRequest req) {
        return ApiResult.ok(payService.billRepay(req));
    }

    /** 分次付款登记 (V319): 日期+金额, 部分→支付中、付清→支付成功; 批量 mark-paid = 整额登记同法 */
    @RequiresPoint(SettleConstants.PAY_POINT)
    @PostMapping("/bill-pay-register")
    public ApiResult<SettleBillView> billPayRegister(@RequestBody SettleBillPayRegisterRequest req) {
        return ApiResult.ok(payService.registerPay(req));
    }

    /** 作废结算单: 未付款的单退回并释放所挂申请 (意见必填; 复用财务审批点) */
    @RequiresPoint(SettleConstants.FIN_APPROVE_POINT)
    @PostMapping("/bill-void")
    public ApiResult<SettleBillView> billVoid(@RequestBody SettleBillVoidRequest req) {
        return ApiResult.ok(voidService.voidBill(req));
    }

    /** 红冲付款登记: 追加等额负数行, 已付合计回减 (与登记同一枚点) */
    @RequiresPoint(SettleConstants.PAY_POINT)
    @PostMapping("/bill-pay-reverse")
    public ApiResult<SettleBillView> billPayReverse(@RequestBody SettleBillPayReverseRequest req) {
        return ApiResult.ok(reverseService.reverse(req));
    }

    @RequiresPoint(SettleConstants.PAY_POINT)
    @PostMapping("/mark-paid")
    public ApiResult<SettleUpdatedView> markPaid(@RequestBody SettleMarkPaidRequest req) {
        return ApiResult.ok(payService.markPaid(req));
    }

    @RequiresPoint(SettleConstants.BILL_NOTE_POINT)
    @PatchMapping("/bill-paynote")
    public ApiResult<SettleBillView> billPayNote(@RequestBody SettleBillPayNoteRequest req) {
        return ApiResult.ok(billService.billPayNote(req));
    }

    /** 催办: preview=true 只回将发出的站内信原文 (不发不留痕), 否则发信 + 留痕; 同点同闸同组装 */
    @RequiresPoint(SettleConstants.URGE_POINT)
    @PostMapping("/urge-pm")
    public ApiResult<SettleUrgeResultView> urgePm(@RequestBody SettleUrgeRequest req) {
        return ApiResult.ok(Boolean.TRUE.equals(req.preview()) ? urgeService.preview(req) : urgeService.urgePm(req));
    }
}
