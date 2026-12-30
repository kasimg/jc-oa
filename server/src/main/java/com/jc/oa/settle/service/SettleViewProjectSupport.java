package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleApplyView;
import com.jc.oa.settle.dto.SettleBillLogView;
import com.jc.oa.settle.dto.SettleBillPaymentView;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleStepView;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商会话结算投影 (SettleViewAssembler 拆出): 申请五词/steps 只留末次驳回后的供应商确认;
 * 结算单九词/logs 词面清洗/内部字段清空/rounds 置空/payments 去备注改我方 (红冲行照实下发)。
 */
@Component
@RequiredArgsConstructor
class SettleViewProjectSupport {

    private final RoleViewSource roleViews;

    private static final String PORTAL_BILL_STARTED = "已发起";
    private static final List<String> DETAIL_BANNED = List.of("待商务审批", "待总经办审批", "待财务审批",
            "待财务确认", "待供应商上传确认", "待供应商确认", "PM 提交", "商务审批", "总经办审批",
            "财务审批", "财务确认", "财务驳回", SettleConstants.NODE_BIZ_RETURN, "成本计入", "生产成本", "外协采购");
    private static final Map<String, String> LOG_ACTS = Map.ofEntries(
            Map.entry("生成结算单", PORTAL_BILL_STARTED), Map.entry("发起结算单申请", PORTAL_BILL_STARTED),
            Map.entry("发起结算单", PORTAL_BILL_STARTED), Map.entry("上传材料并确认", "你已上传材料并确认"),
            Map.entry("财务审批通过", "我方已受理"), Map.entry("财务确认", "我方已确认材料"),
            Map.entry("财务驳回", "待重新上传"), Map.entry("财务审批退回", "已退回"),
            Map.entry("作废结算单", "已退回"), Map.entry("撤回结算单", "已撤回"),
            Map.entry("付款结果", "付款结果"), Map.entry("登记付款", "付款结果"),
            Map.entry("重新发起付款", "重新发起付款"));

    boolean supplierSession() {
        RoleView role = roleViews.current();
        return role != null && role.supplierSession();
    }

    /** 供应商会话申请投影: state 五词 / steps 仅最后一次驳回之后的供应商确认且 acct 空 / batch 空 / lines·pm 保留 */
    SettleApplyView projectApply(SettleApplyView v) {
        if (!supplierSession()) {
            return v;
        }
        List<SettleStepView> all = v.steps();
        int lastReject = -1;
        for (int i = 0; i < all.size(); i++) {
            if (!all.get(i).ok()) {
                lastReject = i;
            }
        }
        List<SettleStepView> steps = all.subList(Math.max(lastReject, 0), all.size()).stream()
                .filter(s -> SettleConstants.NODE_SUP.equals(s.node()))
                .map(s -> new SettleStepView(s.node(), s.ok(), s.who(), EMPTY, s.role(), s.at(), s.note()))
                .toList();
        return new SettleApplyView(v.id(), v.at(), v.pm(), v.sup(), v.supplierName(), v.proj(), v.month(),
                v.payMonth(), v.payer(), v.way(), applyState(v.state(), v.supplierConfirmed()), v.ver(),
                v.note(), steps, v.lines(), EMPTY, v.supAccount(), List.of(), v.supplierConfirmed());
    }

    private static String applyState(String s, boolean ok) {
        return switch (s) {
            case SettleConstants.STATE_DRAFT, SettleConstants.STATE_BIZ -> "未开始";
            case SettleConstants.STATE_SUP -> ok ? "已确认" : "待确认";
            case SettleConstants.STATE_SETTLED -> "已结算";
            case SettleConstants.STATE_RETURNED -> "已回退";
            default -> SettleConstants.STATE_GM.equals(s) || SettleConstants.STATE_FIN.equals(s) ? "已确认" : "未开始";
        };
    }

    /** 供应商会话结算单投影: state 九词 / logs 词面清洗 / 内部字段清空 / rounds 置空 / payments 去 note 改我方 */
    SettleBillView projectBill(SettleBillView v) {
        if (!supplierSession()) {
            return v;
        }
        List<SettleBillLogView> logs = v.logs().stream().map(this::supplierLog).toList();
        List<SettleBillPaymentView> pays = v.payments().stream()
                .map(p -> new SettleBillPaymentView(p.id(), p.date(), p.amount(), EMPTY, "我方", p.at(),
                        p.reversed(), p.reversedPaymentId()))
                .toList();
        return new SettleBillView(v.id(), v.sup(), v.supplierName(), v.payer(), v.month(), v.payMonth(),
                v.amount(), billState(v.state()), v.ver(), v.rejectNote(), v.supplement(), v.mid(), v.end(),
                v.accountId(), v.bank(), v.bankNo(), v.acct(), v.holder(), v.applies(), v.genAt(), EMPTY, EMPTY, v.batchNote(), EMPTY, List.of(),
                EMPTY, EMPTY, v.agreementNo(), v.agreementSignedOn(), v.agreementDateSource(),
                v.periods(), v.stampFiles(), v.invFiles(), logs, SettleMapping.moneyOut(BigDecimal.ZERO),
                v.paidAmount(), v.unpaidAmount(), pays, new ArrayList<>(), v.projectIds());
    }

    /** 门户结算单九词投影 (内部状态值直接映射; 余额读口供应商会话复用同一词面) */
    static String portalBillState(Integer status) {
        return billState(SettleMapping.billStateText(status));
    }

    private static String billState(String s) {
        return switch (s) {
            case SettleConstants.BILL_PENDING_UPLOAD -> "待上传材料";
            case SettleConstants.BILL_PENDING_FIN -> "材料已提交";
            case SettleConstants.BILL_UNPAID, SettleConstants.BILL_PAYING, SettleConstants.PAY_SUCCESS,
                    SettleConstants.PAY_FAILED, SettleConstants.BILL_RETURNED -> s;
            case SettleConstants.BILL_REJECTED -> "待重新上传";
            default -> PORTAL_BILL_STARTED;
        };
    }

    private SettleBillLogView supplierLog(SettleBillLogView l) {
        boolean own = "上传材料并确认".equals(l.act()) || "撤回结算单".equals(l.act());
        return new SettleBillLogView(l.at(), logAct(l.act()), own || !hasText(l.who()) ? l.who() : "我方",
                EMPTY, scrub(l.detail()));
    }

    private static String logAct(String act) {
        return LOG_ACTS.getOrDefault(act, "进度更新");
    }

    private static String scrub(String detail) {
        List<String> kept = new ArrayList<>(List.of(text(detail).split("[；，]")));
        kept.removeIf(part -> DETAIL_BANNED.stream().anyMatch(part::contains));
        return String.join("，", kept);
    }
}
