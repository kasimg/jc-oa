package com.jc.oa.permission;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 收窄链的层语义单测 (设计稿 §4.1): 用手写 policy 逐层验判定, 与金矩阵互补 ——
 * 金矩阵钉「批 1 现状一格没变」, 这里钉「批 2/批 4 换格时每一层确实按 policy 生效」。
 *
 * <p><b>FA2 末刀</b>: ⑤ (mask=money) /⑥ (mask=customer) 与 narrowKey 单键回读轨随 Map 链
 * 退役删除, 层格只剩 ①②③④⑦; 字段级脱敏语义在 MaskParityTest (mapper 层) 与
 * golden-face{1..6} (wire 层)。</p>
 *
 * <p>纯函数级: 不起 Spring、不连库, 因为链的输入就是 (tables, RoleView) 两个值。</p>
 */
class BootstrapNarrowerTest {

    @Test
    @DisplayName("① readRoles 白名单: 名单外的基线整键不发 (不是发空数组)")
    void readRolesGate() {
        BootstrapNarrower chain = chain("{\"projects\":{\"readRoles\":[\"finance\"],\"denyBases\":[],"
                + "\"scope\":\"all\"}}");
        Map<String, Object> tables = Map.of("projects", List.of(Map.of("id", "P1")));
        assertThat(NarrowForTests.narrow(chain, tables, role("finance", true))).containsKey("projects");
        assertThat(NarrowForTests.narrow(chain, tables, role("pm", false))).isEmpty();
        assertThat(NarrowForTests.narrow(chain, tables, role("admin", true))).isEmpty();
    }

    @Test
    @DisplayName("② denyBases 在名单之上再减一层 (批 2: employee × customers)")
    void denyBasesGate() {
        BootstrapNarrower chain = chain("{\"customers\":{\"readRoles\":[\"*\"],"
                + "\"denyBases\":[\"employee\"],\"scope\":\"all\"}}");
        Map<String, Object> tables = Map.of("customers", List.of(Map.of("id", "C1")));
        assertThat(NarrowForTests.narrow(chain, tables, role("employee", false))).isEmpty();
        assertThat(NarrowForTests.narrow(chain, tables, role("business", true))).containsKey("customers");
    }

    @Test
    @DisplayName("⑦ serverFiltered 的键跳过 ③④: 该域已在自己域内过滤完, 链上不再叠任何字段改写")
    void serverFilteredSkipsRestOfChain() {
        BootstrapNarrower chain = chain("{\"messages\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"serverFiltered\"}}");
        Map<String, Object> tables = Map.of("messages", List.of(Map.of("id", "M1", "amount", "9")));
        assertThat(row(NarrowForTests.narrow(chain, tables, role("employee", false)), "messages"))
                .containsEntry("amount", "9");
    }

    @Test
    @DisplayName("policy 要求了没有落地的 scope → 启动即失败: self 整体未落地, mine 键无谓词登记同样红")
    void unimplementedScopeFailsFast() {
        // self 的键级白名单待「供应商主站可见性」裁决, 仍未落地
        PermissionPolicy selfScope = policy("{\"suppliers\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"self\"}}", "[]");
        assertThatThrownBy(() -> new BootstrapNarrower(selfScope))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("suppliers → scope=self");
        // scope=mine 但 ScopeRules 无谓词登记 (不在 projects/DROP/projectScopeKeys 之列)
        PermissionPolicy mineNoPredicate = policy("{\"suppliers\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                + "\"scope\":\"mine\"}}", "[]");
        assertThatThrownBy(() -> new BootstrapNarrower(mineNoPredicate))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("suppliers → scope=mine 但 ScopeRules 无谓词登记");
    }

    // ---------- 批 4: ③④ 行范围谓词 (ScopeRules) ----------

    @Test
    @DisplayName("③ projects 行裁按基线: pm 基线只认负责人组, employee 保持四组; all 角色原样")
    void mineProjectRowsFilteredByMemberHas() {
        BootstrapNarrower chain = chain(mineRule("projects"));
        Map<String, Object> tables = Map.of("projects", List.of(
                Map.of("id", "P1", "pm", "赵一凡", "members", List.of("赵一凡")),
                Map.of("id", "P2", "pm", "沈枭雄", "members", List.of("孙晓", "周敏")),
                Map.of("id", "P3", "pm", "沈枭雄白慧娟", "members", "不是数组的脏值"),
                Map.of("id", "P4", "pm", "沈枭雄", "members", List.of("赵一凡"))));
        Map<String, Object> mine = NarrowForTests.narrow(chain, tables, view("pm", false, "mine", "赵一凡"));
        assertThat(ids(mine, "projects")).as("pm 基线只认 pm/pms 负责人组, members 不命中").containsExactly("P1");
        Map<String, Object> employee = NarrowForTests.narrow(chain, tables, view("employee", false, "mine", "赵一凡"));
        assertThat(ids(employee, "projects")).as("employee 基线保持四组, members 命中").containsExactly("P1", "P4");
        // all 角色原样透传 (引用相等)
        Map<String, Object> all = NarrowForTests.narrow(chain, tables, view("admin", true, "all", "管理员"));
        assertThat(all.get("projects")).isSameAs(tables.get("projects"));
    }

    @Test
    @DisplayName("④ 衍生键连带: proj ∈ 可见项目集才发; proj 空/缺永不命中 (NPE 坑照防)")
    void mineDerivedKeysFollowVisibleProjects() {
        PermissionPolicy policy = policy(
                "{\"projects\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"mine\"},"
                        + "\"settleApplies\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"mine\"}}",
                "[]", "[\"settleApplies\"]");
        BootstrapNarrower chain = new BootstrapNarrower(policy);
        Map<String, Object> tables = Map.of(
                "projects", List.of(Map.of("id", "P1", "pm", "赵一凡", "members", List.of("赵一凡"))),
                "settleApplies", List.of(
                        Map.of("id", "SA1", "proj", "P1"),
                        Map.of("id", "SA2", "proj", "P2"),
                        Map.of("id", "SA3", "proj", ""),
                        Map.of("id", "SA4")));
        Map<String, Object> mine = NarrowForTests.narrow(chain, tables, view("pm", false, "mine", "赵一凡"));
        assertThat(ids(mine, "settleApplies")).containsExactly("SA1");
    }

    @Test
    @DisplayName("③ 只剩 urgeLogs 整键不发 (不是空数组): 2026-12-17 settleBills 移出 DROP 改走项目并集裁行")
    void mineDropKeysAreOmittedEntirely() {
        BootstrapNarrower chain = chain("{\"urgeLogs\":{\"readRoles\":[\"*\"],"
                + "\"denyBases\":[],\"scope\":\"mine\"}}");
        Map<String, Object> tables = Map.of(
                "urgeLogs", List.of(Map.of("id", "U1")));
        Map<String, Object> mine = NarrowForTests.narrow(chain, tables, view("pm", false, "mine", "赵一凡"));
        assertThat(mine).isEmpty();
        Map<String, Object> all = NarrowForTests.narrow(chain, tables, view("finance", true, "all", "周敏"));
        assertThat(all.keySet()).containsExactlyInAnyOrder("urgeLogs");
    }

    @Test
    @DisplayName("self 角色同吃 mine 谓词: 无角色会话 (sid 解析得出) 供应商昵称不在项目行内 → 裁空")
    void selfRoleSharesTheMinePredicate() {
        BootstrapNarrower chain = chain(mineRule("projects"));
        Map<String, Object> tables = Map.of(
                "projects", List.of(Map.of("id", "P1", "pm", "赵一凡", "members", List.of("赵一凡"))));
        // 无角色会话靠 sid 认作供应商 (门户激活链); 有角色的供应商基线 sid 空格已整键不发, 进不了谓词
        assertThat(NarrowForTests.narrow(chain, tables,
                new RoleView("", "employee", false, "self", List.of(), "", "S-0001")).get("projects"))
                .asInstanceOf(InstanceOfAssertFactories.list(Object.class))
                .isEmpty();
    }

    @Test
    @DisplayName("members 兼容 JSON 串载体 (DB 原值): 四组基线命中与 List 一致; pm 基线不因成员命中")
    void membersAsJsonStringAlsoMatches() {
        BootstrapNarrower chain = chain(mineRule("projects"));
        Map<String, Object> tables = Map.of("projects", List.of(
                Map.of("id", "P1", "pm", "沈枭雄", "members", "[\"赵一凡\"]")));
        Map<String, Object> employee = NarrowForTests.narrow(chain, tables, view("employee", false, "mine", "赵一凡"));
        assertThat(ids(employee, "projects")).containsExactly("P1");
        Map<String, Object> pm = NarrowForTests.narrow(chain, tables, view("pm", false, "mine", "赵一凡"));
        assertThat(ids(pm, "projects")).isEmpty();
    }

    private static String mineRule(String key) {
        return "{\"" + key + "\":{\"readRoles\":[\"*\"],\"denyBases\":[],\"scope\":\"mine\"}}";
    }

    @SuppressWarnings("unchecked")
    private static List<String> ids(Map<String, Object> tables, String key) {
        return ((List<Map<String, Object>>) tables.get(key)).stream().map(r -> String.valueOf(r.get("id"))).toList();
    }

    // narrowKey 单键回读五格随 Map 链退役删除 (FA2 末刀): 写端点回显脱敏由返回 DTO 的
    // @Masked 注解在 Jackson 新链承载, 逐字节由 golden-face{1..6} 钉

    private static BootstrapNarrower chain(String readAcl) {
        return new BootstrapNarrower(policy(readAcl, "[]"));
    }

    private static PermissionPolicy policy(String readAcl, String exempt) {
        return policy(readAcl, exempt, "[]");
    }

    private static PermissionPolicy policy(String readAcl, String exempt, String projectScopeKeys) {
        return new PermissionPolicy("{\"readAcl\":" + readAcl + ",\"writeAcl\":{},"
                + "\"moneyExempt\":" + exempt + ","
                + "\"moneyKeepByBase\":{\"pm\":[\"ap\"]},\"customerVisibleBases\":[\"business\"],"
                + "\"projectScopeKeys\":" + projectScopeKeys + "}");
    }

    private static RoleView role(String base, boolean money) {
        return view(base, money, "all", base + "操作员");
    }

    /** 批 4: scope/nickname 显式可调的构造 (mine 谓词判显示名) */
    private static RoleView view(String base, boolean money, String scope, String nickname) {
        return new RoleView(base, base, money, scope, List.of(), nickname);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> row(Map<String, Object> tables, String key) {
        return ((List<Map<String, Object>>) tables.get(key)).get(0);
    }
}
