package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleCustomerSaveRequest;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleCustomerMapper;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 客户结算期规则闸: 归属月/起止日期解析、项目×归属月占用校验 (新建/迁月共用, 指向原记录)、
 * 更正敏感字段原因必填。多行规则外置于此, 失败抛域码。
 */
@Component
@RequiredArgsConstructor
public class SettleCustomerPeriodValidator {

    private final SettleCustomerMapper customerMapper;
    private final SettleCustomerValidator baseValidator;

    /** 起止日期 (可空 = 存量缺日期; 仅在更正存量且未补填时允许) */
    public record DateRange(LocalDate startOn, LocalDate endOn) {
    }

    /** 归属月: 更正时可沿用原记录; 未来月 STL-0042 */
    public String resolveMonth(SettleCustomerSaveRequest req, SettleCustomerEntity existing) {
        String month = OaTexts.firstNonBlank(req.attributionMonth(), req.month());
        if (!OaTexts.hasText(month) && existing != null) {
            month = existing.getPeriod();
        }
        String normalized = baseValidator.requireMonth(month);
        baseValidator.requireNotFuture(normalized);
        return normalized;
    }

    /** 录入方式: 缺省/空沿用原记录 (新建默认明细), 非法 STL-0059 */
    public String resolveMode(SettleCustomerSaveRequest req, SettleCustomerEntity existing) {
        String normalized = OaTexts.trim(SettleCustomerPeriodMapping.normalizeMode(req.mode()));
        if (!OaTexts.hasText(normalized)) {
            return existing == null ? SettleCustomerPeriodMapping.MODE_DETAIL
                    : SettleCustomerPeriodMapping.modeOf(existing.getSettlementMode());
        }
        return normalized;
    }

    /** 含税总额: 缺省且原记录为含税总额时沿用原金额, 否则必填非负到分 (STL-0060) */
    public BigDecimal requireGrossTotal(SettleCustomerSaveRequest req, SettleCustomerEntity existing) {
        String raw = OaTexts.trim(OaTexts.text(req.grossTotal()));
        if (!OaTexts.hasText(raw) && existing != null
                && SettleCustomerPeriodMapping.isGross(existing.getSettlementMode())) {
            return OaMoneyUtils.cents(existing.getAmountTotal());
        }
        BigDecimal amount = SettleMapping.num(req.grossTotal());
        if (amount == null || amount.signum() < 0) {
            throw SettleErrorCode.CUSTOMER_GROSS_TOTAL_INVALID.of();
        }
        BigDecimal cents = OaMoneyUtils.cents(amount);
        SettleCustomerValidator.requireMoneyRange(cents);
        return cents;
    }

    /** 起止日期: 创建必填; 更正缺省沿用原记录 (存量缺日期保持空待核实) */
    public DateRange resolveDates(SettleCustomerSaveRequest req, SettleCustomerEntity existing) {
        String startRaw = OaTexts.trim(OaTexts.text(req.startOn()));
        String endRaw = OaTexts.trim(OaTexts.text(req.endOn()));
        if (startRaw.isEmpty() && endRaw.isEmpty()) {
            if (existing != null) {
                return new DateRange(existing.getStartOn(), existing.getEndOn());
            }
            throw SettleErrorCode.CUSTOMER_PERIOD_DATE_INVALID.of();
        }
        LocalDate start = OaTime.parseDate(startRaw);
        LocalDate end = OaTime.parseDate(endRaw);
        if (start == null || end == null || end.isBefore(start)) {
            throw SettleErrorCode.CUSTOMER_PERIOD_DATE_INVALID.of();
        }
        return new DateRange(start, end);
    }

    /** 更正原记录: 记录须存在且属于该项目 (否则 STL-0055) */
    public SettleCustomerEntity requireExisting(Long recordId, Long projectId) {
        if (recordId == null) {
            return null;
        }
        SettleCustomerEntity row = customerMapper.selectOne(Wrappers.<SettleCustomerEntity>lambdaQuery()
                .eq(SettleCustomerEntity::getId, recordId).last(OaConstants.SQL_FOR_UPDATE));
        if (row == null || !projectId.equals(row.getProjectId())) {
            throw SettleErrorCode.CUSTOMER_PERIOD_NOT_FOUND.of();
        }
        return row;
    }

    /** 调整归属月必需原记录 id: 缺 id/查无/跨项目 → STL-0055 */
    public SettleCustomerEntity requireExistingRecord(Long recordId, Long projectId) {
        if (recordId == null) {
            throw SettleErrorCode.CUSTOMER_PERIOD_NOT_FOUND.of();
        }
        return requireExisting(recordId, projectId);
    }

    /** 更正版本乐观校验: 更正必须带版本且与库内一致, 否则 STL-0071 (防静默覆盖) */
    public void requireVersion(Integer expected, SettleCustomerEntity existing) {
        if (existing == null) {
            return;
        }
        int actual = existing.getVersion() == null ? 1 : existing.getVersion();
        if (expected == null || !expected.equals(actual)) {
            throw SettleErrorCode.CUSTOMER_VERSION_CONFLICT.of();
        }
    }

    /** 版本 CAS 更新行数校验: 非 1 行 → STL-0071 */
    public void requireVersionUpdated(int updated) {
        if (updated != 1) {
            throw SettleErrorCode.CUSTOMER_VERSION_CONFLICT.of();
        }
    }

    /**
     * 项目×归属月占用校验 (新建/迁月共用, ticket 05): 事务级咨询锁串行化并发, 该月已有任一
     * 有效记录 (排除 currentId 自身) 即拒绝并指向原记录 id 与归属月 STL-0063.
     */
    public void lockAndRequireMonthFree(Long projectId, String month, Long currentId) {
        customerMapper.lockMonth("settle_customer_month:" + projectId + ":" + month);
        SettleCustomerEntity conflict = firstOtherHeader(projectId, month, currentId);
        if (conflict != null) {
            throw SettleErrorCode.CUSTOMER_MONTH_OCCUPIED.of(conflict.getId(),
                    OaTexts.text(conflict.getPeriod()));
        }
    }

    private SettleCustomerEntity firstOtherHeader(Long projectId, String month, Long currentId) {
        for (SettleCustomerEntity row : customerMapper.selectList(
                Wrappers.<SettleCustomerEntity>lambdaQuery()
                        .eq(SettleCustomerEntity::getProjectId, projectId)
                        .eq(SettleCustomerEntity::getPeriod, month)
                        .orderByAsc(SettleCustomerEntity::getId))) {
            if (!Objects.equals(row.getId(), currentId)) {
                return row;
            }
        }
        return null;
    }

    /** 更正金额/日期/归属月无原因拒绝 (STL-0054) */
    public void requireCorrectionReason(boolean sensitiveChanged, String reason) {
        if (sensitiveChanged && !OaTexts.hasText(OaTexts.trim(OaTexts.text(reason)))) {
            throw SettleErrorCode.CUSTOMER_CORRECT_REASON.of();
        }
    }

}
