package com.jc.oa.permission;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.config.JacksonConfig;
import com.jc.oa.common.permission.CustomerAliases;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Jackson 脱敏新链语义直测 (PR4-4.2 起, 原「新链 ↔ 老链 narrowKey 平价」测试)。
 *
 * <p><b>FA2 末刀登记</b>: 老链 narrowKey oracle 与八组 ParityRows 对拍轨随 Map 收窄链⑤⑥
 * 一起退役 (全域 View 直出收口, 平价前提消失; 各域响应逐字节改由 golden-face{1..6} 存真钉)。</p>
 * <p><b>FA3 刀 1 登记</b> (设计稿 §3.2): 判定换源 resolve() (§2.2 全站唯一解析, 判定本体
 * {@link com.jc.oa.common.permission.FieldAclRules}), 本类扩四组直测 —— resolve 语义
 * (三态+基线默认层+豁免+未登记; money 短路已废 R1 翻案) / money 基线双向 (mapper 层) / 掩码双向 (有权见
 * 真值+无权见掩码, 编码纪律硬规) / VISIBLE 第三态 (显式登记可见, 与「未登记」两回事)。</p>
 *
 * <p><b>FA3 刀 2 登记</b> (设计稿 §2.4/§2.5): moneyKeepByBase/customerVisibleBases 两词表节退役,
 * 语义由基线默认 seed (V45) 吸收 —— 本类基线档 RoleView 一律带 {@code baselineStates} 快照
 * (V45 同形, 键 = readKey.field); 简称档位三形状双向 (finance 全称 / pm 简称+全称仍掩 /
 * employee 代号) + keep-ap 双向 (pm 见 / employee 删) 在此钉, wire 级由 golden-face4/6 存真。</p>
 *
 * <p>试点 DTO 覆盖三条判定支路: receivables=普通 HIDE (amount/tax); projects=HIDE +
 * moneyKeepByBase pm 留 ap 例外; customers=MASK 代号替换 (name/short; 原 HIDE ar 格 2026-11-07 Q13 随字段删除退役)。
 * Mapper 用 {@link JacksonConfig#oaJacksonCustomizer} 装配保证与 MVC MessageConverter 同构。</p>
 */
@Tag("data-safety")
class MaskParityTest {

    /** 金矩阵同款别名表: 客户甲公司/客甲 都指 C69 */
    private static final Map<String, String> ALIASES = Map.of("客户甲公司", "C69", "客甲", "C69");

    /** 试点 DTO 两枚 —— @JsonFilter + 单键 @PolicyKey + @Masked 字段, 与 4.3 落地 DTO 同形 */
    @JsonFilter(PermissionConstants.FILTER_ID)
    @PolicyKey(keys = {"projects"})
    record ProjectRow(String id, @Masked(Masked.Mode.HIDE) String ap,
            @Masked(Masked.Mode.HIDE) String ar, String pm) { }

    @JsonFilter(PermissionConstants.FILTER_ID)
    @PolicyKey(keys = {"customers"})
    record CustomerMaskRow(String id, @Masked(Masked.Mode.MASK) String name,
            @Masked(Masked.Mode.MASK) @JsonProperty("short") String shortName, String code) { }

    @JsonFilter(PermissionConstants.FILTER_ID)
    @PolicyKey(keys = {"receivables"})
    record ReceivableRow(String id, @Masked(Masked.Mode.HIDE) String amount, String name) { }

    /** 三态同框: ar=HIDE / name+short=MASK / code=VISIBLE (显式登记, 配 customPolicy 用) */
    @JsonFilter(PermissionConstants.FILTER_ID)
    @PolicyKey(keys = {"customers"})
    record CustomerThreeStateRow(String id, @Masked(Masked.Mode.MASK) String name,
            @Masked(Masked.Mode.MASK) @JsonProperty("short") String shortName,
            @Masked(Masked.Mode.HIDE) String ar, @Masked(Masked.Mode.VISIBLE) String code) { }

    private static final List<ProjectRow> PROJECT_DTOS = List.of(
            new ProjectRow("P-矩阵", "60", "100", "矩阵操作员"));
    private static final List<CustomerMaskRow> CUSTOMER_DTOS = List.of(
            new CustomerMaskRow("customers-1", "客户甲公司", "客甲", "C69"));
    private static final List<ReceivableRow> RECEIVABLE_DTOS = List.of(
            new ReceivableRow("ar-1", "100", "客户甲公司"));
    private static final List<CustomerThreeStateRow> THREE_STATE_DTOS = List.of(
            new CustomerThreeStateRow("customers-1", "客户甲公司", "客甲", "60", "C69"));

    /** VISIBLE 登记格专用 policy (主 policy 无 visible 登记字段, 编译产物三态栏现下全空) */
    private static final PermissionPolicy CUSTOM_POLICY = new PermissionPolicy("""
            {"readAcl":{"customers":{"readRoles":["*"],"denyBases":[],"scope":"all"}},
             "writeAcl":{},
             "moneyExempt":[],
             "projectScopeKeys":[],
             "fieldAcl":{"customers":{"hide":["ar"],"mask":["name","short"],"visible":["code"]}}}
            """);

    /** 基线默认快照 (V45+V47+V225 seed 合并形状, 键 = {@code <readKey>.<field>}); 各档条目全录
     * VISIBLE (seed() 帮手), 不在表内 = 无基线条目吃登记默认。customers.ar 照库内 V47 行保留:
     * Q13 起登记簿无该格, 判定不咨询 (死键, 与生产同形); suppliers.* 四格 = V225 证件档
     * (从严刀 D3②c: business/bdirector/finance/admin + supplier 档明文) */
    private static final Map<String, Masked.Mode> SEED_BUSINESS = seed("customers.name", "customers.short",
            "customers.ar", "suppliers.legal", "suppliers.regAddr", "suppliers.usci", "suppliers.legalIdNo");
    private static final Map<String, Masked.Mode> SEED_FINANCE = SEED_BUSINESS;
    private static final Map<String, Masked.Mode> SEED_PM = seed("projects.ap", "customers.short");
    private static final Map<String, Masked.Mode> SEED_GM = seed("customers.short", "customers.ar");
    /** 基线条目帮手: 键 → VISIBLE (V45/V47/V225 三批 seed 无一录 HIDE/MASK, 语义直测只需可见档) */
    private static Map<String, Masked.Mode> seed(String... keys) {
        return Arrays.stream(keys).collect(Collectors.toMap(k -> k, k -> Masked.Mode.VISIBLE));
    }

    /** 身份 holder: 每基线 set 后, 同一 mapper 的 filter/serializer 回调现查 —— 与请求期时序同构 */
    private final AtomicReference<RoleView> current = new AtomicReference<>();
    private final RoleViewSource roleViews = current::get;
    private final CustomerAliases aliases = () -> ALIASES;
    private final PermissionPolicy policy = new PermissionPolicy();
    private final ObjectMapper mapper = buildMapper(policy);

    /** 与 MVC MessageConverter 同构: 走 JacksonConfig customizer 全量装配, 不 New 裸 mapper */
    private ObjectMapper buildMapper(PermissionPolicy policy) {
        Jackson2ObjectMapperBuilderCustomizer customizer =
                new JacksonConfig().oaJacksonCustomizer(policy, roleViews, aliases);
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        customizer.customize(builder);
        return builder.build();
    }

    /** 基线档身份构造 (快照 = V45 档位; scope 对齐 SysadminConstants.BASES 现值) */
    private static RoleView role(String base, boolean money, String scope, Map<String, Masked.Mode> states) {
        return new RoleView(base, base, money, scope, List.of(), "赵一凡", null, states);
    }

    @Test
    @DisplayName("两态语义抽钉: employee 删金额键+换代号, pm 留 ap 删 ar (基线层), money 基线全保留真名")
    void modeSemanticsSpotCells() throws Exception {
        current.set(role("employee", false, "mine", Map.of()));
        JsonNode customer = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(customer.get(0).path("name").asText()).isEqualTo("C69");
        assertThat(customer.get(0).path("short").asText()).isEqualTo("C69");
        // 金额键删 (customers.ar 格 Q13 退役后改钉 projects.ar 登记 HIDE, employee 无基线条目)
        assertThat(mapper.valueToTree(PROJECT_DTOS).get(0).path("ar").isMissingNode()).isTrue();

        current.set(role("pm", false, "mine", SEED_PM));
        JsonNode project = mapper.valueToTree(PROJECT_DTOS);
        assertThat(project.get(0).path("ap").isMissingNode()).isFalse();
        assertThat(project.get(0).path("ar").isMissingNode()).isTrue();

        current.set(role("admin", true, "all", SEED_BUSINESS));
        JsonNode customerAdmin = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(customerAdmin.get(0).path("name").asText()).isEqualTo("客户甲公司");
    }

    @Test
    @DisplayName("fieldAcl 抽钉格: 生成链登记与 policy 解析一致, 不空转 (三态栏 hide/mask/visible + categories)")
    void fieldAclCellsPinned() {
        // receivables.tax 死登记 (行无 tax wire 键) 随 B1b 注解化自然消失, 不补挂 (§七-5)
        assertThat(policy.fieldAcl("receivables").hide()).containsExactly("amount");
        // B5 Q-C 显示格: receivables/invoices/custMap 三键 customerShort VISIBLE (identity)
        assertThat(policy.fieldAcl("receivables").visible()).containsExactly("customerShort");
        assertThat(policy.fieldAcl("invoices").visible()).containsExactly("customerShort");
        assertThat(policy.fieldAcl("custMap").visible()).containsExactly("customerShort");
        // B3 Q-C 两格: customerName HIDE + customerShort VISIBLE (V59 pm 基线=只能看简称);
        // 2026-12-07 客户对接人刀: customerContacts VISIBLE (contact 分类, 项目表单按名字挑人)
        assertThat(policy.fieldAcl("projects").hide()).containsExactly("ap", "ar", "customerName");
        assertThat(policy.fieldAcl("projects").visible()).containsExactly("customerContacts", "customerShort");
        assertThat(policy.fieldAcl("customers").mask()).containsExactly("name", "short");
        assertThat(policy.fieldAcl("bankAccounts").hide()).containsExactly("balance");
        assertThat(policy.fieldAcl("bankFlows").visible()).containsExactly("projName"); // B7a Q-C 显示格 (identity)
        // 从严刀 D3②c (V225): 供应商证件四格 HIDE 登记, 商务/财务/管理员/supplier 档由基线行放行
        assertThat(policy.fieldAcl("suppliers").hide()).containsExactly(
                "amount", "capital", "lastRevenue", "legal", "legalIdNo", "regAddr", "revShare", "usci");
        assertThat(policy.fieldAcl("suppliers").categories()).containsEntry("legal", "identity")
                .containsEntry("legalIdNo", "identity").containsEntry("usci", "identity")
                .containsEntry("regAddr", "contact");
        assertThat(policy.fieldAcl("assetItems").visible()).containsExactly("projectName"); // B8a Q-C 显示格 (identity)
        assertThat(policy.fieldAcl("reimbursements").visible()).containsExactly("projName"); // B8b Q-C 显示格 (identity)
        // B2 挂格: 页面暴露面裁决 VISIBLE; 2026-12-07 对接人 contacts 同挂 (contact 分类)
        assertThat(policy.fieldAcl("customers").visible()).containsExactly("contacts", "invoices", "note");
        // B6 Q-C 显示格: settleApplies/settleBills supplierName VISIBLE (identity, 悬空 sup id 回空串)
        // 2026-12 商务批量退回: settleApplies amount 同挂 VISIBLE (money 归类)
        assertThat(policy.fieldAcl("settleApplies").visible()).containsExactly("amount", "supplierName");
        assertThat(policy.fieldAcl("settleBills").visible()).containsExactly("supplierName");
        assertThat(CUSTOM_POLICY.fieldAcl("customers").visible()).containsExactly("code");
        assertThat(policy.fieldAcl("ping")).isNull();
        // categories 列 (B1b): 纯归堆不带权限语义, 金额格 + customers 身份格 (customers.ar 金额格 2026-11-07 Q13 退役, 无 HIDE 登记)
        assertThat(policy.fieldAcl("customers").hide()).isEmpty();
        assertThat(policy.fieldAcl("customers").categories()).doesNotContainKey("ar")
                .containsEntry("name", "identity").containsEntry("short", "identity")
                .containsEntry("contacts", "contact");
        assertThat(policy.fieldAcl("settleBills").categories()).containsEntry("mid", "money");
        assertThat(CUSTOM_POLICY.fieldAcl("customers").categories()).isEmpty(); // 自定义 policy 无分类照常装载
    }
    @Test
    @DisplayName("money 基线与 keep-ap 双向 (mapper 层): money 档基线金额真值在+客户名仍代号; pm 见 ap; employee 金额与 ap 双删")
    void moneyBaselineBothWays() throws Exception {
        // R1 翻案后 money 档金额可见 = 基线行 V47 承接 (V45 同形快照 + 金额键), 不再是短路层
        current.set(role("pdirector", true, "all", Map.of("receivables.amount", Masked.Mode.VISIBLE)));
        JsonNode receivable = mapper.valueToTree(RECEIVABLE_DTOS);
        assertThat(receivable.get(0).path("amount").asText()).isEqualTo("100");
        JsonNode customer = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(customer.get(0).path("name").asText()).isEqualTo("C69"); // MASK 不随金额基线放行
        // keep-ap 双向: pm 基线行留 ap 真值 (基线层), 非 pm 基线 ap 删 (无基线条目即删)
        current.set(role("pm", false, "mine", SEED_PM));
        assertThat(mapper.valueToTree(PROJECT_DTOS).get(0).path("ap").asText()).isEqualTo("60");
        current.set(role("employee", false, "mine", Map.of()));
        assertThat(mapper.valueToTree(PROJECT_DTOS).get(0).path("ap").isMissingNode()).isTrue();
        JsonNode receivableEmp = mapper.valueToTree(RECEIVABLE_DTOS);
        assertThat(receivableEmp.get(0).path("amount").isMissingNode()).isTrue();
    }

    @Test
    @DisplayName("简称档位三形状双向 (编码纪律硬规): finance/business 见真名真简称, pm 见简称+全称仍代号, employee 全代号, 不许只测单向")
    void maskBothDirections() throws Exception {
        // 全称档 (finance, V45 + R5 简称同录): 有权方向 = 真值直出
        current.set(role("finance", true, "all", SEED_FINANCE));
        JsonNode full = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(full.get(0).path("name").asText()).isEqualTo("客户甲公司");
        assertThat(full.get(0).path("short").asText()).isEqualTo("客甲");
        // 全称档对照 business (吸收 customerVisibleBases): 同形状
        current.set(role("business", false, "all", SEED_BUSINESS));
        JsonNode business = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(business.get(0).path("name").asText()).isEqualTo("客户甲公司");
        assertThat(business.get(0).path("short").asText()).isEqualTo("客甲");
        // 简称档 (pm): 有权方向 = short 简称直出; 无权方向 = name 仍代号 (半档双向)
        current.set(role("pm", false, "mine", SEED_PM));
        JsonNode shortTier = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(shortTier.get(0).path("short").asText()).isEqualTo("客甲");
        assertThat(shortTier.get(0).path("name").asText()).isEqualTo("C69");
        // 代号档 (employee, 不录档): 双向无权侧 = 全代号
        current.set(role("employee", false, "mine", Map.of()));
        JsonNode masked = mapper.valueToTree(CUSTOMER_DTOS);
        assertThat(masked.get(0).path("name").asText()).isEqualTo("C69");
        assertThat(masked.get(0).path("short").asText()).isEqualTo("C69");
        // 空简称双向 (R5 翻案 2026-11-07): 装配期空回退退役后 short 保真空串, 掩码档不换代号
        // (空值不在别名表, MASK 原样放行空串) —— 真名侧门消失, 显示层回退由前端按可见名称格自补
        List<CustomerMaskRow> emptyShort = List.of(new CustomerMaskRow("customers-2", "客户甲公司", "", "C69"));
        current.set(role("finance", true, "all", SEED_FINANCE));
        assertThat(mapper.valueToTree(emptyShort).get(0).path("short").asText()).isEmpty();
        current.set(role("employee", false, "mine", Map.of()));
        assertThat(mapper.valueToTree(emptyShort).get(0).path("short").asText()).isEmpty();
        assertThat(mapper.valueToTree(emptyShort).get(0).path("name").asText()).isEqualTo("C69");
    }

    @Test
    @DisplayName("VISIBLE 第三态: 显式登记可见原值直出, 同框 HIDE 照删/MASK 照代号 (刀 1 装配链)")
    void visibleModeRegisteredStaysRaw() throws Exception {
        ObjectMapper customMapper = buildMapper(CUSTOM_POLICY);
        current.set(new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡"));
        JsonNode out = customMapper.valueToTree(THREE_STATE_DTOS);
        assertThat(out.get(0).path("ar").isMissingNode()).isTrue();
        assertThat(out.get(0).path("name").asText()).isEqualTo("C69");
        assertThat(out.get(0).path("code").asText()).isEqualTo("C69");
        // 判定同源: VISIBLE 登记与「未登记」同判 VISIBLE, 但登记簿里可区分 (FA4 覆盖行/FA5 可配的前提)
        assertThat(CUSTOM_POLICY.resolve("customers", "code",
                new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡")))
                .isEqualTo(Masked.Mode.VISIBLE);
        assertThat(CUSTOM_POLICY.fieldAcl("customers").visible()).containsExactly("code");
    }

    @Test
    @DisplayName("fail-fast 探针: 带 @Masked 却缺 @JsonFilter/@PolicyKey/读键未登记, 首次序列化当场爆 (Jackson 可能包一层)")
    void failFastProbes() {
        assertThatThrownBy(() -> mapper.valueToTree(List.of(new NoFilterRow("1", "100"))))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("JsonFilter");
        assertThatThrownBy(() -> mapper.valueToTree(List.of(new NoKeyRow("1", "100"))))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("PolicyKey");
        assertThatThrownBy(() -> mapper.valueToTree(List.of(new WrongKeyRow("1"))))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("未登记");
    }

    @Test
    @DisplayName("普通 DTO 零改写: 无 @Masked 的对象 (金额 BigDecimal 转 string 外) 序列化结果与裸 mapper 一致")
    void plainDtoUntouched() throws Exception {
        current.set(new RoleView("employee", "employee", false, "mine", List.of(), "赵一凡"));
        record PingDto(String id, String name, BigDecimal amount) { }
        JsonNode got = mapper.valueToTree(new PingDto("1", "客户甲公司", new BigDecimal("100")));
        assertThat(got.path("name").asText()).isEqualTo("客户甲公司");
        assertThat(got.path("amount").asText()).isEqualTo("100");
    }
    // 三枚违章 DTO 只给 fail-fast 探针用, 不许复用
    @PolicyKey(keys = {"receivables"})
    record NoFilterRow(String id, @Masked(Masked.Mode.HIDE) String amount) { }
    @JsonFilter(PermissionConstants.FILTER_ID)
    record NoKeyRow(String id, @Masked(Masked.Mode.HIDE) String amount) { }
    // 壳/行挂键不在 @PolicyKey 词表 = filter 查无规则恒放行 (B8a 同形: 壳挂键必须真实存在)
    @JsonFilter(PermissionConstants.FILTER_ID)
    @PolicyKey(keys = {"noSuchKey"})
    record WrongKeyRow(@Masked(Masked.Mode.HIDE) String amount) { }
}
