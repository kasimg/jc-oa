package com.jc.oa.ar.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.dto.ArInvoiceExtrasView;
import com.jc.oa.ar.dto.ArInvoiceLinkView;
import com.jc.oa.ar.dto.ArInvoiceView;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.util.List;

/**
 * 销项/进项发票行视图映射 (ticket 04): 票面确认字段 + 关联结算期/关联金额/来源/应收回款差异。
 * 金额输出一律两位小数十进制字符串; 关联状态仅销项派生 (待关联结算/已关联)。
 */
public final class ArInvoiceViewMapping {

    private ArInvoiceViewMapping() {
    }

    /** 单行发票视图 (客户/项目编号由调用方反查; 附加面来自批量装载) */
    public static ArInvoiceView view(FinInvoiceEntity r, String customer, String customerShort,
            String proj, ArInvoiceExtrasView extras) {
        List<ArInvoiceLinkView> links = extras.linksOf(r.getId());
        ArInvoiceExtrasView.Receipt rr = extras.receiptOf(r.getId());
        return new ArInvoiceView(OaTexts.text(r.getInvoiceNo()), ArMapping.dirText(r.getDirection()),
                ArMapping.payText(r.getPayState()), ArMapping.taxText(r.getTaxRate()),
                ArMapping.date(r.getIssuedOn()), OaTexts.text(proj), OaTexts.text(r.getInvoiceType()),
                ArMapping.deductText(r.getDeductType()), ArMapping.moneyOut(r.getAmountIncl()),
                OaTexts.text(customer), OaTexts.text(customerShort),
                r.getId() == null ? EMPTY : String.valueOf(r.getId()),
                OaTexts.text(r.getBuyerName()), OaTexts.text(r.getBuyerTaxId()),
                OaTexts.text(r.getSellerName()), OaTexts.text(r.getSellerTaxId()),
                ArMapping.amountExclText(r), ArMapping.taxAmountText(r),
                ArMapping.linkStatus(r.getDirection(), links.size()),
                extras.linkedAmountOf(r.getId()), links, extras.sourceOf(r.getId()),
                rr == null ? EMPTY : OaTexts.text(rr.id()),
                rr == null ? EMPTY : ArMapping.stateText(rr.status()),
                rr == null ? EMPTY : ArMapping.date(rr.receivedOn()),
                rr == null ? EMPTY : ArMapping.moneyOut(rr.amount()),
                receiptDiff(r, rr), r.getVersion() == null ? 1 : r.getVersion());
    }

    /** 已回款发票更正金额后的到账差异 (应收实收金额 - 发票价税合计); 未回款/无应收为空串 */
    private static String receiptDiff(FinInvoiceEntity inv, ArInvoiceExtrasView.Receipt rr) {
        if (rr == null || !Integer.valueOf(ArConstants.REC_STATUS_PAID).equals(rr.status())) {
            return EMPTY;
        }
        return OaMoneyUtils.moneyText(OaMoneyUtils.cents(rr.amount())
                .subtract(OaMoneyUtils.cents(inv.getAmountIncl())));
    }
}
