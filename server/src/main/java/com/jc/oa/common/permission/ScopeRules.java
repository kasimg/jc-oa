package com.jc.oa.common.permission;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.base.handler.OaJsonb;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.jc.oa.common.base.OaTexts;
import java.util.function.Predicate;

/**
 * mine 行谓词表 (设计稿 §7, 批 4 落地) —— 行范围判定的唯一来源, 读链 (BootstrapNarrower ③④)
 * 与写闸 ({@link #touchable}) 共用同一份; SRC visibleKeys 戒律: 「两处各算一遍迟早会算出两个结果」。
 *
 * <p>本仓列形: 项目行 {@code pm} 是姓名串、{@code pms}/{@code members}/{@code assistants} 是显示名
 * JSON 数组 (后两列 V31 起, {@code pms}/{@code assistants} 随 V33 段①)。mine 判显示名不判账号 (SRC
 * memberHas 同款) —— 供应商账号昵称不在项目行内, self 角色遇 mine 键被同一谓词自然裁空,
 * 无需专门谓词 (§7「供应商账号一律不命中」)。</p>
 *
 * <p>【权限闸口】L6 (0924-01) + 数据域页签权限刀: {@code pm} 基线只认负责人组 (pm 等值 ∪ pms 含名),
 * 其余基线认 pm/pms/members/assistants 四组 (助理只在非 pm/members 时补一次放行); <b>不含商务负责人
 * (bizOwners)</b> (U07/L2 审批资格, 并进来 = 顺手给写权限); 单值 pm 与脏串仍按等值判不做子串。</p>
 *
 * <p>谓词全是纯函数 (入参 = 行原始值 + 显示名), 不读 Spring 上下文、可脱离容器单测 ——
 * 与本仓前端 src/biz/ 分层同一条理由。DROP 名单是行为层数据 (SRC Rbac.java MINE_ONLY 名单
 * 同族), 不进 policy: policy 只声明 scope=mine (有谓词可裁), 谓词种类在这里登记。</p>
 */
public final class ScopeRules {

    /** mine 角色整键不发的跨 PM 聚合键 (SRC :424; 2026-12-17 settleBills 移出改走 projectScopeKeys 项目并集裁行) */
    public static final List<String> MINE_DROP_KEYS = List.of(BootstrapKeys.URGE_LOGS);

    /** 项目主键读键: mine 谓词 = {@link #projectMine} 行裁; 其余 mine 键按 proj ∈ 可见项目集连带 */
    public static final String PROJECTS_KEY = BootstrapKeys.PROJECTS;

    private ScopeRules() {
    }

    /** 构造期闸消费: policy 里 scope=mine 的键必须被本类认识 (主键行裁 / DROP / projectScopeKeys 之一) */
    public static boolean knows(String key, Set<String> projectScopeKeys) {
        return PROJECTS_KEY.equals(key) || MINE_DROP_KEYS.contains(key) || projectScopeKeys.contains(key);
    }

    // ---------- 读链谓词 ----------

    /** 项目行 mine 谓词 Map 形适配 (base 判据见类注释); {@link #projectMineAny} 为其行形状不限版 */
    public static boolean projectMine(Map<String, Object> row, String nickname, String base) {
        return projectMineAny(row, nickname, base);
    }

    /** 项目行 mine 谓词 (行形状不限, FA2 面 4): Map 行走键读 / 记录行走 {@link RowProjectView} 自报 */
    public static boolean projectMineAny(Object row, String nickname, String base) {
        People people = peopleOf(row);
        return people != null && people.mine(nickname, base);
    }

    /** 行四组名双轨取值: Map 行走键读, 记录行走 {@link RowProjectView}; 两不沾 = null (不命中) */
    private static People peopleOf(Object row) {
        return row instanceof Map<?, ?> map ? People.ofRow(castMap(map)) : row instanceof RowProjectView view ? view.rowPeople() : null;
    }

    /** 衍生行谓词 Map 形适配: proj ∈ 可见项目集, 缺失/空串不命中; 行形状不限版见 {@link #deriveInScopeAny} */
    public static boolean deriveInScope(Map<String, Object> row, Set<String> visibleProjectIds) {
        return deriveInScopeAny(row, visibleProjectIds);
    }

    /** 衍生行谓词 (行形状不限, FA2 面 2): proj 双轨取值 (Map 行走 proj 键 / 记录行走 {@link RowProjView} 自报);
     *  单值不中且行报 projectIds 全集 ({@link RowProjectIdsView}, T-304 合同多对多) 则任一命中即在范围。 */
    public static boolean deriveInScopeAny(Object row, Set<String> visibleProjectIds) {
        String proj = plain(projOf(row));
        return !proj.isEmpty() ? visibleProjectIds.contains(proj)
                : row instanceof RowProjectIdsView view && view.rowProjectIds() != null
                        && view.rowProjectIds().stream().anyMatch(p -> visibleProjectIds.contains(plain(p)));
    }

    /** 可见项目 id 集 = projects 行集中 mine 命中行的 id (读链 ④ 的连带判据; 行形状不限, 面 4) */
    public static Set<String> visibleProjectIds(List<?> projectRows, String nickname, String base) {
        Set<String> out = new LinkedHashSet<>();
        if (projectRows == null) {
            return out;
        }
        for (Object row : projectRows) {
            if (projectMineAny(row, nickname, base)) {
                String id = plain(rowIdOf(row));
                if (!id.isEmpty()) {
                    out.add(id);
                }
            }
        }
        return out;
    }

    /** 行集过滤: List<Map> 逐行跑谓词产出新 List (不改入参); 非列表形状原样返回 */
    public static Object filterRows(Object rows, Predicate<Map<String, Object>> keep) {
        return filterRowsAny(rows, item -> item instanceof Map<?, ?> map && keep.test(castMap(map)));
    }

    /** 行集过滤 (行形状不限): List 逐行跑谓词产出新 List (不改入参); 非列表形状原样返回 */
    public static Object filterRowsAny(Object rows, Predicate<Object> keep) {
        if (!(rows instanceof List<?> list)) {
            return rows;
        }
        List<Object> out = new ArrayList<>();
        for (Object item : list) {
            if (keep.test(item)) {
                out.add(item);
            }
        }
        return out;
    }

    // ---------- supplier self 白名单 (, SRC Rbac.java:429-443) ----------

    /**
     * supplier 视角仍原样下发的键 (SRC 白名单注释照搬: 消息本就按接收人隔离 (serverFiltered);
     * 字典是界面用的枚举; workflows 是结算审批链定义 —— 供应商自己是链上一个节点,
     * 不给他这张表, 他那一步该点什么按钮就算不出来。三张都不含别家数据)。
     * 白名单方向 = 未枚举键一律整键不发 (SRC default -&gt; List.of: scope=self 面对外部公司, 默认整表下发就是新加一张表多一个泄露面)。
     */
    public static final List<String> SELF_PASS_KEYS = List.of(
            BootstrapKeys.PROJECTS, BootstrapKeys.SUPPLIERS, BootstrapKeys.SETTLE_APPLIES, BootstrapKeys.SETTLE_BILLS,
            BootstrapKeys.MESSAGES, BootstrapKeys.DICT, BootstrapKeys.BIZ_TIMELINE, BootstrapKeys.SETTLE_SUPPLIER_BALANCES);

    /**
     * supplier/self 行级白名单: 行内归属判据逐键落, 其余整键不发 (返回 null)。
     * 判据全部是纯行内函数 —— projects 的 parties 本就由 prj_pricing.supplier_id 实查分组
     * (ProjectQueryService), 不在收窄链上二次查库。
     *
     * <p>urgeLogs 2026-12-22 读面收口 (门户流程节点收口 §3.3): 催办留痕是内部动作面, 移出
     * 白名单 —— 供应商整键不发 (rows=null), 不再按 pm 谓词放行。</p>
     *
     * <p>sidCode 空串 (理论不达, 调用侧 sid 非空才进来) 时全部行谓词恒不命中, 白名单键也发空集
     * —— 与「白名单方向」同一安全侧。</p>
     */
    @SuppressWarnings("unchecked")
    public static Object selfNarrowed(String key, Object rows, String sidCode) {
        return switch (key) {
            case BootstrapKeys.PROJECTS -> filterRowsAny(rows, row -> partiesHas(row, sidCode));
            // suppliers 行 FA2 面 1 起为记录形直出: id 走 RowIdView 双轨取值 (Map 行照旧键查)
            case BootstrapKeys.SUPPLIERS -> filterRowsAny(rows, row -> sidCode.equals(plain(rowIdOf(row))));
            case BootstrapKeys.SETTLE_APPLIES, BootstrapKeys.SETTLE_BILLS ->
                    filterRowsAny(rows, row -> sidCode.equals(plain(supOf(row))));
            case BootstrapKeys.BIZ_TIMELINE, BootstrapKeys.SETTLE_SUPPLIER_BALANCES ->
                    filterRowsAny(rows, row -> sidCode.equals(plain(supOf(row))));
            case BootstrapKeys.MESSAGES, BootstrapKeys.DICT -> rows;
            default -> null;
        };
    }

    /** 行主键双轨取值: Map 行走 id 键 (存量), 记录行走 {@link RowIdView} 自报; 两不沾 = 不命中 */
    private static Object rowIdOf(Object row) {
        if (row instanceof Map<?, ?> map) {
            return map.get(PermissionConstants.KEY_ID);
        }
        return row instanceof RowIdView view ? view.rowId() : null;
    }

    /** 行 proj 双轨取值: Map 行走 proj 键 (存量), 记录行走 {@link RowProjView} 自报; 两不沾 = 不命中 */
    private static Object projOf(Object row) {
        if (row instanceof Map<?, ?> map) {
            return map.get(PermissionConstants.KEY_PROJ);
        }
        return row instanceof RowProjView view ? view.rowProj() : null;
    }

    /** 行 sup 双轨取值 (FA2 面 5): Map 行走 sup 键 (存量), 记录行走 {@link RowSupView} 自报; 两不沾 = 不命中 */
    private static Object supOf(Object row) {
        return row instanceof Map<?, ?> map ? map.get(PermissionConstants.KEY_SUP)
                : row instanceof RowSupView view ? view.rowSup() : null;
    }

    /**
     * projects 行 parties 任一 sup 命中档案编号 (FA2 面 4 起行形状不限: 行双轨取 parties 段,
     * party 元素 sup 双轨取值 —— Map 行走 sup 键 / 记录行走 {@link RowIdView} 自报)。
     */
    private static boolean partiesHas(Object row, String sidCode) {
        if (!(partiesOf(row) instanceof List<?> list)) {
            return false;
        }
        for (Object item : list) {
            Object sup = item instanceof Map<?, ?> party ? party.get(PermissionConstants.KEY_SUP)
                    : item instanceof RowIdView view ? view.rowId() : null;
            if (sidCode.equals(plain(sup))) {
                return true;
            }
        }
        return false;
    }

    /** 行 parties 段双轨取值: Map 行走键读 (存量), 记录行走 {@link RowProjectView} 自报 */
    private static Object partiesOf(Object row) {
        return row instanceof Map<?, ?> map ? map.get(PermissionConstants.KEY_PARTIES)
                : row instanceof RowProjectView view ? view.rowParties() : null;
    }

    // ---------- 写闸 (设计稿 §6-②: 判据与读链同一份) ----------

    /**
     * canTouch: 库内现值行在不在该角色范围 (改已有行前判)。all 角色恒 true;
     * mine/self 角色判项目行谓词 —— 不可见 = 不存在, 调用方抛各域 NOT_FOUND
     * (不用 403: SRC 白名单方向, 行对你不存在, 不给枚举探子回话)。
     */
    public static boolean touchable(People people, RoleView role) {
        if (role == null || PermissionPolicy.SCOPE_ALL.equals(role.scope())) {
            return true;
        }
        return people != null && people.mine(role.nickname(), role.base());
    }

    /**
     * insertAllowed: 假想插入行跑同一读过滤器 (§6: 只查「改」不查「增」= 凭空造单口子)。
     * 新行的目标项目行必须落在写入者范围内; 键缺失 (null 项目行) 不命中 —— 与读侧
     * 「proj 空不命中」同一边: 发一张自己永远看不见的单不是合法业务。
     */
    public static boolean insertAllowed(People people, RoleView role) {
        return touchable(people, role);
    }

    // ---------- 内部件 ----------

    /**
     * 项目行上「谁算这个项目的人」的四组名 (V33 段① 后): 单值 pm + pms/members/assistants 三组数组。
     * 载体三形态都容忍 —— List (bootstrap 行) / JSON 串 (实体字段与 ::text 投影) / 其他 (脏值不命中)。
     *
     * <p>投影侧的 JSONB 列一律 {@code ::text} (见 SettleProjectMapper / ReimProjectMapper): 驱动对
     * jsonb 直出的 {@code PGobject} 既不是 List 也不是 String, 漏写 cast 时这一组名<b>恒不命中</b>
     * —— 静默把成员/助理关在结算·报销写闸外, 不报错也不留痕。</p>
     */
    public record People(Object pm, Object pms, Object members, Object assistants) {

        /** bootstrap 行 (无前缀键 pm/pms/members/assistants) */
        public static People ofRow(Map<String, Object> row) {
            return row == null ? new People(null, null, null, null)
                    : new People(row.get(PermissionConstants.KEY_PM), row.get(PermissionConstants.KEY_PMS),
                            row.get(PermissionConstants.KEY_MEMBERS), row.get(PermissionConstants.KEY_ASSISTANTS));
        }

        /** 跨域只读 @Select 投影行 (带 p 前缀键 ppm/ppms/pmembers/passistants) */
        public static People ofProjection(Map<String, Object> row) {
            return row == null ? new People(null, null, null, null)
                    : new People(row.get(PermissionConstants.KEY_PPM), row.get(PermissionConstants.KEY_PPMS),
                            row.get(PermissionConstants.KEY_PMEMBERS), row.get(PermissionConstants.KEY_PASSISTANTS));
        }

        /** 命中判定: pm 基线只认负责人组 (pm 等值 ∪ pms 含名); 其余基线认 pm/pms/members/assistants 四组;
         *  空显示名恒不命中 */
        public boolean mine(String nickname, String base) {
            if (!OaTexts.hasText(nickname)) {
                return false;
            }
            if (nickname.equals(plain(pm)) || memberNames(pms).contains(nickname)) {
                return true;
            }
            if (PermissionConstants.BASE_PM.equals(base)) {
                return false;
            }
            return memberNames(members).contains(nickname)
                    || memberNames(assistants).contains(nickname);
        }
    }

    /** members 载体归一: List 原样 / JSON 串解析 / 其他脏值 = 空集 (解析失败同样不命中, 不白屏) */
    private static Set<String> memberNames(Object members) {
        if (members instanceof List<?> list) {
            return namesOf(list);
        }
        if (members instanceof String text && !text.isBlank()) {
            try {
                return namesOf(OaJsonb.mapper().readValue(text, List.class));
            } catch (Exception ignored) {
                return Set.of(); // swallow-ok: JSONB 脏值解析失败 = 空集不命中, 不白屏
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
