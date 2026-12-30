package com.jc.oa.settle.service.support;

import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.common.base.OaTexts;

import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleLineRequest;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.List;

/**
 * 结算申请明细行级闸 (静态纯函数, 2026-10-28 刀): 类型/单位完整 FORM_INVALID + 数量负 STL-0023 +
 * 系数越界 STL-0011, 草稿同过。数量口径与 web 结算发起 (expandRows 全组合展开, 未产量行合法落 0,
 * 提交不过滤) 同判据 —— 行级只拦负数不拦 0; 返回是否存在数量>0 的行, 提交级「至少一行>0」
 * (STL-0024) 由 SettleApplyService 按 asDraft 决定拦不拦。
 */
public final class SettleLineGate {

    private SettleLineGate() {
    }

    /** 行级闸逐行判, 返回是否存在数量>0 的行 (数量/单价/手填金额非负, 系数 0~100 整数) */
    public static boolean linesOk(List<SettleLineRequest> lines) {
        boolean hasPositive = false;
        for (SettleLineRequest line : SettleMapping.safe(lines)) {
            if (!SettleMapping.lineOk(line.type(), line.unit())) {
                throw SettleErrorCode.FORM_INVALID.of();
            }
            hasPositive = checkQty(line) || hasPositive;
            checkPrice(line);
            checkAmount(line);
            checkCoef(line);
        }
        return hasPositive;
    }

    private static boolean checkQty(SettleLineRequest line) {
        BigDecimal qty = SettleMapping.num(line.qty());
        if (qty == null) {
            return false;
        }
        if (qty.signum() < 0) {
            throw SettleErrorCode.LINE_QTY_NEGATIVE.of(trim(line.type()));
        }
        return qty.signum() > 0;
    }

    private static void checkPrice(SettleLineRequest line) {
        BigDecimal price = SettleMapping.num(line.price());
        if (price != null && price.signum() < 0) {
            throw SettleErrorCode.LINE_PRICE_NEGATIVE.of(trim(line.type()));
        }
    }

    private static void checkAmount(SettleLineRequest line) {
        BigDecimal amount = SettleMapping.num(line.amount());
        if (amount != null && amount.signum() < 0) {
            throw SettleErrorCode.LINE_AMOUNT_NEGATIVE.of(trim(line.type()));
        }
    }

    private static void checkCoef(SettleLineRequest line) {
        BigDecimal coef = SettleMapping.num(line.coef());
        if (coef != null && (coef.signum() < 0 || coef.compareTo(BigDecimal.valueOf(100)) > 0
                || coef.stripTrailingZeros().scale() > 0)) {
            throw SettleErrorCode.COEF_RANGE.of(trim(line.type()));
        }
    }

    /** 正式提交价闸: 所有数量>0 的行必须填写单价 (显式 0 合法, 空价拒 STL-0050) */
    public static void requirePositiveLinesPriced(List<SettleLineRequest> lines) {
        for (SettleLineRequest line : SettleMapping.safe(lines)) {
            BigDecimal qty = SettleMapping.num(line.qty());
            if (qty == null || qty.signum() <= 0) {
                continue;
            }
            if (SettleMapping.num(line.price()) == null) {
                throw SettleErrorCode.LINE_PRICE_REQUIRED.of(trim(line.type()));
            }
        }
    }

    /** 落库行提交价闸 (草稿提交/不带修改重提): 正数量行 price 为空拒 STL-0050 */
    public static void requirePositiveLinesPricedEntities(
            List<com.jc.oa.settle.entity.SettleApplyLineEntity> lines) {
        for (com.jc.oa.settle.entity.SettleApplyLineEntity line : SettleMapping.safe(lines)) {
            if (line.getQty() != null && line.getQty().signum() > 0 && line.getPrice() == null) {
                throw SettleErrorCode.LINE_PRICE_REQUIRED.of(OaTexts.text(line.getDataType()));
            }
        }
    }
}
