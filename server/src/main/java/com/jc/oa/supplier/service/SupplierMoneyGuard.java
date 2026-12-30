package com.jc.oa.supplier.service;

import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 供应商金额防篡改闸。
 *
 * <p>rewriteMain/rewriteQuals 的金额/比率列 (注册资本/分成比/去年营收/税点) 经此再决定落值:
 * <b>money=false</b> 的操作 (供应商自助、门户激活、匿名激活) 一律取库内旧值, payload 显式携带
 * 金额键也不生效 —— 判「操作人权限」不是判「键在不在请求里」, 恶意直调带金额键绕不过
 * ;
 * <b>money=true</b> 时 incoming null=未改保旧 (硬规则: 键缺失永远不等于合法清空),
 * 有值=显式提交生效。change-review confirm 的操作人是商务 (money=true), 供应商快照金额
 * 随商务确认背书生效, 与既有「商务确认闸口」语义一致。</p>
 */
@Component
public class SupplierMoneyGuard {

    private final RoleViewSource roleViewSource;

    public SupplierMoneyGuard(RoleViewSource roleViewSource) {
        this.roleViewSource = roleViewSource;
    }

    /** incoming 为 null (键未给/解析不出) 时无论权限一律保旧; 有值再按操作人 money 权限分派 */
    public <T> T keep(T incoming, T fallback) {
        if (incoming == null) {
            return fallback;
        }
        return roleViewSource.current().money() ? incoming : fallback;
    }

    /**
     * 确认闸: 操作人无金额权限且申请含金额字段变更 → 整单拒绝, 不静默保旧值
     * (2026-12-04 生产事故: confirm 静默保旧值 = 变更单已生效/留痕记新值而主档未变).
     */
    public void requireChangesAllowed(List<SupplierField> fields) {
        if (roleViewSource.current().money()) {
            return;
        }
        List<String> blocked = fields.stream()
                .filter(field -> SupplierConstants.MONEY_FIELD_KEYS.contains(field.k()))
                .filter(field -> !Objects.equals(field.from(), field.to()))
                .map(SupplierField::label)
                .distinct()
                .toList();
        if (!blocked.isEmpty()) {
            throw SupplierErrorCode.MONEY_CHANGE_FORBIDDEN.of(String.join(SupplierConstants.SEP_DUNHAO, blocked));
        }
    }
}
