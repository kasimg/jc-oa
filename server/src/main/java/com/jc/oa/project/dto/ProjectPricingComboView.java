package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.Map;

/**
 * 二级组合行出参 (V297): {id, vals, est, ap, baseDone, doneManual, done, sortNo, remark, queue}。
 * vals = 因子取值 {factorCode: value}; ap = 执行价 (null = 价未定);
 * done = base_done + done_manual (与日报解耦)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectPricingComboView(String id, Map<String, String> vals, Object est,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ap,
        Object baseDone, Object doneManual, Object done, Integer sortNo, String remark, String queue) {
}
