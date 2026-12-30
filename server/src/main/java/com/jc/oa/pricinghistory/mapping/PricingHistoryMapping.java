package com.jc.oa.pricinghistory.mapping;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.pricinghistory.PricingHistoryTexts;
import com.jc.oa.pricinghistory.dto.PricingHistoryConditionView;
import com.jc.oa.pricinghistory.dto.PricingHistoryView;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 历史计价台账实体 → 视图纯映射 (final static, 零状态); 金额/数量/日期文本口径单点. */
public final class PricingHistoryMapping {

    private PricingHistoryMapping() {
    }

    public static PricingHistoryView view(PricingHistoryEntity e) {
        return new PricingHistoryView(
                idText(e.getId()), evidence(e.getSide()), PricingHistoryTexts.side(e.getSide()),
                evidence(e.getEntryKind()), PricingHistoryTexts.entryKind(e.getEntryKind()),
                dateText(e.getBizDate()), OaTexts.text(e.getPeriod()),
                dateText(e.getApplicableFrom()), dateText(e.getApplicableTo()),
                idText(e.getCounterpartyId()), OaTexts.text(e.getCounterpartyName()),
                idText(e.getCustomerId()), OaTexts.text(e.getCustomerName()),
                idText(e.getSupplierId()), OaTexts.text(e.getSupplierName()),
                idText(e.getBaseId()), OaTexts.text(e.getBaseName()),
                idText(e.getProjectId()), OaTexts.text(e.getProjectCode()),
                OaTexts.text(e.getProjectName()), OaTexts.text(e.getIndustry()),
                OaTexts.text(e.getOwner()), OaTexts.text(e.getPm()),
                OaTexts.text(e.getStage()), OaTexts.text(e.getDataType()),
                OaTexts.text(e.getUnit()), OaTexts.text(e.getQueue()),
                conditionsOf(e.getConditions()), OaTexts.text(e.getRawNote()),
                evidence(e.getSourceDocKind()), PricingHistoryTexts.sourceDocKind(e.getSourceDocKind()),
                idText(e.getSourceDocId()), OaTexts.text(e.getSourceDocCode()),
                OaTexts.text(e.getSourceLineRef()), e.getSourceVersion() == null ? 1 : e.getSourceVersion(),
                idText(e.getCustomerPricingId()), idText(e.getExecutionDetailId()),
                decText(e.getArPrice()), moneyText(e.getCustomerAmount()),
                decText(e.getEstQty()), decText(e.getQty()),
                decText(e.getExecRefPrice()), decText(e.getExecSettlePrice()),
                OaTexts.text(e.getPriceBasis()), Boolean.TRUE.equals(e.getManualOverride()),
                e.getCoef(), moneyText(e.getBonus()), moneyText(e.getFinalAmount()),
                OaTexts.text(e.getPriceField()), decText(e.getPriceBefore()),
                decText(e.getPriceAfter()), dateTimeText(e.getEffectiveAt()),
                OaTexts.text(e.getOperatorName()), OaTexts.text(e.getChangeReason()),
                OaJsonb.readMap(e.getCalcBasis()), OaJsonb.readMap(e.getSnapshot()),
                OaJsonb.readStrList(e.getMissing()));
    }

    public static List<PricingHistoryConditionView> conditionsOf(String json) {
        return OaJsonb.readList(json, PricingHistoryConditionView.class);
    }

    public static String conditionsJson(List<PricingHistoryConditionView> items) {
        return OaJsonb.write(items == null ? List.of() : items);
    }

    public static String dateText(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    public static String dateTimeText(LocalDateTime value) {
        return value == null ? "" : OaTime.DATE_TIME.format(value);
    }

    public static String decText(BigDecimal value) {
        return OaMoneyUtils.decText(value);
    }

    public static String moneyText(BigDecimal value) {
        return value == null ? "" : OaMoneyUtils.moneyText(value);
    }

    public static String idText(Long id) {
        return id == null ? "" : String.valueOf(id);
    }

    private static String evidence(String value) {
        return OaTexts.text(value);
    }

    private static final java.util.concurrent.atomic.AtomicLong STAMP_SEQ = new java.util.concurrent.atomic.AtomicLong();

    /** 当前业务时刻毫秒 + 进程内序 (配置类调价幂等键用, 同一事务/同一秒内不碰撞) */
    public static String stamp() {
        return OaTime.now().atZone(OaTime.ZONE).toInstant().toEpochMilli() + "-"
                + STAMP_SEQ.incrementAndGet();
    }

    /** 视图条件项文本 (导出/前端展示同口径) */
    public static String conditionsText(List<PricingHistoryConditionView> items) {
        StringBuilder sb = new StringBuilder();
        for (PricingHistoryConditionView item : items) {
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(OaTexts.text(item.name())).append('=').append(OaTexts.text(item.value()));
        }
        return sb.toString();
    }
}
