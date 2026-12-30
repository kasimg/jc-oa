package com.jc.oa.permission;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RowProjectView;
import com.jc.oa.common.permission.ScopeRules;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * mine 谓词的基线分档单测 (docs/任务计划-数据域页签权限-2026-12-17.md §3.2):
 * pm 基线只认负责人组 (pm/pms), employee/pa 保持四组; 读链 / 写闸 / 连带同判; 空昵称恒不命中。
 */
@Tag("data-safety")
class ScopeRulesBaseTest {

    private static final String BASE_PM = "pm";
    private static final String BASE_EMPLOYEE = "employee";
    private static final RoleView PM_MINE = new RoleView("pm", BASE_PM, false, "mine", List.of(), "赵一凡");
    private static final RoleView EMPLOYEE_MINE =
            new RoleView("employee", BASE_EMPLOYEE, false, "mine", List.of(), "赵一凡");
    private static final RoleView PA_MINE = new RoleView("pa", BASE_EMPLOYEE, false, "mine", List.of(), "赵一凡");

    @Test
    @DisplayName("pm 基线只认负责人组 pm/pms; employee/pa 保持四组含成员/助理")
    void pmBaselineOnlyOwnerGroup() {
        Map<String, Object> pmsRow = row("沈枭雄", "[\"赵一凡\", \"钱明\"]", "[]", "[]");
        Map<String, Object> memberRow = row("沈枭雄", "[]", "[\"赵一凡\"]", "[]");
        Map<String, Object> assistantRow = row("沈枭雄", "[]", "[\"孙晓\"]", "[\"赵一凡\"]");
        assertThat(ScopeRules.projectMine(pmsRow, "赵一凡", BASE_PM)).isTrue();
        assertThat(ScopeRules.projectMine(memberRow, "赵一凡", BASE_PM)).isFalse();
        assertThat(ScopeRules.projectMine(assistantRow, "赵一凡", BASE_PM)).isFalse();
        assertThat(ScopeRules.projectMine(pmsRow, "赵一凡", BASE_EMPLOYEE)).isTrue();
        assertThat(ScopeRules.projectMine(memberRow, "赵一凡", BASE_EMPLOYEE)).isTrue();
        assertThat(ScopeRules.projectMine(assistantRow, "赵一凡", BASE_EMPLOYEE)).isTrue();
        // 商务负责人不并进任何基线的项目数据域
        Map<String, Object> bizOnly = Map.of("pm", "沈枭雄", "pms", "[]", "members", "[]",
                "assistants", "[]", "bizOwners", List.of("赵一凡"));
        assertThat(ScopeRules.projectMine(bizOnly, "赵一凡", BASE_PM)).isFalse();
        assertThat(ScopeRules.projectMine(bizOnly, "赵一凡", BASE_EMPLOYEE)).isFalse();
        // 脏 pm 连串仍按等值判不做子串
        assertThat(ScopeRules.projectMine(row("沈枭雄白慧娟", "[]", "[]", "[]"), "沈枭雄", BASE_PM)).isFalse();
    }

    @Test
    @DisplayName("record 行 (RowProjectView) 与 JSON 串载体同判: pm 只认负责人组, employee 四组")
    void recordAndJsonCarrierFollowBase() {
        RowProjectView members = new Row("P-1", new ScopeRules.People("沈枭雄", List.of(), "[\"赵一凡\"]", "[]"));
        RowProjectView assistants = new Row("P-2", new ScopeRules.People("沈枭雄", List.of(), "[]", "[\"赵一凡\"]"));
        assertThat(ScopeRules.projectMineAny(members, "赵一凡", BASE_PM)).isFalse();
        assertThat(ScopeRules.projectMineAny(assistants, "赵一凡", BASE_PM)).isFalse();
        assertThat(ScopeRules.projectMineAny(members, "赵一凡", BASE_EMPLOYEE)).isTrue();
        assertThat(ScopeRules.projectMineAny(assistants, "赵一凡", BASE_EMPLOYEE)).isTrue();
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄", "members", "[\"赵一凡\"]"), "赵一凡", BASE_PM)).isFalse();
        assertThat(ScopeRules.projectMine(Map.of("pm", "沈枭雄", "members", "[\"赵一凡\"]"), "赵一凡",
                BASE_EMPLOYEE)).isTrue();
    }

    @Test
    @DisplayName("读链连带 visibleProjectIds 与项目行裁同判据 (pm 不收成员项目, employee 收)")
    void visibleProjectIdsFollowSameBase() {
        List<Map<String, Object>> rows = List.of(
                Map.of("id", "P1", "pm", "赵一凡", "members", List.of()),
                Map.of("id", "P2", "pm", "沈枭雄", "members", List.of("赵一凡")),
                Map.of("id", "P3", "pm", "沈枭雄", "assistants", List.of("赵一凡")));
        Set<String> pm = ScopeRules.visibleProjectIds(rows, "赵一凡", BASE_PM);
        Set<String> employee = ScopeRules.visibleProjectIds(rows, "赵一凡", BASE_EMPLOYEE);
        Set<String> pa = ScopeRules.visibleProjectIds(rows, "赵一凡", PA_MINE.base());
        assertThat(pm).containsExactly("P1");
        assertThat(employee).containsExactly("P1", "P2", "P3");
        assertThat(pa).isEqualTo(employee);
    }

    @Test
    @DisplayName("写闸 touchable/insertAllowed 与读链同判据: 成员/助理 pm 不放行, employee/pa 放行")
    void writeGateFollowsSameBase() {
        ScopeRules.People memberOnly = new ScopeRules.People("沈枭雄", "[]", "[\"赵一凡\"]", "[]");
        ScopeRules.People assistantOnly = new ScopeRules.People("沈枭雄", "[]", "[]", "[\"赵一凡\"]");
        ScopeRules.People pmsOnly = new ScopeRules.People("沈枭雄", "[\"赵一凡\"]", "[]", "[]");
        assertThat(ScopeRules.touchable(memberOnly, PM_MINE)).isFalse();
        assertThat(ScopeRules.insertAllowed(assistantOnly, PM_MINE)).isFalse();
        assertThat(ScopeRules.touchable(pmsOnly, PM_MINE)).isTrue();
        assertThat(ScopeRules.touchable(memberOnly, EMPLOYEE_MINE)).isTrue();
        assertThat(ScopeRules.insertAllowed(assistantOnly, EMPLOYEE_MINE)).isTrue();
        assertThat(ScopeRules.touchable(assistantOnly, PA_MINE)).isTrue();
        assertThat(ScopeRules.insertAllowed(pmsOnly, PA_MINE)).isTrue();
    }

    @Test
    @DisplayName("空昵称恒不命中 (pm/employee 基线同判)")
    void blankNicknameNeverMatches() {
        ScopeRules.People people = new ScopeRules.People("", "[\"\"]", "[]", "[]");
        assertThat(people.mine("", BASE_PM)).isFalse();
        assertThat(people.mine("", BASE_EMPLOYEE)).isFalse();
        assertThat(people.mine(null, BASE_EMPLOYEE)).isFalse();
        assertThat(new ScopeRules.People("赵一凡", null, null, null).mine(" ", BASE_PM)).isFalse();
        assertThat(ScopeRules.projectMineAny(new Row("P", new ScopeRules.People("赵一凡", null, null, null)),
                "", BASE_EMPLOYEE)).isFalse();
    }

    private static Map<String, Object> row(String pm, String pms, String members, String assistants) {
        return Map.of("pm", pm, "pms", pms, "members", members, "assistants", assistants);
    }

    private record Row(String id, ScopeRules.People people) implements RowProjectView {
        @Override
        public ScopeRules.People rowPeople() {
            return people;
        }

        @Override
        public Object rowParties() {
            return List.of();
        }

        @Override
        public Object rowId() {
            return id;
        }
    }
}
