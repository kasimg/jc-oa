package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLineEntity;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementLineMapper;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.MountedDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地内部结算业务规则校验器（红线 I-24: 规则全部外置出 Service）。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingInternalSettleValidator {

    private static final Pattern YM_PATTERN = Pattern.compile("^\\d{4}-\\d{2}$");
    private static final BigDecimal MAX_BONUS = new BigDecimal("9999999999999.99");

    private final BaseOperatingTaskRefMapper taskRefMapper;
    private final BaseOperatingBaseRefMapper baseRefMapper;
    private final BaseOperatingInternalSettleRefMapper settleRefMapper;
    private final BaseInternalSettlementMapper settlementMapper;
    private final BaseInternalSettlementLineMapper lineMapper;

    public ProjectRow requireProjectByCode(String projectCode) {
        String code = OaTexts.trim(projectCode);
        if (!OaTexts.hasText(code)) {
            throw BaseOperatingErrorCode.TASK_PROJECT_NOT_FOUND.of();
        }
        return BaseOperatingErrorCode.TASK_PROJECT_NOT_FOUND
                .require(taskRefMapper.findProjectByCode(code));
    }

    public ProjectRow requireProjectById(long projectId) {
        return BaseOperatingErrorCode.TASK_PROJECT_NOT_FOUND
                .require(taskRefMapper.findProjectById(projectId));
    }

    public BaseRow requireOperatingBase(long baseId) {
        BaseRow base = baseRefMapper.findBaseById(baseId);
        if (base == null || base.status() != 1 || !base.operatingEnabled()) {
            throw BaseOperatingErrorCode.BASE_NOT_ENABLED.of();
        }
        return base;
    }

    public YearMonth parseMonth(String rawMonth) {
        String trimmed = OaTexts.trim(rawMonth);
        if (!YM_PATTERN.matcher(trimmed).matches()) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_MONTH_INVALID.of();
        }
        YearMonth ym;
        try {
            ym = YearMonth.parse(trimmed);
        } catch (RuntimeException ex) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_MONTH_INVALID.of();
        }
        if (ym.isAfter(YearMonth.from(OaTime.today()))) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_MONTH_FUTURE.of();
        }
        return ym;
    }

    public YearMonth parseMonthOrCurrent(String rawMonth) {
        if (!OaTexts.hasText(rawMonth)) {
            return YearMonth.from(OaTime.today());
        }
        String trimmed = OaTexts.trim(rawMonth);
        if (!YM_PATTERN.matcher(trimmed).matches()) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_MONTH_INVALID.of();
        }
        try {
            return YearMonth.parse(trimmed);
        } catch (RuntimeException ex) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_MONTH_INVALID.of();
        }
    }

    public MountedDetailRow requireMountedDetail(long projectId, long baseId, long detailId) {
        MountedDetailRow row = settleRefMapper.findMountedDetail(projectId, baseId, detailId);
        if (row == null) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_DETAIL_NOT_MOUNTED.of();
        }
        return row;
    }

    public void validateLineNumbers(BigDecimal approvedQty, BigDecimal unitPrice,
            Integer coef, BigDecimal bonus) {
        checkQtyAndPrice(approvedQty, unitPrice);
        checkCoefAndBonus(coef, bonus);
    }

    private static void checkQtyAndPrice(BigDecimal approvedQty, BigDecimal unitPrice) {
        if (approvedQty == null || approvedQty.signum() < 0) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_QTY_INVALID.of();
        }
        if (unitPrice == null || unitPrice.signum() < 0) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_PRICE_INVALID.of();
        }
    }

    private static void checkCoefAndBonus(Integer coef, BigDecimal bonus) {
        if (coef != null && (coef < 0 || coef > 100)) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_COEF_INVALID.of();
        }
        if (bonus != null && OaMoneyUtils.cents(bonus).abs().compareTo(MAX_BONUS) > 0) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_BONUS_INVALID.of();
        }
    }

    public String requireReason(String rawReason) {
        String trimmed = OaTexts.trim(rawReason);
        if (!OaTexts.hasText(trimmed)) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_REASON_REQUIRED.of();
        }
        return trimmed;
    }

    public BaseInternalSettlementLineEntity requireActiveLine(long lineId) {
        BaseInternalSettlementLineEntity line = lineMapper.selectById(lineId);
        if (line == null || Boolean.TRUE.equals(line.getDeleted())) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_LINE_NOT_FOUND.of();
        }
        return line;
    }

    public BaseInternalSettlementEntity requireSettlementById(long settlementId) {
        BaseInternalSettlementEntity entity = settlementMapper.selectById(settlementId);
        if (entity == null || Boolean.TRUE.equals(entity.getDeleted())) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_NOT_FOUND.of();
        }
        return entity;
    }

    public BaseInternalSettlementEntity requireSettlementForUpdate(long settlementId) {
        BaseInternalSettlementEntity entity = settlementMapper.selectByIdForUpdate(settlementId);
        if (entity == null || Boolean.TRUE.equals(entity.getDeleted())) {
            throw BaseOperatingErrorCode.INTERNAL_SETTLE_NOT_FOUND.of();
        }
        return entity;
    }
}
