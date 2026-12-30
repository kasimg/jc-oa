package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/** 供应商侧条目行出参 (契约 §1 全键: done 读组合行 done = base_done + done_manual, 与日报解耦; comboId = 组合行 id)。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectItemView(String type, String unit, String stage,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ap,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ar,
        Object done, Object baseDone, int people, List<ProjectRangeView> ranges,
        List<Object> qtyLogs, List<Object> priceLogs, List<Object> rangeLogs, String comboId,
        boolean unmountLocked, List<String> unmountLockReasons) {
}
