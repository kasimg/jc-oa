package com.jc.oa.permission;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RowIdView;
import com.jc.oa.common.permission.RowProjectIdsView;
import com.jc.oa.common.permission.RowProjectView;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.RowSupView;
import com.jc.oa.common.permission.ScopeRules;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * mine 行谓词的纯函数单测 (设计稿 §7): 行 Map + 显示名入参, 不起 Spring 不连库 ——
 * 与链级语义单测 (BootstrapNarrowerTest) 互补, 这里钉谓词自身的边界值;
 * 基线差异 (pm 只认负责人组 / employee·pa 四组) 在 {@link ScopeRulesBaseTest}。
 */
@Tag("data-safety")
class ScopeRulesTest {

    /** 非 pm 基线: 保持四组 (pm ∪ pms ∪ members ∪ assistants) */
    private static final String FOUR_BASE = "employee";
    private static final RoleView MINE = new RoleView("employee", FOUR_BASE, false, "mine", List.of(), "赵一凡");
    private static final RoleView ALL = new RoleView("business", "business", true, "all", List.of(), "钱商务");

    @Test
    @DisplayName("projectMine: pm 串等值或 members 数组含显示名; 判显示名不判账号")
    void projectMineByPmOrMembers() {
        assertThat(ScopeRules.projectMine(Map.of("pm", "赵一凡", "members", List.of()), "赵一凡", FOUR_BASE)).isTrue();
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄", "members", List.of("赵一凡")), "赵一凡", FOUR_BASE)).isTrue();
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄", "members", List.of("孙晓")), "赵一凡", FOUR_BASE)).isFalse();
        // 脏 pm 连串串 (seed 实况「沈枭雄白慧娟」) 不做子串匹配
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄白慧娟", "members", List.of()), "沈枭雄", FOUR_BASE)).isFalse();
    }

    @Test
    @DisplayName("projectMine: members JSON 串载体 (DB 原值) 解析命中; 空显示名恒不命中")
    void projectMineJsonAndBlankNickname() {
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄", "members", "[\"赵一凡\"]"), "赵一凡", FOUR_BASE)).isTrue();
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄", "members", "不是 JSON"), "赵一凡", FOUR_BASE)).isFalse();
        assertThat(ScopeRules.projectMine(Map.of("pm", "赵一凡", "members", List.of("赵一凡")), "", FOUR_BASE)).isFalse();
        assertThat(ScopeRules.projectMine(null, "赵一凡", FOUR_BASE)).isFalse();
    }

    @Test
    @DisplayName("deriveInScope: proj 缺失/空串/null 项目集永不命中 (Set.of().contains(null) NPE 坑照防)")
    void deriveInScopeBoundaries() {
        Set<String> visible = Set.of("P1");
        assertThat(ScopeRules.deriveInScope(Map.of("proj", "P1"), visible)).isTrue();
        assertThat(ScopeRules.deriveInScope(Map.of("proj", "P2"), visible)).isFalse();
        assertThat(ScopeRules.deriveInScope(Map.of("proj", ""), visible)).isFalse();
        assertThat(ScopeRules.deriveInScope(Map.of("id", "SA4"), visible)).isFalse();
        assertThat(ScopeRules.deriveInScope(null, visible)).isFalse();
    }

    @Test
    @DisplayName("deriveInScopeAny (FA2 面 2): 记录形行走 RowProjView 自报 proj, 与 Map 行同判; 两不沾恒不命中")
    void deriveInScopeAnyRecordRows() {
        Set<String> visible = Set.of("P1");
        assertThat(ScopeRules.deriveInScopeAny(new StubRow("P1"), visible)).isTrue();
        assertThat(ScopeRules.deriveInScopeAny(new StubRow("P2"), visible)).isFalse();
        assertThat(ScopeRules.deriveInScopeAny(new StubRow(""), visible)).isFalse();
        // 两不沾形状 (无 Map 无 RowProjView 无 RowProjectIdsView) 恒不命中 —— 与旧 Map 链对无 proj 行同判
        assertThat(ScopeRules.deriveInScopeAny(new Object(), visible)).isFalse();
        assertThat(ScopeRules.deriveInScopeAny(null, visible)).isFalse();
    }

    @Test
    @DisplayName("deriveInScopeAny (T-304): projectIds 数组形行走 RowProjectIdsView 自报, 任一命中即在范围; 单值链照旧优先")
    void deriveInScopeAnyProjectIdsRows() {
        Set<String> visible = Set.of("P1");
        assertThat(ScopeRules.deriveInScopeAny(new IdsRow(List.of("P1")), visible)).isTrue();
        assertThat(ScopeRules.deriveInScopeAny(new IdsRow(List.of("P2", "P1")), visible)).isTrue();
        assertThat(ScopeRules.deriveInScopeAny(new IdsRow(List.of("P2")), visible)).isFalse();
        assertThat(ScopeRules.deriveInScopeAny(new IdsRow(List.of()), visible)).isFalse();
        assertThat(ScopeRules.deriveInScopeAny(new IdsRow(null), visible)).isFalse();
    }

    /** projectIds 数组形行替身 (生产形 = ContractView implements RowProjectIdsView, 合同↔项目多对多) */
    private record IdsRow(List<String> ids) implements RowProjectIdsView {
        @Override
        public List<String> rowProjectIds() {
            return ids;
        }
    }

    /** 记录形行替身 (生产形 = ArReceivableView / ArInvoiceView implements RowProjView) */
    private record StubRow(String proj) implements RowProjView {
        @Override
        public Object rowProj() {
            return proj;
        }
    }

    @Test
    @DisplayName("projectMineAny (FA2 面 4): 记录形 projects 行走 RowProjectView 自报四组名, 与 Map 行同判")
    void projectMineAnyRecordRows() {
        assertThat(ScopeRules.projectMineAny(projRow("赵一凡", List.of("孙晓"), "[]", "[]"), "赵一凡", FOUR_BASE)).isTrue();
        assertThat(ScopeRules.projectMineAny(projRow("沈枭雄", List.of("孙晓", "赵一凡"), "[]", "[]"), "赵一凡", FOUR_BASE)).isTrue();
        assertThat(ScopeRules.projectMineAny(projRow("", List.of(), "[\"赵一凡\"]", "[]"), "赵一凡", FOUR_BASE)).isTrue();
        assertThat(ScopeRules.projectMineAny(projRow("沈枭雄", List.of(), "[]", "[\"赵一凡\"]"), "赵一凡", FOUR_BASE)).isTrue();
        assertThat(ScopeRules.projectMineAny(projRow("沈枭雄", List.of(), "[]", "[]"), "赵一凡", FOUR_BASE)).isFalse();
        // 两不沾形状 (无 Map 无 RowProjectView) 恒不命中
        assertThat(ScopeRules.projectMineAny(new Object(), "赵一凡", FOUR_BASE)).isFalse();
        assertThat(ScopeRules.projectMineAny(null, "赵一凡", FOUR_BASE)).isFalse();
    }

    @Test
    @DisplayName("visibleProjectIds/selfNarrowed (FA2 面 4): 记录形行走 RowProjectView 自报, id 空/两不沾 party 不命中")
    void visibleAndSelfRecordRows() {
        assertThat(ScopeRules.visibleProjectIds(List.<Object>of(
                projRow("赵一凡", List.of(), "[]", "[]", ""), new Object()), "赵一凡", FOUR_BASE)).isEmpty();
        assertThat(ScopeRules.visibleProjectIds(List.<Object>of(
                projRow("赵一凡", List.of(), "[]", "[]", "P-1")), "赵一凡", FOUR_BASE)).containsExactly("P-1");
        assertThat((List<?>) ScopeRules.selfNarrowed("projects",
                List.of(projRow("", List.of(), "[]", "[]"), new ScopeRulesSelfRow("X",
                        new ScopeRules.People("", List.of(), "[]", "[]"), List.of())),
                "S-1")).hasSize(1);
        // 白名单外整键不发语义不动 (receivables 不在 SELF_PASS_KEYS)
        assertThat(ScopeRules.selfNarrowed("receivables", List.of(Map.of("sup", "S-1")), "S-1")).isNull();
    }

    @Test
    @DisplayName("selfNarrowed sup 双轨 (FA2 面 5): 记录形 settleApplies/settleBills 行走 RowSupView 自报, 与 Map 行同判")
    void selfNarrowedSupRecordRows() {
        // 记录形行 (生产形 = SettleApplyView/SettleBillView implements RowSupView): sup 命中裁留 / 不归属裁掉
        assertThat((List<?>) ScopeRules.selfNarrowed("settleApplies",
                List.<Object>of(new SupStubRow("S-1"), new SupStubRow("S-2"), new SupStubRow("")), "S-1"))
                .hasSize(1);
        assertThat((List<?>) ScopeRules.selfNarrowed("settleBills",
                List.<Object>of(new SupStubRow("S-1")), "S-1")).hasSize(1);
        assertThat((List<?>) ScopeRules.selfNarrowed("settleBills",
                List.<Object>of(new SupStubRow("S-2")), "S-1")).isEmpty();
        // Map 行照旧键查 (双轨存量面不动)
        assertThat((List<?>) ScopeRules.selfNarrowed("settleApplies",
                List.of(Map.of("sup", "S-1")), "S-1")).hasSize(1);
        // 两不沾形状 (无 Map 无 RowSupView) 恒不命中; reim 键白名单外整键不发语义不动
        assertThat((List<?>) ScopeRules.selfNarrowed("settleApplies",
                List.<Object>of(new Object()), "S-1")).isEmpty();
        assertThat(ScopeRules.selfNarrowed("reimbursements", List.of(new SupStubRow("S-1")), "S-1")).isNull();
    }

    /** 记录形 settle 行替身 (生产形 = SettleApplyView / SettleBillView implements RowSupView) */
    private record SupStubRow(String sup) implements RowSupView {
        @Override
        public Object rowSup() {
            return sup;
        }
    }

    /** 记录形 projects 行替身 (生产形 = ProjectRowView implements RowProjectView); parties 混形钉双轨 */
    private static ScopeRulesSelfRow projRow(String pm, List<String> pms, String members, String assistants) {
        return projRow(pm, pms, members, assistants, "");
    }

    private static ScopeRulesSelfRow projRow(String pm, List<String> pms, String members,
            String assistants, String id) {
        return new ScopeRulesSelfRow(id, new ScopeRules.People(pm, pms, members, assistants),
                List.of(new ScopeRulesSelfParty("S-1"), new Object()));
    }

    /** projects 行替身: parties 元素 = RowIdView party (命中) + 两不沾 party (恒不命中) */
    private record ScopeRulesSelfRow(String id, ScopeRules.People people, List<Object> parties)
            implements RowProjectView {

        @Override
        public ScopeRules.People rowPeople() {
            return people;
        }

        @Override
        public Object rowParties() {
            return parties;
        }

        @Override
        public Object rowId() {
            return id;
        }
    }

    private record ScopeRulesSelfParty(String sup) implements RowIdView {
        @Override
        public Object rowId() {
            return sup;
        }
    }

    @Test
    @DisplayName("visibleProjectIds: 命中行的 id 集; id 空/缺不入集")
    void visibleProjectIdsFromRows() {
        Set<String> visible = ScopeRules.visibleProjectIds(List.of(
                Map.of("id", "P1", "pm", "赵一凡", "members", List.of()),
                Map.of("id", "", "pm", "赵一凡", "members", List.of()),
                Map.of("pm", "赵一凡", "members", List.of()),
                Map.of("id", "P2", "pm", "沈枭雄", "members", List.of())), "赵一凡", FOUR_BASE);
        assertThat(visible).containsExactly("P1");
    }

    @Test
    @DisplayName("touchable/insertAllowed: all 角色 (或 null 角色) 恒 true —— 写闸不拦全量基线")
    void touchableSkipsAllScopeRoles() {
        assertThat(ScopeRules.touchable(people("沈枭雄", List.of()), ALL)).isTrue();
        assertThat(ScopeRules.touchable(null, null)).isTrue();
        assertThat(ScopeRules.insertAllowed(null, ALL)).isTrue();
    }

    @Test
    @DisplayName("touchable: mine 角色判项目行谓词; 目标项目行缺失 (null) 不命中 = 不可见即不存在")
    void touchableForMineRoles() {
        assertThat(ScopeRules.touchable(people("赵一凡", List.of("赵一凡")), MINE)).isTrue();
        assertThat(ScopeRules.touchable(people("沈枭雄", List.of("孙晓")), MINE)).isFalse();
        assertThat(ScopeRules.touchable(null, MINE)).isFalse();
        assertThat(ScopeRules.insertAllowed(people("沈枭雄", List.of()), MINE)).isFalse();
    }

    @Test
    @DisplayName("L6 (U04): 四组基线 mine 范围多认 pms 与 assistants —— 副负责人/助理不是成员也放行")
    void projectMineCoversPmsAndAssistants() {
        // 第二个项目负责人 (pms 里有、pm 单值只存首位)
        assertThat(ScopeRules.projectMine(row("沈枭雄", "[\"赵一凡\", \"钱明\"]", "[]", "[]"), "赵一凡", FOUR_BASE)).isTrue();
        // 项目助理 (既不是负责人也不是成员)
        assertThat(ScopeRules.projectMine(row("沈枭雄", "[]", "[\"孙晓\"]", "[\"赵一凡\"]"), "赵一凡", FOUR_BASE)).isTrue();
        // 商务负责人不并进来 (那是 U07/L2 的结算审批节点资格, 不是项目数据范围): 只有 bizOwners 命中 → 不命中
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄", "pms", "[]", "members", "[]",
                "assistants", "[]", "bizOwners", List.of("赵一凡")), "赵一凡", FOUR_BASE)).isFalse();
        // 四组名都不含 → 不命中
        assertThat(ScopeRules.projectMine(row("沈枭雄", "[\"钱明\"]", "[\"孙晓\"]", "[\"李四\"]"), "赵一凡", FOUR_BASE)).isFalse();
        // 写闸同一条判据 (读链与写闸共用, 改一处两边都变)
        assertThat(ScopeRules.touchable(new ScopeRules.People("沈枭雄", "[\"赵一凡\"]", "[]", "[]"), MINE)).isTrue();
        assertThat(ScopeRules.insertAllowed(new ScopeRules.People("沈枭雄", "[]", "[]", "[\"赵一凡\"]"), MINE)).isTrue();
    }

    @Test
    @DisplayName("ofProjection: 跨域 @Select 的 p 前缀键; 投影缺 pms/assistants 列时不炸、只少放行")
    void projectionRowShape() {
        Map<String, Object> legacy = Map.of("pid", 1L, "ppm", "沈枭雄", "pmembers", "[\"赵一凡\"]");
        assertThat(ScopeRules.touchable(ScopeRules.People.ofProjection(legacy), MINE)).isTrue();
        assertThat(ScopeRules.touchable(ScopeRules.People.ofProjection(
                Map.of("ppm", "沈枭雄", "passistants", "[\"赵一凡\"]")), MINE)).isTrue();
        assertThat(ScopeRules.touchable(ScopeRules.People.ofProjection(null), MINE)).isFalse();
    }

    @Test
    @DisplayName("载体脏值 (既非 List 也非 JSON 串, 如未 ::text 的 jsonb 对象) 一律不命中, 不抛异常")
    void dirtyCarrierNeverMatches() {
        Object pgObjectLike = new Object() {
            @Override
            public String toString() {
                return "[\"赵一凡\"]";
            }
        };
        assertThat(ScopeRules.touchable(
                new ScopeRules.People("沈枭雄", null, pgObjectLike, null), MINE)).isFalse();
    }

    @Test
    @DisplayName("knows: scope=mine 键必须被谓词表认识 (projects / DROP 名单 / projectScopeKeys)")
    void knowsGatesMineKeys() {
        Set<String> projKeys = Set.of("settleApplies", "receivables", "settleBills");
        assertThat(ScopeRules.knows("projects", projKeys)).isTrue();
        assertThat(ScopeRules.knows("settleApplies", projKeys)).isTrue();
        assertThat(ScopeRules.knows("settleBills", projKeys)).isTrue();
        assertThat(ScopeRules.knows("settleBills", Set.of("settleApplies"))).as("移出 DROP 后未进 projectScopeKeys 即不认").isFalse();
        assertThat(ScopeRules.knows("urgeLogs", projKeys)).isTrue();
        assertThat(ScopeRules.knows("suppliers", projKeys)).isFalse();
    }

    @Test
    @DisplayName("MINE_DROP_KEYS 逐键钉死: 批 4 登记表, 改名单必须过登记 (2026-12-17 只剩 urgeLogs)")
    void dropKeysPinned() {
        assertThat(ScopeRules.MINE_DROP_KEYS).containsExactly("urgeLogs");
    }

    /** 写闸入参简写: 只给 pm 与 members (pms/assistants 缺 = 库里还没落 V33 段① 的老行) */
    private static ScopeRules.People people(Object pm, Object members) {
        return new ScopeRules.People(pm, null, members, null);
    }

    /** bootstrap 行形状的四组名 (JSON 串载体, 与实体字段同型) */
    private static Map<String, Object> row(String pm, String pms, String members, String assistants) {
        return Map.of("pm", pm, "pms", pms, "members", members, "assistants", assistants);
    }
}
