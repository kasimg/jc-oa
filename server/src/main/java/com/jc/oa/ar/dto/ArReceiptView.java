package com.jc.oa.ar.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 客户回款到账记录行 (GET /api/receipts, reconcile ticket 05):
 * 实际到账日与实际到账月 (归集口径)、应收单号、客户/项目快照、到账金额、批次与操作时间。
 * 脱敏三件套: amount HIDE 登记 (money 基线由 V358 补 VISIBLE); customerShort 为显示格。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ArConstants.KEY_RECEIPTS)
public record ArReceiptView(String id, String receivableId, String customer,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort,
        String proj,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String amount,
        String receivedOn, String receivedMonth, String batchId, String operatorName,
        String operatedAt) implements RowProjView {

    @Override
    public Object rowProj() {
        return proj;
    }
}
