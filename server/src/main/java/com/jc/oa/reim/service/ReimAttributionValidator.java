package com.jc.oa.reim.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.reim.ReimErrorCode;
import com.jc.oa.reim.entity.ReimbursementEntity;
import com.jc.oa.reim.mapper.ReimMapper;
import com.jc.oa.reim.mapping.ReimMapping;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 报销费用归属月规则闸 (ticket 02): 归属月格式 (yyyy-MM)、发生日期折值、缺省按发生月份兜底、
 * 改归属月行定位。回写 handler 与财务改月服务共用同一口径。
 */
@Component
@RequiredArgsConstructor
public class ReimAttributionValidator {

    private final ReimMapper reimMapper;

    /** 按单号定位报销行 (空/查无 → REIM-0001) */
    public ReimbursementEntity requireByCode(String id) {
        String code = OaTexts.trim(id);
        ReimbursementEntity row = OaTexts.hasText(code)
                ? reimMapper.selectOne(Wrappers.<ReimbursementEntity>lambdaQuery()
                        .eq(ReimbursementEntity::getCode, code).last(OaConstants.SQL_LIMIT_ONE))
                : null;
        return ReimErrorCode.NOT_FOUND.require(row);
    }

    /** 归属月必填且须为 yyyy-MM (合法月份 01~12), 非法 → REIM-0004 */
    public String requireMonth(String raw) {
        String value = OaTexts.trim(raw);
        if (!ReimMapping.validMonth(value)) {
            throw ReimErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    /** 发生日期: 未填 → null; 填了须为合法 yyyy-MM-dd, 否则 REIM-0004 */
    public LocalDate optionalOccurredOn(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        return ReimErrorCode.FORM_INVALID.require(OaTime.parseDate(raw));
    }

    /** 归属月缺省: 显式填写优先, 否则取发生月份, 发生日期也缺时兜当月 */
    public String resolveInherited(String explicit, LocalDate occurredOn) {
        if (OaTexts.hasText(explicit)) {
            return requireMonth(explicit);
        }
        return ReimMapping.monthOf(occurredOn != null ? occurredOn : OaTime.today());
    }
}
