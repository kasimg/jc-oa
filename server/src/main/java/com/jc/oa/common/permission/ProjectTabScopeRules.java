package com.jc.oa.common.permission;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 共用项目可见范围解析能力（ADR 0027 扩展阶段基础设施）。
 *
 * <p>判定规则完全由「账号当前持有的项目页签权限点」与「项目业务关系字段」驱动，不读角色级 {@code scope}/{@code base}：
 * <ul>
 *   <li>持有 {@link #TAB_ALL}（{@code act:project.tab.all}）→ 全量项目；</li>
 *   <li>否则按已持有的 {@link #TAB_PM} / {@link #TAB_BIZ} / {@link #TAB_MEMBER} / {@link #TAB_ASSISTANT}
 *       求对应业务关系项目的并集（匹配 {@code pm/pms}、{@code bizOwner/bizOwners}、{@code members}、{@code assistants}）；</li>
 *   <li>无任何项目页签权限点 → 空集 / 单项目判定为 {@code false}。</li>
 * </ul>
 * </p>
 *
 * <p>本类全部为纯函数，不依赖 Spring 上下文或 {@code ..service..}，供读链与写闸（如项目编辑、日报、回收、预测、结算申请、商务退回）同源复用。</p>
 */
public final class ProjectTabScopeRules {

    public static final String TAB_PM = "act:project.tab.pm";
    public static final String TAB_BIZ = "act:project.tab.biz";
    public static final String TAB_MEMBER = "act:project.tab.member";
    public static final String TAB_ASSISTANT = "act:project.tab.assistant";
    public static final String TAB_ALL = "act:project.tab.all";

    public static final Set<String> ALL_POINTS = Set.of(TAB_PM, TAB_BIZ, TAB_MEMBER, TAB_ASSISTANT, TAB_ALL);

    private static final String KEY_BIZ_OWNER = "bizOwner";
    private static final String KEY_BIZ_OWNERS = "bizOwners";
    private static final String KEY_PBIZ_OWNER = "pbizOwner";
    private static final String KEY_PBIZ_OWNERS = "pbizOwners";

    private ProjectTabScopeRules() {
    }

    /** 是否持有项目全量页签权限点（调用方可据此短路过滤）。 */
    public static boolean hasAll(Set<String> heldPoints) {
        return heldPoints != null && heldPoints.contains(TAB_ALL);
    }

    /**
     * 计算当前账号在给定项目行集合下的可见项目 id 集合。
     *
     * <p>持有 {@link #TAB_ALL} 时返回全部非空项目 id；无任何项目页签权限点时返回空集；
     * 否则按已持有的个人签求对应业务关系项目的并集。</p>
     */
    public static Set<String> visibleProjectIds(List<?> projectRows, String nickname, Set<String> heldPoints) {
        Set<String> out = new LinkedHashSet<>();
        if (projectRows == null || projectRows.isEmpty() || heldPoints == null || heldPoints.isEmpty()) {
            return out;
        }
        boolean all = hasAll(heldPoints);
        if (!all && !hasAnyPersonalTab(heldPoints)) {
            return out;
        }
        for (Object row : projectRows) {
            if (all || matchesRow(row, nickname, heldPoints)) {
                String id = plain(rowIdOf(row));
                if (!id.isEmpty()) {
                    out.add(id);
                }
            }
        }
        return out;
    }

    /** 单项目行判定（支持 Map 行与 {@link RowProjectView} 记录行）。 */
    public static boolean matchesRow(Object row, String nickname, Set<String> heldPoints) {
        if (heldPoints == null || heldPoints.isEmpty()) {
            return false;
        }
        if (hasAll(heldPoints)) {
            return true;
        }
        ProjectPeople people = projectPeopleOf(row);
        return matchesProject(people, nickname, heldPoints);
    }

    /**
     * 单项目业务关系判定（供写闸与读链同源复用）。
     *
     * <p>持有 {@link #TAB_ALL} 时恒返回 {@code true}（即使 {@code people} 或 {@code nickname} 为空）；
     * 无项目页签点、{@code people == null} 或 {@code nickname} 为空时返回 {@code false}。</p>
     */
    public static boolean matchesProject(ProjectPeople people, String nickname, Set<String> heldPoints) {
        if (heldPoints == null || heldPoints.isEmpty()) {
            return false;
        }
        if (hasAll(heldPoints)) {
            return true;
        }
        if (people == null || !OaTexts.hasText(nickname)) {
            return false;
        }
        String nick = OaTexts.trim(nickname);
        if (heldPoints.contains(TAB_PM)
                && (nick.equals(plain(people.pm())) || memberNames(people.pms()).contains(nick))) {
            return true;
        }
        if (heldPoints.contains(TAB_BIZ)
                && (nick.equals(plain(people.bizOwner())) || memberNames(people.bizOwners()).contains(nick))) {
            return true;
        }
        if (heldPoints.contains(TAB_MEMBER) && memberNames(people.members()).contains(nick)) {
            return true;
        }
        return heldPoints.contains(TAB_ASSISTANT) && memberNames(people.assistants()).contains(nick);
    }

    private static boolean hasAnyPersonalTab(Set<String> heldPoints) {
        return heldPoints.contains(TAB_PM)
                || heldPoints.contains(TAB_BIZ)
                || heldPoints.contains(TAB_MEMBER)
                || heldPoints.contains(TAB_ASSISTANT);
    }

    private static ProjectPeople projectPeopleOf(Object row) {
        if (row instanceof Map<?, ?> map) {
            return ProjectPeople.ofRow(castMap(map));
        }
        if (row instanceof RowProjectView view) {
            return view.rowProjectPeople();
        }
        return null;
    }

    private static Object rowIdOf(Object row) {
        if (row instanceof Map<?, ?> map) {
            return map.get(PermissionConstants.KEY_ID);
        }
        return row instanceof RowIdView view ? view.rowId() : null;
    }

    /**
     * 项目上 4 类业务关系的完整人员快照（较 {@link ScopeRules.People} 补充 {@code bizOwner}/{@code bizOwners}）。
     * 载体兼容 List 与 JSON 字符串数组。
     */
    public record ProjectPeople(
            Object pm, Object pms,
            Object bizOwner, Object bizOwners,
            Object members, Object assistants) {

        /** 列表/行 Map（无前缀键 pm/pms/bizOwner/bizOwners/members/assistants）。 */
        public static ProjectPeople ofRow(Map<String, Object> row) {
            return row == null ? new ProjectPeople(null, null, null, null, null, null)
                    : new ProjectPeople(
                            row.get(PermissionConstants.KEY_PM),
                            row.get(PermissionConstants.KEY_PMS),
                            row.get(KEY_BIZ_OWNER),
                            row.get(KEY_BIZ_OWNERS),
                            row.get(PermissionConstants.KEY_MEMBERS),
                            row.get(PermissionConstants.KEY_ASSISTANTS));
        }

        /** 跨域只读 SQL 投影 Map（带 p 前缀键 ppm/ppms/pbizOwner/pbizOwners/pmembers/passistants）。 */
        public static ProjectPeople ofProjection(Map<String, Object> row) {
            return row == null ? new ProjectPeople(null, null, null, null, null, null)
                    : new ProjectPeople(
                            row.get(PermissionConstants.KEY_PPM),
                            row.get(PermissionConstants.KEY_PPMS),
                            row.get(KEY_PBIZ_OWNER),
                            row.get(KEY_PBIZ_OWNERS),
                            row.get(PermissionConstants.KEY_PMEMBERS),
                            row.get(PermissionConstants.KEY_PASSISTANTS));
        }

        /** 由旧 4 组 {@link ScopeRules.People} 桥接（无商务负责人字段时置空）。 */
        public static ProjectPeople ofPeople(ScopeRules.People people) {
            return people == null ? new ProjectPeople(null, null, null, null, null, null)
                    : new ProjectPeople(people.pm(), people.pms(), null, null, people.members(), people.assistants());
        }
    }

    private static Set<String> memberNames(Object members) {
        if (members instanceof List<?> list) {
            return namesOf(list);
        }
        if (members instanceof String text && !text.isBlank()) {
            try {
                return namesOf(OaJsonb.mapper().readValue(text, List.class));
            } catch (Exception ignored) {
                return Set.of(); // swallow-ok: JSONB 脏值解析失败 = 空集不命中
            }
        }
        return Set.of();
    }

    private static Set<String> namesOf(List<?> list) {
        Set<String> out = new LinkedHashSet<>();
        for (Object item : list) {
            String name = plain(item);
            if (!name.isEmpty()) {
                out.add(name);
            }
        }
        return out;
    }

    private static String plain(Object value) {
        return value == null ? EMPTY : OaTexts.trim(value.toString());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }
}
