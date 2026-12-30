package com.jc.oa.permission;

import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.annotation.Masked;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * resolve() 判定语义直测 (设计稿 field-acl-registry §2.2 全站唯一解析, FA3 刀 1 落地格)。
 * 自 {@link MaskParityTest} 拆出 (checkstyle 300 行上限倒逼用例拆类, SettleTestSupport 同款纪律):
 * MaskParity 钉 Jackson 链装换装/删键的两态落法, 本类只钉判定本体 {@code resolve} 的层序
 * (角色覆盖 > 基线默认 > 登记默认; money 短路已废 R1 翻案) 与全支路逐格。
 */
class FieldAclResolveSemanticsTest {

    private final PermissionPolicy policy = new PermissionPolicy();

    /** 基线条目帮手: 键 → VISIBLE (V45/V47/V225 三批 seed 无一录 HIDE/MASK; 与 MaskParityTest 同款) */
    private static Map<String, Masked.Mode> seed(String... keys) {
        return Arrays.stream(keys).collect(Collectors.toMap(k -> k, k -> Masked.Mode.VISIBLE));
    }

    /** 基线档身份构造 (快照 = V45 档位; scope 对齐 SysadminConstants.BASES 现值) */
    private static RoleView role(String base, boolean money, String scope, Map<String, Masked.Mode> states) {
        return new RoleView(base, base, money, scope, Arrays.asList(), "赵一凡", null, states);
    }

    @Test
    @DisplayName("resolve 语义直测: 三态登记+基线默认层+豁免键+未登记, 全支路逐格钉 (money 短路已废)")
    void resolveSemanticsDirect() {
        RoleView employee = role("employee", false, "mine", Map.of());
        RoleView pdirector = role("pdirector", true, "all", Map.of());
        RoleView pm = role("pm", false, "mine", seed("projects.ap", "customers.short"));
        RoleView finance = role("finance", true, "all", seed("customers.name", "customers.short", "customers.ar",
                "suppliers.legal", "suppliers.regAddr", "suppliers.usci", "suppliers.legalIdNo"));
        RoleView gm = role("gm", true, "all", seed("customers.short", "customers.ar"));
        // 登记三态: HIDE / MASK / 未登记字段与未登记键 (均 VISIBLE, 不参与判定)
        assertThat(policy.resolve("receivables", "amount", employee)).isEqualTo(Masked.Mode.HIDE);
        assertThat(policy.resolve("customers", "name", employee)).isEqualTo(Masked.Mode.MASK);
        assertThat(policy.resolve("customers", "code", employee)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("messages", "id", employee)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("noSuchKey", "amount", employee)).isEqualTo(Masked.Mode.VISIBLE);
        // money 短路已废 (R1 翻案): money 能力不再是判定层, 无基线条目的 money 档照吃登记默认 HIDE;
        // MASK 不属金额类, 登记默认不变
        assertThat(policy.resolve("receivables", "amount", pdirector)).isEqualTo(Masked.Mode.HIDE);
        assertThat(policy.resolve("customers", "name", pdirector)).isEqualTo(Masked.Mode.MASK);
        // money 档默认可见由基线行承接 (V47): 金额键录 VISIBLE 后真值直出
        assertThat(policy.resolve("receivables", "amount",
                role("pdirector", true, "all", Map.of("receivables.amount", Masked.Mode.VISIBLE))))
                .isEqualTo(Masked.Mode.VISIBLE);
        // 基线默认层 (V45 档位): 显式条目压过登记默认 (HIDE 登记与 MASK 登记都压得动)
        assertThat(policy.resolve("projects", "ap", pm)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("projects", "ar", pm)).isEqualTo(Masked.Mode.HIDE);
        assertThat(policy.resolve("customers", "name", finance)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("customers", "short", finance)).isEqualTo(Masked.Mode.VISIBLE);
        // 简称档 (pm/gm): short 松 name 仍掩; 无条目字段不继承, 吃登记默认
        assertThat(policy.resolve("customers", "short", pm)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("customers", "name", pm)).isEqualTo(Masked.Mode.MASK);
        assertThat(policy.resolve("customers", "short", gm)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("customers", "name", gm)).isEqualTo(Masked.Mode.MASK);
        // 豁免键 (moneyExempt 的 HIDE 登记不生效) / 身份缺失放行
        assertThat(policy.resolve("settleBills", "amount", employee)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("receivables", "amount", null)).isEqualTo(Masked.Mode.VISIBLE);
    }

    @Test
    @DisplayName("供应商证件四格 (从严刀 D3②c V225): 登记默认 HIDE, 商务/财务基线行与 supplier 档放行")
    void supplierCertFieldCells() {
        RoleView employee = role("employee", false, "mine", Map.of());
        RoleView pm = role("pm", false, "mine", seed("projects.ap", "customers.short"));
        RoleView finance = role("finance", true, "all", seed("customers.name", "customers.short", "customers.ar",
                "suppliers.legal", "suppliers.regAddr", "suppliers.usci", "suppliers.legalIdNo"));
        RoleView supplier = role("supplier", false, "self",
                seed("suppliers.legal", "suppliers.regAddr", "suppliers.usci", "suppliers.legalIdNo"));
        assertThat(policy.resolve("suppliers", "usci", employee)).isEqualTo(Masked.Mode.HIDE);
        assertThat(policy.resolve("suppliers", "legalIdNo", pm)).isEqualTo(Masked.Mode.HIDE);
        assertThat(policy.resolve("suppliers", "legal", finance)).isEqualTo(Masked.Mode.VISIBLE);
        assertThat(policy.resolve("suppliers", "regAddr", supplier)).isEqualTo(Masked.Mode.VISIBLE);
    }
}
