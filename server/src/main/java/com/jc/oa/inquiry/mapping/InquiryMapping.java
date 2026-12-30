package com.jc.oa.inquiry.mapping;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.inquiry.InquiryConstants;
import com.jc.oa.inquiry.dto.InquiryAttachView;
import com.jc.oa.inquiry.dto.InquiryConditionView;
import com.jc.oa.inquiry.dto.InquiryView;
import com.jc.oa.inquiry.entity.InquiryQuoteEntity;
import com.jc.oa.inquiry.enums.InquiryStatusEnum;
import com.jc.oa.inquiry.mapper.InquiryProjectRefMapper.ProjectRefRow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 询报价实体 → 视图纯映射 (final static, 零状态) 与 JSONB/日期/金额出参格式单点. */
public final class InquiryMapping {

    private InquiryMapping() {
    }

    /** 对外单据码 (读侧展示与留痕 docCode 同形) */
    public static String code(Long id) {
        return id == null ? "" : String.format(InquiryConstants.FMT_CODE, id);
    }

    public static String dateText(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    public static String dateTimeText(LocalDateTime value) {
        return value == null ? "" : OaTime.DATE_TIME.format(value);
    }

    public static String priceText(BigDecimal value) {
        return OaMoneyUtils.decText(value);
    }

    public static String amountText(BigDecimal value) {
        return value == null ? "" : OaMoneyUtils.moneyText(value);
    }

    public static List<InquiryConditionView> conditionsOf(String json) {
        return OaJsonb.readList(json, InquiryConditionView.class);
    }

    public static List<InquiryAttachView> attachmentsOf(String json) {
        return OaJsonb.readList(json, InquiryAttachView.class);
    }

    public static String conditionsJson(List<InquiryConditionView> items) {
        return OaJsonb.write(items == null ? List.of() : items);
    }

    public static String attachmentsJson(List<InquiryAttachView> items) {
        return OaJsonb.write(items == null ? List.of() : items);
    }

    public static InquiryView view(InquiryQuoteEntity e, ProjectRefRow project,
            String createdByName, String updatedByName) {
        return new InquiryView(
                e.getId() == null ? "" : String.valueOf(e.getId()),
                code(e.getId()),
                idText(e.getCustomerId()),
                OaTexts.text(e.getCustomerName()),
                dateText(e.getBizDate()),
                OaTexts.text(e.getStage()),
                OaTexts.text(e.getDataType()),
                OaTexts.text(e.getUnit()),
                OaTexts.text(e.getQueue()),
                priceText(e.getQuotePrice()),
                amountText(e.getQuoteAmount()),
                conditionsOf(e.getConditions()),
                OaTexts.text(e.getRawNote()),
                attachmentsOf(e.getAttachments()),
                OaTexts.text(e.getLostReason()),
                e.getStatus() == null ? InquiryStatusEnum.OPEN.code() : e.getStatus(),
                InquiryStatusEnum.textOf(e.getStatus()),
                idText(e.getProjectId()),
                project == null ? "" : OaTexts.trim(project.code()),
                project == null ? "" : OaTexts.trim(project.name()),
                OaTexts.text(e.getSource()),
                e.getVersion() == null ? 1 : e.getVersion(),
                OaTexts.text(createdByName),
                dateTimeText(e.getCreatedAt()),
                OaTexts.text(updatedByName),
                dateTimeText(e.getUpdatedAt()));
    }

    private static String idText(Long id) {
        return id == null ? "" : String.valueOf(id);
    }
}
