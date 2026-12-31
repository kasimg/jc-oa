package com.jc.oa.common.permission;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 共用项目可见范围解析能力 {@link ProjectTabScopeRules} 纯单测：
 * 持有全量点 → 全量；否则按账号已持项目页签权限点求对应业务关系项目的并集；无项目页签点 → 空集。
 */
@Tag("data-safety")
class ProjectTabScopeRulesTest {

    private static final List<Map<String, Object>> PROJECTS = List.of(
            Map.of(
                    "id", "P-PM",
                    "pm", "张三",
                    "pms", List.of("李四"),
                    "bizOwner", "王五",
                    "bizOwners", List.of("赵六"),
                    "members", List.of("孙七"),
                    "assistants", List.of("周八")),
            Map.of(
                    "id", "P-BIZ",
                    "pm", "别人",
                    "pms", List.of(),
                    "bizOwner", "张三",
                    "bizOwners", "[\"钱九\"]",
                    "members", List.of(),
                    "assistants", List.of()),
            Map.of(
                    "id", "P-MEM",
                    "pm", "别人",
                    "pms", List.of(),
                    "bizOwner", "",
                    "bizOwners", List.of(),
                    "members", "[\"张三\"]",
                    "assistants", List.of()),
            Map.of(
                    "id", "P-AST",
                    "pm", "别人",
                    "pms", List.of(),
                    "bizOwner", "",
                    "bizOwners", List.of(),
                    "members", List.of(),
                    "assistants", List.of("张三")),
            Map.of(
                    "id", "P-PMS",
                    "pm", "别人",
                    "pms", "[\"张三\"]",
                    "bizOwner", "",
                    "bizOwners", List.of(),
                    "members", List.of(),
                    "assistants", List.of()),
            Map.of(
                    "id", "P-BIZS",
                    "pm", "别人",
                    "pms", List.of(),
                    "bizOwner", "别人",
                    "bizOwners", List.of("张三"),
                    "members", List.of(),
                    "assistants", List.of()),
            Map.of(
                    "id", "P-OTHER",
                    "pm", "他人",
                    "pms", List.of("无关"),
                    "bizOwner", "他人",
                    "bizOwners", List.of("无关"),
                    "members", List.of("无关"),
                    "assistants", List.of("无关")));

    @Test
    @DisplayName("持有 act:project.tab.all 时返回全量项目，单项目判定恒真（即使昵称为空）")
    void allTabReturnsEveryProject() {
        Set<String> held = Set.of(ProjectTabScopeRules.TAB_ALL);
        assertThat(ProjectTabScopeRules.hasAll(held)).isTrue();
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "", held))
                .containsExactly("P-PM", "P-BIZ", "P-MEM", "P-AST", "P-PMS", "P-BIZS", "P-OTHER");
        assertThat(ProjectTabScopeRules.matchesProject(null, null, held)).isTrue();
    }

    @Test
    @DisplayName("各单签只匹配对应业务关系（pm/pms、bizOwner/bizOwners、members、assistants）")
    void individualTabsMatchOnlyOwnRelation() {
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", Set.of(ProjectTabScopeRules.TAB_PM)))
                .containsExactly("P-PM", "P-PMS");
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", Set.of(ProjectTabScopeRules.TAB_BIZ)))
                .containsExactly("P-BIZ", "P-BIZS");
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", Set.of(ProjectTabScopeRules.TAB_MEMBER)))
                .containsExactly("P-MEM");
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", Set.of(ProjectTabScopeRules.TAB_ASSISTANT)))
                .containsExactly("P-AST");
    }

    @Test
    @DisplayName("持有多签时求对应业务关系项目的并集")
    void multipleTabsReturnUnion() {
        Set<String> held = Set.of(ProjectTabScopeRules.TAB_PM, ProjectTabScopeRules.TAB_BIZ, ProjectTabScopeRules.TAB_ASSISTANT);
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", held))
                .containsExactly("P-PM", "P-BIZ", "P-AST", "P-PMS", "P-BIZS");
    }

    @Test
    @DisplayName("无项目页签点或传入无关权限点时返回空集且单项目判定为假")
    void noProjectTabPointsReturnsEmpty() {
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", Set.of())).isEmpty();
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", null)).isEmpty();
        assertThat(ProjectTabScopeRules.visibleProjectIds(PROJECTS, "张三", Set.of("act:customer.tab.all"))).isEmpty();
        assertThat(ProjectTabScopeRules.matchesProject(ProjectTabScopeRules.ProjectPeople.ofRow(PROJECTS.get(0)), "张三", Set.of()))
                .isFalse();
        assertThat(ProjectTabScopeRules.matchesProject(ProjectTabScopeRules.ProjectPeople.ofRow(PROJECTS.get(0)), " ", Set.of(ProjectTabScopeRules.TAB_PM)))
                .isFalse();
    }

    @Test
    @DisplayName("写闸投影行 ofProjection 支持 p 前缀键与 JSON 字符串数组")
    void projectionRowMatchesForWriteGate() {
        Map<String, Object> proj = Map.of(
                "ppm", "负责人",
                "ppms", "[\"李四\"]",
                "pbizOwner", "王五",
                "pbizOwners", "[\"赵六\"]",
                "pmembers", "[\"孙七\"]",
                "passistants", "[\"周八\"]");
        ProjectTabScopeRules.ProjectPeople people = ProjectTabScopeRules.ProjectPeople.ofProjection(proj);
        assertThat(ProjectTabScopeRules.matchesProject(people, "负责人", Set.of(ProjectTabScopeRules.TAB_PM))).isTrue();
        assertThat(ProjectTabScopeRules.matchesProject(people, "李四", Set.of(ProjectTabScopeRules.TAB_PM))).isTrue();
        assertThat(ProjectTabScopeRules.matchesProject(people, "王五", Set.of(ProjectTabScopeRules.TAB_BIZ))).isTrue();
        assertThat(ProjectTabScopeRules.matchesProject(people, "赵六", Set.of(ProjectTabScopeRules.TAB_BIZ))).isTrue();
        assertThat(ProjectTabScopeRules.matchesProject(people, "孙七", Set.of(ProjectTabScopeRules.TAB_MEMBER))).isTrue();
        assertThat(ProjectTabScopeRules.matchesProject(people, "周八", Set.of(ProjectTabScopeRules.TAB_ASSISTANT))).isTrue();
        assertThat(ProjectTabScopeRules.matchesProject(people, "王五", Set.of(ProjectTabScopeRules.TAB_PM))).isFalse();
    }

    @Test
    @DisplayName("支持 RowProjectView 记录行（Map 之外的双轨取值）")
    void supportsRowProjectView() {
        RowProjectView row = new RowProjectView() {
            @Override
            public Object rowId() {
                return "P-VIEW";
            }

            @Override
            public ScopeRules.People rowPeople() {
                return new ScopeRules.People("张三", List.of(), List.of("李四"), List.of("王五"));
            }

            @Override
            public Object rowParties() {
                return List.of();
            }
        };
        assertThat(ProjectTabScopeRules.visibleProjectIds(List.of(row), "张三", Set.of(ProjectTabScopeRules.TAB_PM)))
                .containsExactly("P-VIEW");
        assertThat(ProjectTabScopeRules.visibleProjectIds(List.of(row), "李四", Set.of(ProjectTabScopeRules.TAB_MEMBER)))
                .containsExactly("P-VIEW");
        assertThat(ProjectTabScopeRules.visibleProjectIds(List.of(row), "王五", Set.of(ProjectTabScopeRules.TAB_ASSISTANT)))
                .containsExactly("P-VIEW");
        assertThat(ProjectTabScopeRules.visibleProjectIds(List.of(row), "李四", Set.of(ProjectTabScopeRules.TAB_PM)))
                .isEmpty();
    }
}
