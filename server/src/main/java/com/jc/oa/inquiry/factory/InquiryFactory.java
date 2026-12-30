package com.jc.oa.inquiry.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.inquiry.InquiryConstants;
import com.jc.oa.inquiry.entity.InquiryQuoteEntity;
import com.jc.oa.inquiry.enums.InquiryStatusEnum;
import com.jc.oa.inquiry.mapping.InquiryMapping;
import com.jc.oa.inquiry.service.InquiryValidator;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 询报价实体造行与编辑差异单点 (ADR 0008 价格变动前后值钩子):
 * 新建落状态 0 与版本 1; 编辑产出留痕差异 (客户/业务时间/条件/单价/金额等), 有变化才覆盖并递增版本.
 */
@Component
public class InquiryFactory {

    public InquiryQuoteEntity created(InquiryValidator.Form form) {
        InquiryQuoteEntity entity = new InquiryQuoteEntity();
        applyValues(entity, form);
        entity.setStatus(InquiryStatusEnum.OPEN.code());
        entity.setLostReason("");
        entity.setVersion(1);
        return entity;
    }

    /** 编辑: 返回字段变更清单; 非空时覆盖表单面并递增版本, 空则不改行 */
    public List<TrailFieldChangeInput> apply(InquiryQuoteEntity target, InquiryValidator.Form form) {
        List<TrailFieldChangeInput> changes = changesOf(target, form);
        if (changes.isEmpty()) {
            return changes;
        }
        applyValues(target, form);
        target.setVersion((target.getVersion() == null ? 1 : target.getVersion()) + 1);
        return changes;
    }

    private static List<TrailFieldChangeInput> changesOf(InquiryQuoteEntity old,
            InquiryValidator.Form form) {
        List<TrailFieldChangeInput> out = new ArrayList<>();
        addText(out, InquiryConstants.FIELD_CUSTOMER, InquiryConstants.LABEL_CUSTOMER,
                old.getCustomerName(), form.customerName());
        addText(out, InquiryConstants.FIELD_BIZ_DATE, InquiryConstants.LABEL_BIZ_DATE,
                InquiryMapping.dateText(old.getBizDate()), InquiryMapping.dateText(form.bizDate()));
        addText(out, InquiryConstants.FIELD_STAGE, InquiryConstants.LABEL_STAGE, old.getStage(), form.stage());
        addText(out, InquiryConstants.FIELD_DATA_TYPE, InquiryConstants.LABEL_DATA_TYPE,
                old.getDataType(), form.dataType());
        addText(out, InquiryConstants.FIELD_UNIT, InquiryConstants.LABEL_UNIT, old.getUnit(), form.unit());
        addText(out, InquiryConstants.FIELD_QUEUE, InquiryConstants.LABEL_QUEUE, old.getQueue(), form.queue());
        addPrice(out, old.getQuotePrice(), form.quotePrice());
        addAmount(out, old.getQuoteAmount(), form.quoteAmount());
        addJson(out, InquiryConstants.FIELD_CONDITIONS, InquiryConstants.LABEL_CONDITIONS,
                InquiryMapping.conditionsOf(old.getConditions()), form.conditions());
        addText(out, InquiryConstants.FIELD_RAW_NOTE, InquiryConstants.LABEL_RAW_NOTE,
                old.getRawNote(), form.rawNote());
        addJson(out, InquiryConstants.FIELD_ATTACHMENTS, InquiryConstants.LABEL_ATTACHMENTS,
                InquiryMapping.attachmentsOf(old.getAttachments()), form.attachments());
        addText(out, InquiryConstants.FIELD_SOURCE, InquiryConstants.LABEL_SOURCE, old.getSource(), form.source());
        return out;
    }

    private static void applyValues(InquiryQuoteEntity e, InquiryValidator.Form form) {
        e.setCustomerId(form.customerId());
        e.setCustomerName(form.customerName());
        e.setBizDate(form.bizDate());
        e.setStage(form.stage());
        e.setDataType(form.dataType());
        e.setUnit(form.unit());
        e.setQueue(form.queue());
        e.setQuotePrice(form.quotePrice());
        e.setQuoteAmount(form.quoteAmount());
        e.setConditions(InquiryMapping.conditionsJson(form.conditions()));
        e.setRawNote(form.rawNote());
        e.setAttachments(InquiryMapping.attachmentsJson(form.attachments()));
        e.setSource(form.source());
    }

    private static void addText(List<TrailFieldChangeInput> out, String field, String label,
            String before, String after) {
        String b = OaTexts.text(before);
        String a = OaTexts.text(after);
        if (!b.equals(a)) {
            out.add(TrailFieldChangeInput.of(field, label, b, a));
        }
    }

    private static void addPrice(List<TrailFieldChangeInput> out, BigDecimal before, BigDecimal after) {
        if (sameDecimal(before, after)) {
            return;
        }
        out.add(TrailFieldChangeInput.of(InquiryConstants.FIELD_QUOTE_PRICE,
                InquiryConstants.LABEL_QUOTE_PRICE, InquiryMapping.priceText(before),
                InquiryMapping.priceText(after)));
    }

    private static void addAmount(List<TrailFieldChangeInput> out, BigDecimal before, BigDecimal after) {
        if (sameDecimal(before, after)) {
            return;
        }
        out.add(TrailFieldChangeInput.of(InquiryConstants.FIELD_QUOTE_AMOUNT,
                InquiryConstants.LABEL_QUOTE_AMOUNT, InquiryMapping.amountText(before),
                InquiryMapping.amountText(after)));
    }

    private static void addJson(List<TrailFieldChangeInput> out, String field, String label,
            List<?> before, List<?> after) {
        if (Objects.equals(before, after)) {
            return;
        }
        out.add(TrailFieldChangeInput.of(field, label, OaJsonb.write(before), OaJsonb.write(after)));
    }

    private static boolean sameDecimal(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
    }
}
