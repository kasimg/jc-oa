package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * customers 读端点 (GET /api/customers) 行 View —— 列表行包 (B2 样板批, §七 Q-6 行/详情拆分):
 * 只装「页面消费面 ∪ 编辑整单覆盖面」—— 列表列 (code/name/short/industry/invoices 条数/status)
 * + 详情页渲染 (note/invoices/bizOwners) + 看板 (createdAt) + 跨域拼显示 (id/code/name/short)
 * + 编辑抽屉整单覆盖吃的键 (缺键=保存即清库, 故 note/invoices 不可砍)。
 *
 * <p>砍掉的 2 键 (相对详情 View {@link CustomerView}): contact/phone —— 0924-01 起离开表单与
 * 详情页, 全站零渲染消费 (存量值只在库里), 列表包不再下发。原另砍 projects/ar 两派生键 (前端零消费,
 * 列表「关联项目/累计应收」从 PROJECTS/RECEIVABLES 现算), 2026-11-07 Q13 起详情 View 同删、聚合 SQL 退役。
 * 同名同模块字段 (name/short) 必须与 {@link CustomerView} 同挂 @Masked(MASK): 登记簿确实只有
 * 一份, 但 MASK 是「装换装器」而非「删键」——{@code MaskingSerializerModifier} 只对带 @Masked 的
 * 属性装 {@code MaskingValueSerializer}, 本类不挂 = HIDE 判定仍生效而 MASK 被静默跳过
 * (§7 机制 2 的 filter 只管 HIDE; 2026-10-31 权限验收逮到的列表端点出真名即此缝)。</p>
 *
 * <p>@JsonFilter 必挂: fieldAcl 序列化 filter 按类级 @PolicyKey 定读键, 不挂 = 行不过闸。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.CUSTOMERS})
public record CustomerRowView(
        String id,
        String code,
        @Masked(value = Masked.Mode.MASK, category = FieldAclCategoryConstants.IDENTITY) String name,
        @Masked(value = Masked.Mode.MASK, category = FieldAclCategoryConstants.IDENTITY)
        @JsonProperty("short") String shortName,
        String industry,
        List<String> bizOwners,
        String bizOwner,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.CONTACT)
        List<CustomerContactView> contacts,
        String status,
        String note,
        String createdAt,
        List<CustomerInvoiceView> invoices,
        boolean deletePending) {

    /** 详情行 → 列表行 (端点包映射, 查询仍与聚合同源 {@code CustomerQueryService#rows()}) */
    public static CustomerRowView of(CustomerView v) {
        return new CustomerRowView(v.id(), v.code(), v.name(), v.shortName(), v.industry(),
                v.bizOwners(), v.bizOwner(), v.contacts(), v.status(), v.note(), v.createdAt(),
                v.invoices(), v.deletePending());
    }

    /** 行集映射 ({@code CustomerQueryService#listRows()} 的本体) */
    public static List<CustomerRowView> ofAll(List<CustomerView> rows) {
        return rows.stream().map(CustomerRowView::of).toList();
    }
}
