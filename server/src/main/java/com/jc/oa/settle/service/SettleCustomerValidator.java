package com.jc.oa.settle.service;

import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleCustomerSaveRequest;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 客户结算规则闸 (红线总纲 I 节 24: 多行业务规则外置 Validator): 项目定位/月份格式/未来月/
 * 提交行值域与客户计价行归属 (未知/非法行 id → STL-0005; 负数量 → STL-0023; 负 AR → STL-0005)。
 */
@Component
@RequiredArgsConstructor
public class SettleCustomerValidator {

    private final SettleProjectRefMapper projectMapper;

    /** 项目定位: 空/查无 → STL-0005 */
    public SettleProjectRefMapper.CustomerProjRef requireProject(String code) {
        String raw = OaTexts.trim(code);
        if (!OaTexts.hasText(raw)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return SettleErrorCode.FORM_INVALID.require(projectMapper.customerProjectByCode(raw));
    }

    /** 客户待删审批期锁: 该客户存在审批中删除申请 → STL-0070 */
    public void requireCustomerNotDeleting(Long customerId) {
        if (customerId == null) {
            return;
        }
        boolean pending = projectMapper.pendingMasterDelete(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_CUSTOMER, String.valueOf(customerId)));
        if (pending) {
            throw SettleErrorCode.CUSTOMER_DELETE_PENDING.of();
        }
    }

    /** 项目待删审批期锁: 该项目存在审批中删除申请 → STL-0072 */
    public void requireProjectNotDeleting(Long projectId) {
        if (projectId == null) {
            return;
        }
        boolean pending = projectMapper.pendingMasterDelete(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_PROJECT, String.valueOf(projectId)));
        if (pending) {
            throw SettleErrorCode.PROJECT_DELETE_PENDING.of();
        }
    }

    /** 月份格式 (YYYY-MM; 非法 STL-0005), 返回去空白后的值 */
    public String requireMonth(String month) {
        String raw = OaTexts.trim(month);
        if (!raw.matches(SettleConstants.RE_CUSTOMER_MONTH)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return raw;
    }

    /** 未来月闸: 月份晚于当月 → STL-0042 */
    public void requireNotFuture(String month) {
        if (month.compareTo(OaTime.today().format(OaTime.MONTH)) > 0) {
            throw SettleErrorCode.CUSTOMER_MONTH_FUTURE.of();
        }
    }

    /**
     * 提交行归一: 校验客户计价行归属/行 id 身份与 ar/qty/coef/bonus/remark 值域.
     * 同一客户计价项可提交多条独立明细; 行 id 须属本期且不重复, 不带行 id 一律新建.
     * 停用项仅更正原记录时可补录, 新录入一律拒.
     */
    List<LineSubmit> normalizeLines(Map<String, SettleCustomerTemplateQuery.Row> rows,
            List<SettleCustomerSaveRequest.Line> inputs,
            List<SettleCustomerLineEntity> existingLines, boolean correction) {
        Map<Long, SettleCustomerLineEntity> existingById = new LinkedHashMap<>();
        for (SettleCustomerLineEntity line : SettleMapping.safe(existingLines)) {
            if (line.getId() != null) {
                existingById.put(line.getId(), line);
            }
        }
        Set<Long> usedExisting = new LinkedHashSet<>();
        List<LineSubmit> out = new ArrayList<>();
        for (SettleCustomerSaveRequest.Line input : SettleMapping.safe(inputs)) {
            if (input == null) {
                throw SettleErrorCode.FORM_INVALID.of();
            }
            out.add(submitOfInput(rows, input, existingById, usedExisting, correction));
        }
        return out;
    }

    private static LineSubmit submitOfInput(Map<String, SettleCustomerTemplateQuery.Row> rows,
            SettleCustomerSaveRequest.Line input,
            Map<Long, SettleCustomerLineEntity> existingById, Set<Long> usedExisting,
            boolean correction) {
        String inputOrigin = originKey(input);
        SettleCustomerLineEntity existing;
        SettleCustomerTemplateQuery.Row row;
        if (input.id() != null) {
            existing = existingById.get(input.id());
            SettleErrorCode.FORM_INVALID.require(existing);
            requireTrue(usedExisting.add(input.id()));
            row = matchedRow(rows, existing, inputOrigin);
        } else {
            requireTrue(OaTexts.hasText(inputOrigin));
            row = rows.get(inputOrigin);
            SettleErrorCode.FORM_INVALID.require(row);
            if (!correction) {
                requireTrue(!row.disabled());
            }
            existing = null;
        }
        return buildSubmit(input, existing, row);
    }

    /** 带行 id 提交: 给了定位键须与原行所属计价项一致; 未给定位键按原行归属找模板 */
    private static SettleCustomerTemplateQuery.Row matchedRow(
            Map<String, SettleCustomerTemplateQuery.Row> rows,
            SettleCustomerLineEntity existing, String inputOrigin) {
        String existingCanonical = SettleCustomerStoredLineSupport.canonicalOf(existing, rows);
        if (OaTexts.hasText(inputOrigin)) {
            SettleCustomerTemplateQuery.Row row = rows.get(inputOrigin);
            String inputCanonical = row == null ? inputOrigin
                    : SettleCustomerTemplateQuery.keyOf(row);
            requireTrue(inputCanonical.equals(existingCanonical));
            return row;
        }
        return rows.get(existingCanonical);
    }

    private static void requireTrue(boolean condition) {
        if (!condition) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    private static LineSubmit buildSubmit(SettleCustomerSaveRequest.Line input,
            SettleCustomerLineEntity existing, SettleCustomerTemplateQuery.Row row) {
        String dataType = row != null ? row.dataType()
                : existing == null ? null : existing.getDataType();
        BigDecimal ar = arOf(input, existing, row);
        BigDecimal qty = qtyOf(input, dataType);
        Integer coef = coefOf(optionalNum(input.coef()), dataType);
        BigDecimal bonus = bonusOf(optionalNum(input.bonus()));
        return new LineSubmit(existing == null ? null : existing.getId(), existing, row,
                ar, qty, coef, bonus, OaTexts.blankToNull(input.remark()));
    }

    /** 定位键: customerPricingId 优先; 缺省用 pricingKey; 两者都无 → 空串 */
    private static String originKey(SettleCustomerSaveRequest.Line input) {
        String idKey = OaTexts.trim(OaTexts.text(input.customerPricingId()));
        if (OaTexts.hasText(idKey)) {
            return idKey;
        }
        return OaTexts.trim(OaTexts.text(input.pricingKey()));
    }

    /** ar: 显式提交优先 (负拒); 缺省保留原行实际单价, 新建回落配置 AR */
    private static BigDecimal arOf(SettleCustomerSaveRequest.Line input,
            SettleCustomerLineEntity existing, SettleCustomerTemplateQuery.Row row) {
        BigDecimal ar = optionalNum(input.ar());
        if (ar != null) {
            if (ar.signum() < 0) {
                throw SettleErrorCode.FORM_INVALID.of();
            }
            return ar;
        }
        if (existing != null && existing.getArPrice() != null) {
            return existing.getArPrice();
        }
        return row == null ? null : row.arPrice();
    }

    private static BigDecimal qtyOf(SettleCustomerSaveRequest.Line input, String dataType) {
        BigDecimal qty = optionalNum(input.qty());
        if (qty != null && qty.signum() < 0) {
            throw SettleErrorCode.LINE_QTY_NEGATIVE.of(OaTexts.text(dataType));
        }
        return qty == null ? BigDecimal.ZERO : qty;
    }

    private static final BigDecimal MAX_MONEY = new BigDecimal("99999999999999.99");

    private static BigDecimal bonusOf(BigDecimal input) {
        BigDecimal bonus = input == null ? BigDecimal.ZERO : OaTexts.nvl(input);
        requireMoneyRange(com.jc.oa.common.base.OaMoneyUtils.cents(bonus));
        return bonus;
    }

    /** 明细模式最终合计闸: 整单最终合计不得小于 0 且不超库列 NUMERIC(16,2) 上限 */
    public BigDecimal requireFinalTotal(BigDecimal total) {
        BigDecimal cents = com.jc.oa.common.base.OaMoneyUtils.cents(total);
        requireMoneyRange(cents);
        if (cents.signum() < 0) {
            throw SettleErrorCode.CUSTOMER_FINAL_NEGATIVE.of();
        }
        return cents;
    }

    static void requireMoneyRange(BigDecimal cents) {
        if (cents.abs().compareTo(MAX_MONEY) > 0) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
    }

    /** 系数: 缺省 100; 仅收 0~100 整数 (越界/小数 → STL-0011) */
    private static Integer coefOf(BigDecimal input, String dataType) {
        if (input == null) {
            return 100;
        }
        if (input.signum() < 0 || input.compareTo(BigDecimal.valueOf(100)) > 0
                || input.stripTrailingZeros().scale() > 0) {
            throw SettleErrorCode.COEF_RANGE.of(OaTexts.text(dataType));
        }
        return input.intValueExact();
    }

    private static BigDecimal optionalNum(Object raw) {
        if (!OaTexts.hasText(OaTexts.text(raw))) {
            return null;
        }
        BigDecimal value = SettleMapping.num(raw);
        if (value == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    /** 归一后的提交行 (带 id 命中原行; 无 id 新建; row 可空 = 原行已不在当前模板; qty 恒非负) */
    public record LineSubmit(Long id, SettleCustomerLineEntity existing,
            SettleCustomerTemplateQuery.Row row, BigDecimal ar,
            BigDecimal qty, Integer coef, BigDecimal bonus, String remark) {
    }
}
