package com.jc.oa.supplier.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowIdView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 供应商聚合行出参 (契约 §1 逐键, 组件序 = 老 LinkedHashMap put 序): 29 标量 + 尾部段;
 * 三金额键挂 HIDE (fieldAcl[suppliers] 金额类, 行内实有 capital/lastRevenue/revShare),
 * 嵌套 exp[].amount 由 SupplierExpView 自标; 证件四格 (legal/regAddr/usci/legalIdNo)
 * 2026-11-07 从严刀 D3②c 挂 HIDE 登记默认, 商务/财务/管理员/供应商本人由基线行 V225 放行
 * (统一社会信用代码/法人姓名/法人证件号/注册地址只给商务与财务加管理员明文);
 * sections 尾段 @JsonUnwrapped 摊平 = 老链 40 键平铺形状。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.SUPPLIERS})
public record SupplierRowView(String id, String name, String status, String type, String cat,
        boolean overseas,
        // 证件四格 (2026-11-07 从严刀 D3②c): 登记默认 HIDE, 商务/财务/管理员/供应商本人由基线行放行 (V225)
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY) String legal,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.CONTACT) String regAddr,
        String addrDetail,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object capital, String foundedAt, String firstCoop,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object lastRevenue,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object revShare, int people,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY) String usci, String licenseExp,
        boolean special, String taxRate, boolean agreement, String credit, String agreementNo,
        String agreementSignedOn,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY) String legalIdNo,
        String legalIdExp, String idType, String idNo, String idExp, String creditExp,
        @JsonUnwrapped SupplierSections sections,
        /** 删除审批在途 (V327 主数据删除; 前端锁按钮/显「删除审核中」) */
        boolean deletePending) implements RowIdView {

    /** self 白名单行归属谓词读 id (FA2 面 1: 行直出记录形, 谓词不再吃 Map) */
    @Override
    public Object rowId() {
        return id;
    }
}
