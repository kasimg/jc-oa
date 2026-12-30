package com.jc.oa.settle.service.support;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.dto.MoneyCalcBasisView;
import com.jc.oa.settle.dto.SettleCustomerSideView;
import com.jc.oa.settle.dto.SettleLineView;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.SettleLineStore;
import java.math.BigDecimal;
import java.util.Map;

/**
 * 结算申请明细读出参装配 (含商务视角客户侧快照; 未授权时 side=null, NON_NULL 不序列化)。
 * 金额口径: 金额固定两位小数字符串, 数量/单价省略无效尾零; 有效金额取计算依据 rawProduct
 * (保留未提前舍入的乘积标度); 最终入账金额以落库 final_amount 为准, 历史规则版本不重算。
 */
public final class SettleLineViewSupport {

    private static final String LEGACY = "LEGACY";

    private SettleLineViewSupport() {
    }

    public static SettleLineView of(SettleApplyLineEntity line, Map<Long, String> stages,
            SettleCustomerSideView side) {
        boolean priced = line.getPrice() != null;
        boolean manual = Boolean.TRUE.equals(line.getAmountEdited()) && line.getAmount() != null;
        SideFields s = side == null ? SideFields.EMPTY : SideFields.of(side);
        BigDecimal finalAmount = SettleLineStore.finalOf(line);
        MoneyCalcBasisView calc = basis(line, priced, finalAmount);
        String amount = !priced && !manual ? EMPTY : amountText(calc, line);
        return new SettleLineView(
                line.getCombinationRowId() == null ? EMPTY : String.valueOf(line.getCombinationRowId()),
                OaTexts.text(line.getDataType()), OaTexts.text(line.getUnit()),
                stages.getOrDefault(line.getId(), EMPTY),
                SettleMapping.decOut(line.getQty()),
                priced ? SettleMapping.decOut(line.getPrice()) : EMPTY,
                amount,
                SettleMapping.moneyOut(line.getBonus()),
                line.getCoef() == null ? 100 : line.getCoef(),
                line.getListPrice() == null ? EMPTY : SettleMapping.decOut(line.getListPrice()),
                Boolean.TRUE.equals(line.getPriceEdited()), Boolean.TRUE.equals(line.getAmountEdited()),
                OaTexts.text(line.getRemark()), OaTexts.text(line.getQueue()),
                OaTexts.text(line.getPricingRemark()),
                s.customerPricingId(), s.type(), s.unit(), s.qty(), s.price(), s.amount(),
                SettleMapping.moneyOut(finalAmount), calc);
    }

    /** 行有效金额: 计算依据 rawProduct 优先 (超过两位小数保留完整乘积), 否则按金额两位小数 */
    private static String amountText(MoneyCalcBasisView calc, SettleApplyLineEntity line) {
        BigDecimal raw = OaTexts.num(calc == null ? null : calc.rawProduct());
        if (raw != null) {
            return OaMoneyUtils.effectiveText(raw);
        }
        return SettleMapping.moneyOut(line.getAmount());
    }

    /** 读侧计算依据: 新行取落库 JSONB; 历史行按当时数值合成 (规则版本=LEGACY, 不按现规则重算) */
    private static MoneyCalcBasisView basis(SettleApplyLineEntity line, boolean priced,
            BigDecimal finalAmount) {
        if (OaTexts.hasText(line.getCalcBasis())) {
            return OaJsonb.read(line.getCalcBasis(), MoneyCalcBasisView.class);
        }
        BigDecimal amount = OaTexts.nvl(line.getAmount());
        int coef = line.getCoef() == null ? 100 : line.getCoef();
        BigDecimal scaledRaw = OaMoneyUtils.scaledPreRound(amount, coef);
        BigDecimal rounded = OaMoneyUtils.cents(scaledRaw);
        boolean manual = Boolean.TRUE.equals(line.getAmountEdited());
        String ruleVersion = OaTexts.hasText(line.getRuleVersion()) ? line.getRuleVersion() : LEGACY;
        return new MoneyCalcBasisView(ruleVersion, SettleMapping.decOut(OaTexts.nvl(line.getQty())),
                priced ? SettleMapping.decOut(line.getPrice()) : EMPTY,
                manual ? SettleMapping.decOut(amount) : null, Integer.valueOf(coef),
                SettleMapping.decOut(amount), SettleMapping.decOut(scaledRaw),
                OaMoneyUtils.moneyText(rounded), manual, OaMoneyUtils.moneyText(OaTexts.nvl(line.getBonus())),
                OaMoneyUtils.moneyText(finalAmount));
    }

    private record SideFields(String customerPricingId, String type, String unit, Object qty,
            Object price, Object amount) {
        private static final SideFields EMPTY = new SideFields(null, null, null, null, null, null);

        private static SideFields of(SettleCustomerSideView side) {
            return new SideFields(side.customerPricingId(), side.type(), side.unit(), side.qty(),
                    side.price(), side.amount());
        }
    }
}
