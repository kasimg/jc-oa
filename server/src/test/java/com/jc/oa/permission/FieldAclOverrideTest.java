package com.jc.oa.permission;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.config.JacksonConfig;
import com.jc.oa.common.permission.CustomerAliases;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * FA4 覆盖层判定语义直测 (设计稿 field-acl-registry §2.2/§2.3, 装配/形状 harness 同 MaskParityTest):
 * resolve 层序 = 角色覆盖(FA4) &gt; 基线默认(FA3) &gt; 登记默认, 逐级压过
 * (R1 money 短路已废, 2026-10-16 走查反馈翻案)
 * 与回落钉死 + 覆盖掩码双向 (编码纪律硬规: 有权见真值 + 无权见代号, 不许只测单向) +
 * resolveTraced 溯源单源 (source 标记 = 命中层位, FA5 来源层显示直吃)。
 * wire 级行生命周期 (生效/逐级回落/写校验) 见 SysadminFieldAclWriteTest。
 */
class FieldAclOverrideTest {

    /** MaskParityTest 同款别名表: 客户甲公司/客甲 都指 C69 */
    private static final Map<String, String> ALIASES = Map.of("客户甲公司", "C69", "客甲", "C69");

    @JsonFilter(PermissionConstants.FILTER_ID)
    @PolicyKey(keys = {"customers"})
    record CustomerMaskRow(String id, @Masked(Masked.Mode.MASK) String name,
            @Masked(Masked.Mode.MASK) @JsonProperty("short") String shortName,
            @Masked(Masked.Mode.HIDE) String ar, String code) {
    }

    private static final List<CustomerMaskRow> CUSTOMER_DTOS = List.of(
            new CustomerMaskRow("customers-1", "客户甲公司", "客甲", "60", "C69"));

    /** 基线/覆盖快照 (V45 seed 同形, 键 = {@code <readKey>.<field>}) */
    private static final Map<String, Masked.Mode> SEED_BUSINESS = Map.of(
            "customers.name", Masked.Mode.VISIBLE, "customers.short", Masked.Mode.VISIBLE);
    private static final Map<String, Masked.Mode> SEED_FINANCE = Map.of(
            "customers.name", Masked.Mode.VISIBLE, "customers.short", Masked.Mode.VISIBLE);
    private static final Map<String, Masked.Mode> SEED_PM = Map.of(
            "projects.ap", Masked.Mode.VISIBLE, "customers.short", Masked.Mode.VISIBLE);

    /** 身份 holder: 每基线 set 后, 同一 mapper 的 filter/serializer 回调现查 —— 与请求期时序同构 */
    private final AtomicReference<RoleView> current = new AtomicReference<>();
    private final RoleViewSource roleViews = current::get;
    private final CustomerAliases aliases = () -> ALIASES;
    private final PermissionPolicy policy = new PermissionPolicy();
    private final ObjectMapper mapper = mapper();

    /** 与 MVC MessageConverter 同构: 走 JacksonConfig customizer 全量装配, 不 New 裸 mapper */
    private ObjectMapper mapper() {
        Jackson2ObjectMapperBuilderCustomizer customizer =
                new JacksonConfig().oaJacksonCustomizer(policy, roleViews, aliases);
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        customizer.customize(builder);
        return builder.build();
    }

    @Test
    @DisplayName("resolve 层序: 角色覆盖 > 基线默认 > 登记默认, 逐级压过钉死 (money 短路已废)")
    void overrideLayerOrdering() {
        // 覆盖压基线 (pm 有基线行): 同键双条目覆盖赢; 覆盖行无条目不继承 (name 吃登记, ap 仍基线)
        RoleView pmOverride = new RoleView("pm", "pm", false, "mine", List.of(), "赵一凡", null,
                SEED_PM, Map.of("customers.short", Masked.Mode.MASK));
        assertThat(policy.resolve("customers", "short", pmOverride)).isEqualTo(Masked.Mode.MASK);
        assertThat(policy.resolve("customers", "name", pmOverride)).isEqualTo(Masked.Mode.MASK);
        assertThat(policy.resolve("projects", "ap", pmOverride)).isEqualTo(Masked.Mode.VISIBLE);
        // 覆盖压登记 (employee 无基线行): HIDE 登记放行成 VISIBLE
        RoleView empLoose = new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡", null,
                Map.of(), Map.of("receivables.amount", Masked.Mode.VISIBLE));
        assertThat(policy.resolve("receivables", "amount", empLoose)).isEqualTo(Masked.Mode.VISIBLE);
        // 覆盖压基线收权向: business 真名档被覆盖成 MASK
        RoleView bizTight = new RoleView("business", "business", false, "all", List.of(), "赵一凡", null,
                SEED_BUSINESS, Map.of("customers.name", Masked.Mode.MASK));
        assertThat(policy.resolve("customers", "name", bizTight)).isEqualTo(Masked.Mode.MASK);
        // 覆盖压登记 (R1 翻案: money 短路已废, 财务配 HIDE 金额即隐, 判定链无不可配置层)
        RoleView finTight = new RoleView("finance", "finance", true, "all", List.of(), "赵一凡", null,
                SEED_FINANCE, Map.of("receivables.amount", Masked.Mode.HIDE));
        assertThat(policy.resolve("receivables", "amount", finTight)).isEqualTo(Masked.Mode.HIDE);
        // 豁免键 (登记默认态折算 VISIBLE, 与 money 能力无关) 仍可被覆盖收权
        RoleView empExempt = new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡", null,
                Map.of(), Map.of("settleBills.amount", Masked.Mode.HIDE));
        assertThat(policy.resolve("settleBills", "amount", empExempt)).isEqualTo(Masked.Mode.HIDE);
        RoleView finExempt = new RoleView("finance", "finance", true, "all", List.of(), "赵一凡", null,
                Map.of(), Map.of("settleBills.amount", Masked.Mode.HIDE));
        assertThat(policy.resolve("settleBills", "amount", finExempt)).isEqualTo(Masked.Mode.HIDE);
    }

    @Test
    @DisplayName("resolveTraced 溯源单源: 与 resolve 同判, source 标记 = 命中层位 (FA5 来源层显示直吃)")
    void tracedMatchesResolveLayer() {
        RoleView pmOverride = new RoleView("pm", "pm", false, "mine", List.of(), "赵一凡", null,
                SEED_PM, Map.of("customers.short", Masked.Mode.MASK));
        RoleView finTight = new RoleView("finance", "finance", true, "all", List.of(), "赵一凡", null,
                SEED_FINANCE, Map.of("receivables.amount", Masked.Mode.HIDE));
        assertThat(policy.resolveTraced("receivables", "amount", finTight).source())
                .isEqualTo(PermissionConstants.FIELD_SRC_OVERRIDE);
        assertThat(policy.resolveTraced("customers", "short", pmOverride).source())
                .isEqualTo(PermissionConstants.FIELD_SRC_OVERRIDE);
        assertThat(policy.resolveTraced("projects", "ap", pmOverride).source())
                .isEqualTo(PermissionConstants.FIELD_SRC_BASELINE);
        assertThat(policy.resolveTraced("customers", "name", pmOverride).source())
                .isEqualTo(PermissionConstants.FIELD_SRC_REGISTERED);
    }

    @Test
    @DisplayName("覆盖掩码双向 (编码纪律硬规): 覆盖 VISIBLE 见真值, 覆盖 MASK 见代号, 不许只测单向")
    void overrideMaskBothWays() throws Exception {
        // 放权向: employee 覆盖 name=VISIBLE → name 真值直出; short 无条目仍代号 (登记 MASK)
        current.set(new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡", null,
                Map.of(), Map.of("customers.name", Masked.Mode.VISIBLE)));
        JsonNode loosened = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(loosened.get(0).path("name").asText()).isEqualTo("客户甲公司");
        assertThat(loosened.get(0).path("short").asText()).isEqualTo("C69");
        // 收权向: business 真名档覆盖 name=MASK → name 见代号; short 仍基线 VISIBLE 真简称
        current.set(new RoleView("business", "business", false, "all", List.of(), "赵一凡", null,
                SEED_BUSINESS, Map.of("customers.name", Masked.Mode.MASK)));
        JsonNode tightened = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(tightened.get(0).path("name").asText()).isEqualTo("C69");
        assertThat(tightened.get(0).path("short").asText()).isEqualTo("客甲");
    }
}
