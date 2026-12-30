package com.jc.oa.reconcile.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.LinkSettleRef;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 逐票结算开票差异纯计算与本态推导 (ticket 07):
 * 差额 = 关联客户结算含税金额合计 − 发票价税合计 (入账到分, 零容差; 未关联差额为空);
 * 核对依据签名 = 发票 id/版本/金额 + 有序关联结算期 id/版本/金额, 依据变化即递增版本;
 * 状态机: 首次相符不建差异事项(进度空) / 非零差额待确认·待处理 / 说明处理中 /
 * 财务确认已确认 / 依据变化回到待确认·待处理并清当前有效说明与确认 / 差额消失已解决 / 失去关联待关联结算·待办。
 */
public final class ReconcileDiffCalcSupport {

    /** 当前依据计算结果 (金额均为入账到分; 未关联时 diffAmount 为 null) */
    public record Calc(InvoiceRef invoice, List<LinkSettleRef> links, BigDecimal invoiceAmount,
            BigDecimal linkedAmount, BigDecimal diffAmount, String diffSide, String basisKey) {
    }

    /** 重核后状态推导 (clearExplanation/clearConfirm = 依据变化或差额消失后清当前有效字段, 历史保留) */
    public record Next(String checkState, String progressState, int basisVersion, boolean basisChanged,
            boolean stateChanged, boolean diffChanged, boolean clearExplanation, boolean clearConfirm,
            String reason) {
    }

    private ReconcileDiffCalcSupport() {
    }

    /** 按发票当前单据与有效关联结算期计算差额与核对依据签名 */
    public static Calc calc(InvoiceRef inv, List<LinkSettleRef> rawLinks) {
        List<LinkSettleRef> links = sortedLinks(rawLinks);
        BigDecimal invoiceAmount = OaMoneyUtils.cents(inv.amountIncl());
        BigDecimal linkedAmount = linkedAmountOf(links);
        String basisKey = basisKeyOf(inv, invoiceAmount, links);
        if (links.isEmpty()) {
            return new Calc(inv, links, invoiceAmount, linkedAmount, null, "", basisKey);
        }
        BigDecimal diff = OaMoneyUtils.cents(linkedAmount.subtract(invoiceAmount));
        return new Calc(inv, links, invoiceAmount, linkedAmount, diff, sideOf(diff), basisKey);
    }

    /** 推导重核后的核对状态/异常进度/依据版本 */
    public static Next next(ReconInvoiceDiffEntity existing, Calc calc) {
        boolean basisChanged = existing == null || !Objects.equals(existing.getBasisKey(), calc.basisKey());
        int version = versionOf(existing, basisChanged);
        String check;
        String progress;
        boolean clearExplain = false;
        boolean clearConfirm = false;
        String reason;
        if (calc.links().isEmpty()) {
            check = ReconcileConstants.CHECK_PENDING_LINK;
            progress = ReconcileConstants.PROGRESS_TODO;
            clearExplain = existing != null && basisChanged;
            clearConfirm = clearExplain;
            reason = existing == null ? ReconcileConstants.REASON_CREATED
                    : (basisChanged ? ReconcileConstants.REASON_UNLINKED : "");
        } else if (calc.diffAmount().signum() == 0) {
            boolean hadException = hadException(existing);
            check = ReconcileConstants.CHECK_MATCHED;
            progress = hadException ? ReconcileConstants.PROGRESS_RESOLVED : ReconcileConstants.PROGRESS_NONE;
            clearExplain = existing != null && hadException;
            clearConfirm = clearExplain;
            reason = existing == null ? ReconcileConstants.REASON_CREATED
                    : (hadException ? ReconcileConstants.REASON_RESOLVED
                            : (basisChanged ? ReconcileConstants.REASON_BASIS_CHANGED : ""));
        } else {
            Next nonzero = nonzeroNext(existing, basisChanged);
            check = nonzero.checkState;
            progress = nonzero.progressState;
            clearExplain = nonzero.clearExplanation;
            clearConfirm = nonzero.clearConfirm;
            reason = nonzero.reason;
        }
        boolean stateChanged = existing == null || !Objects.equals(check, existing.getCheckState())
                || !Objects.equals(progress, existing.getProgressState());
        boolean diffChanged = existing == null || !sameAmount(existing.getDiffAmount(), calc.diffAmount());
        return new Next(check, progress, version, basisChanged, stateChanged, diffChanged,
                clearExplain, clearConfirm, reason);
    }

    /** 非零差额分支: 依据未变时保持已确认/处理中/待处理, 依据变化或首次发现回到待确认·待处理 */
    private static Next nonzeroNext(ReconInvoiceDiffEntity existing, boolean basisChanged) {
        Next keep = basisChanged ? null : unchangedNonzeroNext(existing);
        if (keep != null) {
            return keep;
        }
        boolean reset = existing != null && basisChanged;
        String reason = existing == null ? ReconcileConstants.REASON_CREATED
                : (basisChanged ? ReconcileConstants.REASON_BASIS_CHANGED : "");
        return new Next(ReconcileConstants.CHECK_TO_CONFIRM, ReconcileConstants.PROGRESS_PENDING,
                0, basisChanged, false, false, reset, reset, reason);
    }

    /** 依据未变的非零差异保持原态 (已确认/处理中/待处理); 其余返回 null 走重置分支 */
    private static Next unchangedNonzeroNext(ReconInvoiceDiffEntity existing) {
        if (existing == null) {
            return null;
        }
        String check = OaTexts.text(existing.getCheckState());
        String progress = OaTexts.text(existing.getProgressState());
        if (ReconcileConstants.CHECK_CONFIRMED.equals(check)) {
            return kept(ReconcileConstants.CHECK_CONFIRMED, ReconcileConstants.PROGRESS_CONFIRMED);
        }
        if (ReconcileConstants.CHECK_TO_CONFIRM.equals(check)
                && (ReconcileConstants.PROGRESS_IN_PROGRESS.equals(progress)
                        || ReconcileConstants.PROGRESS_PENDING.equals(progress))) {
            return kept(check, progress);
        }
        return null;
    }

    private static Next kept(String check, String progress) {
        return new Next(check, progress, 0, false, false, false, false, false, "");
    }

    /** 是否属于差异异常态 (待确认/已确认 或 曾进入处理进度; 重核与异常中心共用同一判据) */
    public static boolean isDiffExceptionState(String checkRaw, String progressRaw) {
        String check = OaTexts.text(checkRaw);
        String progress = OaTexts.text(progressRaw);
        return ReconcileConstants.CHECK_TO_CONFIRM.equals(check)
                || ReconcileConstants.CHECK_CONFIRMED.equals(check)
                || ReconcileConstants.PROGRESS_PENDING.equals(progress)
                || ReconcileConstants.PROGRESS_IN_PROGRESS.equals(progress)
                || ReconcileConstants.PROGRESS_CONFIRMED.equals(progress)
                || ReconcileConstants.PROGRESS_RESOLVED.equals(progress);
    }

    private static boolean hadException(ReconInvoiceDiffEntity existing) {
        return existing != null
                && isDiffExceptionState(existing.getCheckState(), existing.getProgressState());
    }

    private static int versionOf(ReconInvoiceDiffEntity existing, boolean basisChanged) {
        if (existing == null) {
            return 1;
        }
        int current = existing.getBasisVersion() == null ? 1 : existing.getBasisVersion();
        return basisChanged ? current + 1 : current;
    }

    private static List<LinkSettleRef> sortedLinks(List<LinkSettleRef> links) {
        List<LinkSettleRef> out = new ArrayList<>(links == null ? List.of() : links);
        out.sort(Comparator.comparing(LinkSettleRef::settleId, Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }

    private static BigDecimal linkedAmountOf(List<LinkSettleRef> links) {
        BigDecimal total = BigDecimal.ZERO;
        for (LinkSettleRef link : links) {
            total = total.add(OaMoneyUtils.cents(link.settleAmount()));
        }
        return OaMoneyUtils.cents(total);
    }

    /** 依据签名: 发票 id/版本/金额 + 关联结算期 id/版本/金额 (有序, 关联关系变化即变) */
    public static String basisKeyOf(InvoiceRef inv, BigDecimal invoiceAmount, List<LinkSettleRef> links) {
        StringBuilder sb = new StringBuilder("INV:")
                .append(inv.id()).append(":v").append(versionOf(inv.version())).append(':')
                .append(invoiceAmount.toPlainString());
        for (LinkSettleRef link : links) {
            sb.append("|S:").append(link.settleId())
                    .append(":v").append(versionOf(link.settleVersion())).append(':')
                    .append(OaMoneyUtils.cents(link.settleAmount()).toPlainString());
        }
        return sb.toString();
    }

    /** 差额方向展示词: 正数结算较高 / 负数开票较高 / 零一致 */
    public static String sideOf(BigDecimal diff) {
        if (diff == null) {
            return "";
        }
        int sign = diff.signum();
        if (sign > 0) {
            return ReconcileConstants.SIDE_SETTLEMENT_HIGHER;
        }
        if (sign < 0) {
            return ReconcileConstants.SIDE_INVOICE_HIGHER;
        }
        return ReconcileConstants.SIDE_EVEN;
    }

    /** 关联结算期 id 字符串列表 (按关联行序) */
    public static List<String> linkIds(List<LinkSettleRef> links) {
        List<String> out = new ArrayList<>();
        for (LinkSettleRef link : links == null ? List.<LinkSettleRef>of() : links) {
            if (link.settleId() != null) {
                out.add(String.valueOf(link.settleId()));
            }
        }
        return out;
    }

    /** 时间线状态展示串: 核对状态 / 处理进度 (进度空=无异常, 只出核对状态) */
    public static String pair(String checkState, String progressState) {
        String check = OaTexts.text(checkState);
        String progress = OaTexts.text(progressState);
        return progress.isEmpty() ? check : check + ReconcileConstants.PAIR_SEP + progress;
    }

    /** 金额相等 (均为到分; null 安全) */
    public static boolean sameAmount(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
    }

    private static int versionOf(Integer raw) {
        return raw == null || raw < 1 ? 1 : raw;
    }
}
