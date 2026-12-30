package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 一级明细出参 (V297 执行环节行): {id, stage, templateId, templateName, sortNo, done, combos[]}。
 * 纯汇总头: done = Σ combos done (只读 rollup, 禁一级独立写量)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectPricingTierView(String id, String stage, String templateId, String templateName,
        Integer sortNo, Object done, List<ProjectPricingComboView> combos) {
}
