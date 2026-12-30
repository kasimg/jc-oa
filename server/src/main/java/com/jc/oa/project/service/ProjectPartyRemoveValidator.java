package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjPricingEntity;
import java.util.List;
import org.springframework.stereotype.Component;

/** 项目移除供应商挂载校验 (ADR-0014): 原因必填 + 该项目确已挂载该供应商。 */
@Component
public class ProjectPartyRemoveValidator {

    /** 原因去空白返回; 空白拒 PRJ-0081 */
    public String requireReason(String raw) {
        String reason = OaTexts.trim(raw);
        if (!OaTexts.hasText(reason)) {
            throw ProjectErrorCode.PARTY_REMOVE_REASON_REQUIRED.of();
        }
        return reason;
    }

    /** 供应商在本项目无挂载行 → PRJ-0025 */
    public void requireMounted(List<PrjPricingEntity> rows) {
        if (rows.isEmpty()) {
            throw ProjectErrorCode.SUP_NOT_IN_PROJECT.of();
        }
    }
}
