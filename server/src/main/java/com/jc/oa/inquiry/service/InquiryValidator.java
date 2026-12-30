package com.jc.oa.inquiry.service;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.inquiry.InquiryConstants;
import com.jc.oa.inquiry.InquiryErrorCode;
import com.jc.oa.inquiry.dto.InquiryAttachView;
import com.jc.oa.inquiry.dto.InquiryConditionView;
import com.jc.oa.inquiry.dto.InquirySaveRequest;
import com.jc.oa.inquiry.entity.InquiryQuoteEntity;
import com.jc.oa.inquiry.enums.InquiryStatusEnum;
import com.jc.oa.inquiry.mapper.InquiryCustomerRefMapper;
import com.jc.oa.inquiry.mapper.InquiryCustomerRefMapper.CustomerRefRow;
import com.jc.oa.inquiry.mapper.InquiryProjectRefMapper;
import com.jc.oa.inquiry.mapper.InquiryProjectRefMapper.ProjectRefRow;
import com.jc.oa.inquiry.mapper.InquiryQuoteMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 询报价写链规则闸 (校验外置): 客户/潜在客户、业务时间、列宽、报价数值、结构化条件与附件归一,
 * 以及未成交/关联项目的状态闸与项目编号解析.
 */
@Component
@RequiredArgsConstructor
public class InquiryValidator {

    private final InquiryQuoteMapper mapper;
    private final InquiryCustomerRefMapper customerRef;
    private final InquiryProjectRefMapper projectRef;

    /** 归一后的表单面 (新建/编辑同形) */
    public record Form(Long customerId, String customerName, LocalDate bizDate, String stage,
            String dataType, String unit, String queue, BigDecimal quotePrice, BigDecimal quoteAmount,
            List<InquiryConditionView> conditions, String rawNote, List<InquiryAttachView> attachments,
            String source, String reason) {
    }

    private record CustomerPart(Long id, String name) {
    }

    private record PricePart(BigDecimal price, BigDecimal amount) {
    }

    /** 新建/编辑表单归一 (校验失败一律 INQ-0002/INQ-0003) */
    public Form normalizeSave(InquirySaveRequest req) {
        if (req == null) {
            throw InquiryErrorCode.FORM_INVALID.of("请求体不能为空");
        }
        CustomerPart customer = customer(req.customerId(), req.customerName());
        PricePart price = prices(req.quotePrice(), req.quoteAmount());
        return new Form(customer.id(), customer.name(), requireDate(req.bizDate()),
                optionalText(req.stage(), InquiryConstants.LABEL_STAGE, InquiryConstants.STAGE_MAX, ""),
                requiredText(req.dataType(), InquiryConstants.LABEL_DATA_TYPE, InquiryConstants.DATA_TYPE_MAX),
                requiredText(req.unit(), InquiryConstants.LABEL_UNIT, InquiryConstants.UNIT_MAX),
                optionalText(req.queue(), InquiryConstants.LABEL_QUEUE, InquiryConstants.QUEUE_MAX, ""),
                price.price(), price.amount(), conditions(req.conditions()),
                optionalText(req.rawNote(), InquiryConstants.LABEL_RAW_NOTE, InquiryConstants.RAW_NOTE_MAX, ""),
                attachments(req.attachments()),
                optionalText(req.source(), InquiryConstants.LABEL_SOURCE, InquiryConstants.SOURCE_MAX,
                        InquiryConstants.DEFAULT_SOURCE),
                optionalText(req.reason(), "变更原因", InquiryConstants.REASON_MAX, ""));
    }

    /** id 可空查询 (新建返回 null); 非空但非法/不存在/已删 → INQ-0001 */
    public InquiryQuoteEntity requireOptionalExisting(String rawId) {
        String idText = OaTexts.trim(rawId);
        if (!OaTexts.hasText(idText)) {
            return null;
        }
        long id = parseId(idText);
        return InquiryErrorCode.NOT_FOUND.require(mapper.selectById(id));
    }

    public InquiryQuoteEntity requireExisting(String rawId) {
        return InquiryErrorCode.NOT_FOUND.require(requireOptionalExisting(rawId));
    }

    /** 标记未成交闸: 已成交(已关联项目)不可标记未成交 */
    public void requireLostAllowed(InquiryQuoteEntity current) {
        if (Integer.valueOf(InquiryStatusEnum.WON.code()).equals(current.getStatus())) {
            throw InquiryErrorCode.STATUS_INVALID.of("已成交的询报价记录不能标记未成交");
        }
    }

    /** 关联项目闸: 已关联或已未成交的询报价记录不可再关联 */
    public void requireLinkAllowed(InquiryQuoteEntity current) {
        if (Integer.valueOf(InquiryStatusEnum.WON.code()).equals(current.getStatus())) {
            throw InquiryErrorCode.STATUS_INVALID.of("询报价记录已关联项目");
        }
        if (Integer.valueOf(InquiryStatusEnum.LOST.code()).equals(current.getStatus())) {
            throw InquiryErrorCode.STATUS_INVALID.of("未成交的询报价记录不能关联项目");
        }
    }

    /** 按项目编号解析目标项目 (不存在 INQ-0004) */
    public ProjectRefRow requireProject(String rawCode) {
        String code = OaTexts.trim(rawCode);
        if (!OaTexts.hasText(code)) {
            throw InquiryErrorCode.PROJECT_NOT_FOUND.of();
        }
        return InquiryErrorCode.PROJECT_NOT_FOUND.require(projectRef.byCode(code));
    }

    public String lostReason(String raw) {
        return optionalText(raw, "未成交原因", InquiryConstants.LOST_REASON_MAX, "");
    }

    private CustomerPart customer(String rawId, String rawName) {
        String idText = OaTexts.trim(rawId);
        if (OaTexts.hasText(idText)) {
            long id;
            try {
                id = Long.parseLong(idText);
            } catch (NumberFormatException e) {
                throw InquiryErrorCode.CUSTOMER_NOT_FOUND.of();
            }
            CustomerRefRow row = InquiryErrorCode.CUSTOMER_NOT_FOUND.require(customerRef.byId(id));
            return new CustomerPart(row.id(), OaTexts.text(row.name()));
        }
        String name = OaTexts.trim(rawName);
        if (!OaTexts.hasText(name)) {
            throw InquiryErrorCode.FORM_INVALID.of("请选择客户或填写潜在客户名称");
        }
        if (name.length() > InquiryConstants.CUSTOMER_NAME_MAX) {
            throw InquiryErrorCode.FORM_INVALID.of("客户名称最长 " + InquiryConstants.CUSTOMER_NAME_MAX + " 字");
        }
        return new CustomerPart(null, name);
    }

    private static LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw InquiryErrorCode.FORM_INVALID.of("业务时间须为 YYYY-MM-DD");
        }
        return date;
    }

    private static String requiredText(String raw, String label, int max) {
        String value = OaTexts.trim(raw);
        if (!OaTexts.hasText(value)) {
            throw InquiryErrorCode.FORM_INVALID.of(label + "不能为空");
        }
        return checkLength(value, label, max);
    }

    private static String optionalText(String raw, String label, int max, String fallback) {
        String value = OaTexts.trim(raw);
        return value.isEmpty() ? fallback : checkLength(value, label, max);
    }

    private static String checkLength(String value, String label, int max) {
        if (value.length() > max) {
            throw InquiryErrorCode.FORM_INVALID.of(label + "最长 " + max + " 字");
        }
        return value;
    }

    private PricePart prices(Object rawPrice, Object rawAmount) {
        BigDecimal price = normalizePrice(rawPrice);
        BigDecimal amount = normalizeAmount(rawAmount);
        if (price == null && amount == null) {
            throw InquiryErrorCode.FORM_INVALID.of("请至少填写报价单价或报价金额");
        }
        return new PricePart(price, amount);
    }

    private static BigDecimal normalizePrice(Object raw) {
        BigDecimal value = parseMoney(raw, InquiryConstants.LABEL_QUOTE_PRICE);
        if (value == null) {
            return null;
        }
        if (value.signum() < 0) {
            throw InquiryErrorCode.FORM_INVALID.of(InquiryConstants.LABEL_QUOTE_PRICE + "不能为负数");
        }
        if (value.stripTrailingZeros().scale() > InquiryConstants.PRICE_SCALE_MAX) {
            throw InquiryErrorCode.FORM_INVALID.of(InquiryConstants.LABEL_QUOTE_PRICE + "最多 8 位小数");
        }
        return value.stripTrailingZeros();
    }

    private static BigDecimal normalizeAmount(Object raw) {
        BigDecimal value = parseMoney(raw, InquiryConstants.LABEL_QUOTE_AMOUNT);
        if (value == null) {
            return null;
        }
        if (value.signum() < 0) {
            throw InquiryErrorCode.FORM_INVALID.of(InquiryConstants.LABEL_QUOTE_AMOUNT + "不能为负数");
        }
        return OaMoneyUtils.cents(value);
    }

    private static BigDecimal parseMoney(Object raw, String label) {
        if (raw == null) {
            return null;
        }
        String text = OaTexts.trim(raw.toString());
        if (text.isEmpty()) {
            return null;
        }
        BigDecimal value = OaTexts.num(raw);
        if (value == null) {
            throw InquiryErrorCode.FORM_INVALID.of(label + "须为数字");
        }
        return value;
    }

    private static List<InquiryConditionView> conditions(List<InquirySaveRequest.Condition> items) {
        List<InquiryConditionView> out = new ArrayList<>();
        if (items != null) {
            for (InquirySaveRequest.Condition item : items) {
                addCondition(out, item);
            }
        }
        if (out.size() > InquiryConstants.CONDITION_MAX) {
            throw InquiryErrorCode.FORM_INVALID.of("计价条件最多 " + InquiryConstants.CONDITION_MAX + " 条");
        }
        return out;
    }

    private static void addCondition(List<InquiryConditionView> out, InquirySaveRequest.Condition item) {
        if (item == null) {
            return;
        }
        String name = OaTexts.trim(item.name());
        String value = OaTexts.trim(item.value());
        if (name.isEmpty() && value.isEmpty()) {
            return;
        }
        if (name.isEmpty()) {
            throw InquiryErrorCode.FORM_INVALID.of("计价条件名称不能为空");
        }
        checkLength(name, "计价条件名称", InquiryConstants.CONDITION_NAME_MAX);
        checkLength(value, "计价条件内容", InquiryConstants.CONDITION_VALUE_MAX);
        out.add(new InquiryConditionView(name, value));
    }

    private static List<InquiryAttachView> attachments(List<InquirySaveRequest.Attach> items) {
        List<InquiryAttachView> out = new ArrayList<>();
        if (items != null) {
            if (items.size() > InquiryConstants.ATTACH_MAX) {
                throw InquiryErrorCode.FORM_INVALID.of("凭证附件最多 " + InquiryConstants.ATTACH_MAX + " 个");
            }
            for (InquirySaveRequest.Attach item : items) {
                addAttachment(out, item);
            }
        }
        return out;
    }

    private static void addAttachment(List<InquiryAttachView> out, InquirySaveRequest.Attach item) {
        if (item == null) {
            return;
        }
        String path = OaTexts.trim(item.path());
        if (!OaTexts.hasText(path)) {
            throw InquiryErrorCode.FORM_INVALID.of("凭证附件缺少文件路径");
        }
        out.add(new InquiryAttachView(OaTexts.trim(item.id()), OaTexts.trim(item.name()),
                item.size(), OaTexts.trim(item.type()), path));
    }

    private static long parseId(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw InquiryErrorCode.NOT_FOUND.of();
        }
    }
}
