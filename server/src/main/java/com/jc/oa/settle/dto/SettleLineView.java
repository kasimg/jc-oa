package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 结算申请明细条目出参 (金额/数量/单价以十进制字符串表达, ADR 0005; 与老 loadLines 逐键兼容)。
 *
 * <p>脱敏三件套 (FA2 面 5, 判定源恒 permission-policy.json 的 fieldAcl[settleApplies]
 * .hide=["price","bonus"], 仅嵌套明细行带金额登记键): 本键同属 moneyExempt —— 豁免语义 =
 * 金额字段对<b>全员</b>恒明文 (与登记默认 HIDE 的金额键相反, 非 money 角色同款明文), 注解只作登记簿 +
 * 生成链源材料, 运行期由 {@code FieldAclPropertyFilter} 的 moneyExempt 早退兜住。</p>
 *
 * <p>商务视角客户侧字段 (customerType/customerUnit/customerQty/customerPrice/customerAmount)
 * 仅对项目商务负责人/管理员装配; 其余角色为 null 且 {@code NON_NULL} 不序列化 (防倒推客户金额)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@JsonInclude(JsonInclude.Include.NON_NULL)
@PolicyKey(keys = BootstrapKeys.SETTLE_APPLIES)
public record SettleLineView(String comboId, String type, String unit, String stage, Object qty,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object price, Object amount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object bonus, Integer coef, Object listPrice,
        boolean priceEdited, boolean amountEdited, String note, String queue, String pricingRemark,
        String customerPricingId, String customerType, String customerUnit, Object customerQty,
        Object customerPrice, Object customerAmount, String finalAmount, MoneyCalcBasisView calc) {
}
