package com.jc.oa.project.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 平铺计价行出参 (V306/V346): {id/customerPricingId, customerStageId, type, unit, queue, ar, est, people,
 * remark, stages:[{stage, details:[...]}]}。
 * 客户计价行保留承接报价与预估量/人数 (每行计一次); 执行环节下挂多条执行计价明细。
 * stages 上保留首条明细的 comboId/ap/baseDone/doneManual/done 兼容字段; 新读方直读 details。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.PROJECTS})
public record ProjectPricingRowView(String id, String customerPricingId, String customerStageId,
        String customerStageName, String type, String unit, String queue,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object ar,
        Object est, int people, String remark, List<ProjectPricingStageView> stages,
        boolean keyLocked, List<String> keyLockReasons,
        boolean deleteLocked, List<String> deleteLockReasons,
        boolean disabled, boolean available) {
}
