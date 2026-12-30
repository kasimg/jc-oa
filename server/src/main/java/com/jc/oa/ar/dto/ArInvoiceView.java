package com.jc.oa.ar.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * invoices 行出参 (契约 §1 逐键 + ticket 04 票面/关联/来源字段; 进项 customer=S-供应商编号)。
 * 脱敏三件套: fieldAcl 金额键 (amount/tax + 不含税/税额/关联金额/关联明细/原始凭证/收款金额/收款差异)
 * HIDE 登记, money 基线由 V357 补 VISIBLE; customerShort 为 Q-C 显示格。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ArConstants.KEY_INVOICES)
public record ArInvoiceView(String no, String dir, String pay,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String tax, String date, String proj, String type, String deduct,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount, String customer,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort,
        String id, String buyerName, String buyerTaxId, String sellerName, String sellerTaxId,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String amountExcl,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String taxAmount,
        String linkStatus,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String linkedAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) List<ArInvoiceLinkView> links,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) ArInvoiceSourceView source,
        String receivableId, String receivableState, String receivedOn,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String receivableAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) String receiptDiff,
        int version) implements RowProjView {

    /** ③④ mine 行裁 proj 读值 (FA2 面 2: 行直出记录形, 谓词不再吃 Map) */
    @Override
    public Object rowProj() {
        return proj;
    }
}
