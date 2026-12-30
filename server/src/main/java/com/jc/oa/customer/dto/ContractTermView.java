package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.customer.CustomerConstants;
import static com.jc.oa.common.base.OaConstants.EMPTY;

/**
 * 合同收款节点行 (contracts.terms[] 元素, PR4 补刀: JSONB 解析成具名 DTO 后进新脱敏链)。
 *
 * <p>库里两代形状并存 (JSONB 原文直透的历史产物), 组件取并集:
 * V21 抓包 {@code {k,name,pct,amount,dueOn,cond}} 与本仓前端表单
 * {@code {k,node,due,plan,got,cond}}。两代里 amount 都是金额键 → 挂
 * {@code @Masked(HIDE)}, 序列化期按 fieldAcl[contracts].hide 与顶层 amount 同删
 * (逐字节由 golden-face1 存真钉; 平价对拍轨随 FA2 末刀退役)。</p>
 *
 * <p>amount/pct 用 Object 保 JSONB 原文形状 (V21 是 number, 前端 plan/got 是 string),
 * 不做 number↔string 归一 —— 直透时代的值形状原样到 wire。未知键随 readValue 丢弃
 * (JSONB 白名单化): 前端 ContractTerm 只读五键, 并集外的历史键本就无人消费。</p>
 *
 * <p>NON_NULL: 五键行没有 V21 键, 不注解会多出 {@code "amount":null} 一类键, bootstrap
 * wire 形状漂移 (契约: 与 JsonNode 直透时代逐字节一致)。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {CustomerConstants.KEY_CONTRACTS})
public record ContractTermView(
        String k,
        String node,
        String due,
        String plan,
        String got,
        String cond,
        String name,
        Object pct,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount,
        String dueOn) {

    /** 反序列化后折默认: String 组件 null → "" (顶层 toRow 的 text 同口径), Object 保 null */
    public ContractTermView compact() {
        return new ContractTermView(
                k == null ? EMPTY : k, node == null ? EMPTY : node, due == null ? EMPTY : due,
                plan == null ? EMPTY : plan, got == null ? EMPTY : got, cond == null ? EMPTY : cond,
                name == null ? EMPTY : name, pct, amount, dueOn == null ? EMPTY : dueOn);
    }
}
