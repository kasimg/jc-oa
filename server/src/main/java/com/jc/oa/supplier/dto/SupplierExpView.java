package com.jc.oa.supplier.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/** 供应商业绩出参 ({name,intro,party,scale,amount,unit}, sort_no ASC; amount_wan → amount number)。
 *  原始资料以万元登记: unit 明确标注 "万元"; 参与交易计算前按 {@code OaMoneyUtils.wanToYuan} 换算为元。 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.SUPPLIERS})
public record SupplierExpView(String name, String intro, String party, String scale,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount,
        String unit) {
}
