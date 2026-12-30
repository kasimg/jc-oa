package com.jc.oa.baseoperating.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseExpenseAttachmentInput;
import com.jc.oa.baseoperating.dto.BaseExpenseCategoryView;
import com.jc.oa.baseoperating.dto.BaseExpenseDetailView;
import com.jc.oa.baseoperating.dto.BaseExpenseLogView;
import com.jc.oa.baseoperating.dto.BaseExpensePaymentView;
import com.jc.oa.baseoperating.dto.BaseExpenseRowView;
import com.jc.oa.baseoperating.entity.BaseExpenseLogEntity;
import com.jc.oa.baseoperating.entity.BaseExpensePaymentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpenseCategoryMapper.CategoryRow;
import com.jc.oa.baseoperating.mapper.BaseExpensePaymentMapper.PaymentAggRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpensePaymentMapping.PaymentMetrics;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单基地支出映射单源（纯函数 entity→view / ext 解析 / JSONB 序列化，金额均走 OaMoneyUtils）。
 */
public final class BaseOperatingExpenseMapping {

    private BaseOperatingExpenseMapping() {
    }

    /** 2140 基地支出申请表 ext.ctrls 解析结果 */
    public record ApprovalExtFold(
            Long baseId,
            String baseName,
            String categoryName,
            String occurredOnRaw,
            String attributionMonthRaw,
            String reason,
            String payerEntity,
            String payeeName,
            String payeeBank,
            String payeeAccount,
            String expectedPayDateRaw) {
    }

    public static BaseExpenseCategoryView categoryView(CategoryRow row, boolean referenced) {
        return new BaseExpenseCategoryView(
                row.id(),
                OaTexts.text(row.name()),
                row.sortNum(),
                !Boolean.FALSE.equals(row.enabled()),
                Boolean.TRUE.equals(row.preset()),
                referenced);
    }

    public static BaseExpenseRowView rowView(BaseOperatingExpenseEntity e, PaymentAggRow agg) {
        boolean needPay = Boolean.TRUE.equals(e.getNeedPayment());
        PaymentMetrics m = BaseOperatingExpensePaymentMapping.metricsOf(e, agg);
        return new BaseExpenseRowView(
                e.getId(), OaTexts.text(e.getCode()), e.getBaseId(), OaTexts.text(e.getBaseName()),
                e.getCategoryId(), OaTexts.text(e.getCategoryName()), needPay, needPay ? "需付款" : "仅备案",
                OaMoneyUtils.cents(e.getAmount()), dateStr(e.getOccurredOn()), OaTexts.text(e.getAttributionMonth()),
                OaTexts.text(e.getReason()), parseAttachments(e.getAttachments()), e.getApprovalFormId(),
                OaTexts.text(e.getPayerEntity()), OaTexts.text(e.getPayeeName()),
                OaTexts.text(e.getPayeeBank()), OaTexts.text(e.getPayeeAccount()),
                dateStr(e.getExpectedPayDate()), OaTexts.text(e.getApplicantName()),
                dateTimeStr(e.getApprovedAt()), OaTexts.text(e.getOperatorName()), dateTimeStr(e.getRecordedAt()),
                Boolean.TRUE.equals(e.getVoided()), OaTexts.text(e.getVoidReason()),
                OaTexts.text(e.getVoidedByName()), dateTimeStr(e.getVoidedAt()),
                Boolean.TRUE.equals(e.getFollowUpStopped()), OaTexts.text(e.getFollowUpNote()),
                dateTimeStr(e.getFollowUpAt()), m.netPaid(), m.diffAmount(),
                m.paymentCount(), m.paymentStatus(), m.inTodo());
    }

    public static BaseExpenseDetailView detailView(
            BaseOperatingExpenseEntity e,
            List<BaseExpensePaymentEntity> payments,
            List<BaseExpenseLogEntity> logs) {
        BigDecimal netPaid = BaseOperatingExpensePaymentMapping.sumPayments(payments);
        BaseExpenseRowView r = rowView(e, new PaymentAggRow(e.getId(), payments.size(), netPaid));
        List<BaseExpensePaymentView> paymentViews = payments.stream()
                .map(BaseOperatingExpensePaymentMapping::toPaymentView)
                .toList();
        List<BaseExpenseLogView> logViews = logs.stream()
                .map(BaseOperatingExpenseMapping::toLogView)
                .toList();
        return new BaseExpenseDetailView(
                r.id(), r.code(), r.baseId(), r.baseName(), r.categoryId(), r.categoryName(),
                r.needPayment(), r.modeText(), r.amount(), r.occurredOn(), r.attributionMonth(),
                r.reason(), r.attachments(), r.approvalFormId(), r.payerEntity(), r.payeeName(),
                r.payeeBank(), r.payeeAccount(), r.expectedPayDate(), r.applicantName(),
                r.approvedAt(), r.operatorName(), r.recordedAt(), r.voided(), r.voidReason(),
                r.voidedByName(), r.voidedAt(), r.followUpStopped(), r.followUpNote(), r.followUpAt(),
                r.netPaid(), r.diffAmount(), r.paymentCount(), r.paymentStatus(), r.inTodo(),
                r.needPayment(), paymentViews, logViews);
    }

    private static BaseExpenseLogView toLogView(BaseExpenseLogEntity l) {
        return new BaseExpenseLogView(
                l.getId(),
                OaTexts.text(l.getAction()),
                actionText(l.getAction()),
                OaTexts.text(l.getOperatorName()),
                OaTexts.text(l.getReason()),
                dateTimeStr(l.getCreatedAt()),
                OaTexts.text(l.getBeforeJson()),
                OaTexts.text(l.getAfterJson()));
    }

    public static String actionText(String action) {
        return switch (OaTexts.text(action)) {
            case BaseOperatingConstants.EXPENSE_ACTION_CREATE -> "新增备案";
            case BaseOperatingConstants.EXPENSE_ACTION_UPDATE -> "修改备案";
            case BaseOperatingConstants.EXPENSE_ACTION_VOID -> "软作废";
            case BaseOperatingConstants.EXPENSE_ACTION_APPROVE -> "审批终审入账";
            case BaseOperatingConstants.EXPENSE_ACTION_PAYMENT -> "登记收付流水";
            case BaseOperatingConstants.EXPENSE_ACTION_STOP_FOLLOW -> "停止跟进";
            case BaseOperatingConstants.EXPENSE_ACTION_RESUME_FOLLOW -> "恢复跟进";
            default -> OaTexts.text(action);
        };
    }

    public static boolean validMonth(String value) {
        return value != null && value.matches("[0-9]{4}-(0[1-9]|1[0-2])");
    }

    public static String monthOf(LocalDate date) {
        return date == null ? EMPTY : OaTime.MONTH.format(date);
    }

    public static String dateStr(LocalDate value) {
        return value == null ? EMPTY : value.toString();
    }

    public static String dateTimeStr(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }

    public static String attachmentsJson(List<BaseExpenseAttachmentInput> list) {
        if (list == null || list.isEmpty()) {
            return "[]";
        }
        List<Map<String, Object>> normalized = new ArrayList<>(list.size());
        for (BaseExpenseAttachmentInput item : list) {
            if (item == null || !OaTexts.hasText(item.name())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put(BaseOperatingConstants.FILE_ID, OaTexts.text(item.id()));
            m.put(BaseOperatingConstants.FILE_NAME, OaTexts.trim(item.name()));
            m.put(BaseOperatingConstants.FILE_SIZE, item.size() == null ? 0L : item.size());
            m.put(BaseOperatingConstants.FILE_TYPE, OaTexts.text(item.type()));
            if (OaTexts.hasText(item.path())) {
                m.put(BaseOperatingConstants.FILE_PATH, OaTexts.trim(item.path()));
            }
            normalized.add(m);
        }
        return OaJsonb.write(normalized);
    }

    public static List<BaseExpenseAttachmentInput> parseAttachments(String json) {
        if (!OaTexts.hasText(json)) {
            return List.of();
        }
        List<Object> raw = OaJsonb.readAnyList(json);
        List<BaseExpenseAttachmentInput> out = new ArrayList<>(raw.size());
        for (Object obj : raw) {
            if (obj instanceof Map<?, ?> m) {
                Object sizeObj = m.get(BaseOperatingConstants.FILE_SIZE);
                Long size = sizeObj instanceof Number n ? n.longValue() : OaTexts.longOr(OaTexts.text(sizeObj), 0L);
                out.add(new BaseExpenseAttachmentInput(
                        OaTexts.text(m.get(BaseOperatingConstants.FILE_ID)),
                        OaTexts.text(m.get(BaseOperatingConstants.FILE_NAME)),
                        size,
                        OaTexts.text(m.get(BaseOperatingConstants.FILE_TYPE)),
                        m.get(BaseOperatingConstants.FILE_PATH) == null ? null
                                : OaTexts.text(m.get(BaseOperatingConstants.FILE_PATH))));
            }
        }
        return out;
    }

    public static String snapshotJson(BaseOperatingExpenseEntity e) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("baseId", e.getBaseId());
        snap.put("categoryId", e.getCategoryId());
        snap.put("categoryName", OaTexts.text(e.getCategoryName()));
        snap.put("amount", OaMoneyUtils.moneyText(e.getAmount()));
        snap.put("occurredOn", dateStr(e.getOccurredOn()));
        snap.put("attributionMonth", OaTexts.text(e.getAttributionMonth()));
        snap.put("reason", OaTexts.text(e.getReason()));
        snap.put("voided", Boolean.TRUE.equals(e.getVoided()));
        return OaJsonb.write(snap);
    }

    /** 解析 2140 审批表单 ext.ctrls 快照 */
    public static ApprovalExtFold foldApprovalExt(String ext, String fallbackReason) {
        Map<String, String> values = extractCtrlValues(ext);
        Map<String, Object> baseMap = parseBaseMap(values.get(BaseOperatingConstants.CTRL_KEY_BASE));
        Long baseId = parseBaseId(baseMap);
        String baseName = parseBaseName(baseMap);
        String reason = values.getOrDefault(BaseOperatingConstants.CTRL_KEY_REASON, EMPTY);
        if (!OaTexts.hasText(reason)) {
            reason = OaTexts.text(OaTexts.trim(fallbackReason));
        }
        return new ApprovalExtFold(
                baseId, baseName,
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_CATEGORY, EMPTY),
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_OCCURRED_ON, EMPTY),
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_ATTRIBUTION_MONTH, EMPTY),
                reason,
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_PAYER_ENTITY, EMPTY),
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_PAYEE_NAME, EMPTY),
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_PAYEE_BANK, EMPTY),
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_PAYEE_ACCOUNT, EMPTY),
                values.getOrDefault(BaseOperatingConstants.CTRL_KEY_EXPECTED_PAY_DATE, EMPTY));
    }

    private static Map<String, String> extractCtrlValues(String ext) {
        Map<String, String> values = new LinkedHashMap<>();
        if (!OaTexts.hasText(ext)) {
            return values;
        }
        Object ctrls = OaJsonb.readMap(ext).get(BaseOperatingConstants.CTRL_SNAPSHOT_KEY_CTRLS);
        if (!(ctrls instanceof List<?> list)) {
            return values;
        }
        for (Object item : list) {
            if (item instanceof Map<?, ?> row
                    && row.get(BaseOperatingConstants.CTRL_SNAPSHOT_KEY_K) instanceof String k
                    && row.get(BaseOperatingConstants.CTRL_SNAPSHOT_KEY_V) instanceof String v) {
                values.put(k, OaTexts.trim(v));
            }
        }
        return values;
    }

    private static Map<String, Object> parseBaseMap(String rawBase) {
        return OaTexts.hasText(rawBase) ? OaJsonb.readMap(rawBase) : Map.of();
    }

    private static Long parseBaseId(Map<String, Object> baseMap) {
        Object idObj = baseMap.get(BaseOperatingConstants.CTRL_ENTITY_ID);
        return idObj == null ? null : OaTexts.longOr(String.valueOf(idObj), null);
    }

    private static String parseBaseName(Map<String, Object> baseMap) {
        Object nameObj = baseMap.get(BaseOperatingConstants.CTRL_ENTITY_NAME);
        return nameObj == null ? EMPTY : OaTexts.text(nameObj);
    }
}
