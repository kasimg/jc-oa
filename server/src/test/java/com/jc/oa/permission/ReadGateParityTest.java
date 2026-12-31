package com.jc.oa.permission;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.annotation.Masked;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ReadGate 对拍 (B1a 立钉, B9b 聚合壳退役后翻面对拍对象): 同一身份同一键, 读端点闸
 * {@link ReadGate#page} 组装的壳 rows 与窄化内核 {@code narrowOne} 直调输出逐字节一致 ——
 * page 只是「④ 判据装载 + 出壳」的薄组装, 不许在组装层长出第二套判定; hiddenColumns 同测
 * (键 = readKey 单键, 无隐藏列 = 键缺省)。
 *
 * <p>纯函数级: 不起 Spring、不连库 (链输入 = tables/RoleView 两个值, BootstrapNarrowerTest 同款);
 * 分支覆盖 ①readRoles 白名单 ②denyBases ③projects mine 行裁 ④projectScopeKeys 连带
 * ⑦serverFiltered + supplier self 白名单 + 不可读键 + 无身份。聚合期的「narrow 全表对拍」
 * 已随聚合壳退役, 全表组合语义由 {@link NarrowForTests} + 金矩阵承载。</p>
 */
class ReadGateParityTest {

    private static final ObjectMapper M = new ObjectMapper();

    /** 端点壳演示形 (B2+ 各域 record 挂 @PolicyKey 后自成壳; 对拍轨用最素形状) */
    record ParityOut(Object rows, Map<String, List<String>> hiddenColumns) {
    }

    @Test
    @DisplayName("每键 × 每身份: 壳 rows ≡ narrowOne 直调 (逐字节), 壳 hiddenColumns 键 = readKey 单键切片")
    void shellRowsAndHiddenColumnsMatchAggregateNarrowingByteForByte() throws Exception {
        // policy 覆盖全部窄化分支: customers=denyBases / projects=mine 主键行裁 / contracts=mine 连带 /
        // settleBills=projectScopeKeys 连带 / messages=serverFiltered / DICT=readRoles 名单外 / suppliers=self 白名单键
        PermissionPolicy policy = new PermissionPolicy("""
                {"readAcl":{
                    "customers":{"readRoles":["*"],"denyBases":["employee"],"scope":"all"},
                    "projects":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "contracts":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "settleBills":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "messages":{"readRoles":["*"],"denyBases":[],"scope":"serverFiltered"},
                    "DICT":{"readRoles":["admin"],"denyBases":[],"scope":"all"}},
                 "writeAcl":{},
                 "fieldAcl":{"customers":{"hide":["phone"],"mask":[],"visible":[]}},
                 "moneyExempt":[],
                 "projectScopeKeys":["contracts", "settleBills"]}""");
        BootstrapNarrower narrower = new BootstrapNarrower(policy);
        // 行源与各域端点同源语义: 单测里即 tables.projects 本体
        Map<String, Object> tables = tables();
        ProjectRowsSource rowsSource = () -> cast(tables.get("projects"));
        ReadGate gate = new ReadGate(narrower, rowsSource);

        for (RoleView role : List.of(
                view("admin", "all", null),
                view("pm", "mine", "赵一凡"),
                view("employee", "all", null),
                view("supplier", "self", null))) {
            for (String key : tables.keySet()) {
                ParityOut shell = gate.page(key, tables.get(key), role, ParityOut::new);
                Object direct = narrower.narrowOne(key, tables.get(key), role,
                        ScopeRules.visibleProjectIds(cast(tables.get("projects")), role.nickname(), role.base()));
                // 「整键不发」两侧同形: narrowOne null ⇔ 壳 rows=null
                assertThat(json(shell.rows())).as("rows 对拍 (%s × %s)", role.base(), key)
                        .isEqualTo(json(direct));
                assertThat(shell.hiddenColumns())
                        .as("hiddenColumns 对拍 (%s × %s)", role.base(), key)
                        .isEqualTo(narrower.hiddenColumns(Set.of(key), role));
            }
        }
    }

    /**
     * K2 详情单行对拍 (读模型三刀第二刀, 立项 §五主风险): 「全量行集喂入 → 窄化 → 取目标行」
     * vs 「{@code List.of(目标行)} 残集过同一 ReadGate」逐字节比对。等价判据在链结构上可读:
     * ④ 连带判据 visibleProjects 由 ReadGate 恒取全量行源 (ProjectRowsSource) 计算, 与入参行集
     * 无关; 行谓词 (projectMineAny / partiesHas / deriveInScopeAny) 全是纯行内函数, 无跨行耦合;
     * hiddenColumns 只吃 键×身份。对拍钉死这两条 —— 端点据此走「残集直通」省 CPU, 链上将来
     * 长出任何跨行判据时此处先红。
     */
    @Test
    @DisplayName("K2 单行对拍: 全量喂入窄化取目标行 ≡ List.of(目标行) 残集过闸 (逐字节)")
    void singleRowResidualPassMatchesFullNarrowThenPick() throws Exception {
        PermissionPolicy policy = new PermissionPolicy("""
                {"readAcl":{
                    "projects":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "contracts":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "messages":{"readRoles":["*"],"denyBases":[],"scope":"serverFiltered"}},
                 "writeAcl":{},"fieldAcl":{},"moneyExempt":[],
                 "projectScopeKeys":["contracts"]}""");
        BootstrapNarrower narrower = new BootstrapNarrower(policy);
        Map<String, Object> tables = tables();
        ProjectRowsSource rowsSource = () -> cast(tables.get("projects"));
        ReadGate gate = new ReadGate(narrower, rowsSource);
        for (RoleView role : List.of(
                view("admin", "all", null),
                view("pm", "mine", "赵一凡"),
                view("supplier", "self", null))) {
            for (String key : List.of("projects", "contracts", "messages")) {
                for (Object target : cast(tables.get(key))) {
                    Object targetId = castMap(target).get("id");
                    // A 路: 全量喂入 → 窄化 → 取目标行 (行集里找不到 = 不可见)
                    ParityOut full = gate.page(key, tables.get(key), role, ParityOut::new);
                    String picked = singleRowBytes(full.rows(), targetId);
                    // B 路: 残集过同一 ReadGate (K2 单行端点形状)
                    ParityOut residual = gate.page(key, List.of(target), role, ParityOut::new);
                    assertThat(singleRowBytes(residual.rows(), targetId))
                            .as("单行残集对拍 (%s × %s × %s)", role.base(), key, targetId)
                            .isEqualTo(picked);
                    assertThat(residual.hiddenColumns())
                            .as("hiddenColumns 与行集无关 (%s × %s)", role.base(), key)
                            .isEqualTo(full.hiddenColumns());
                }
            }
        }
    }

    /** 单行对拍口径: 窄化输出归一成「目标行字节 | ABSENT」—— null (整键不发) 与空列表同为
     *  不可见, 端点把两种不可见折同一句 PRJ-0001 (ScopeRules 白名单方向, 不给枚举探子第二句回话) */
    private static String singleRowBytes(Object narrowedRows, Object targetId) throws Exception {
        if (!(narrowedRows instanceof List<?> list)) {
            return "ABSENT";
        }
        for (Object row : list) {
            if (targetId.equals(castMap(row).get("id"))) {
                return json(row);
            }
        }
        return "ABSENT";
    }

    @Test
    @DisplayName("无身份 (null role): 壳 rows=null 且 hiddenColumns 空 —— 解析失败不能变成放行")
    void nullRoleYieldsNothingOnBothTracks() {
        PermissionPolicy policy = new PermissionPolicy("""
                {"readAcl":{"customers":{"readRoles":["*"],"denyBases":[],"scope":"all"}},
                 "writeAcl":{},"moneyExempt":[],"projectScopeKeys":[]}""");
        BootstrapNarrower narrower = new BootstrapNarrower(policy);
        Map<String, Object> tables = Map.of("customers", List.of(Map.of("id", "C1")));
        ReadGate gate = new ReadGate(narrower, () -> List.of());

        assertThat(NarrowForTests.narrow(narrower, tables, null)).isEmpty();
        ParityOut shell = gate.page("customers", tables.get("customers"), null, ParityOut::new);
        assertThat(shell.rows()).isNull();
        assertThat(shell.hiddenColumns()).isEmpty();
    }

    @Test
    @DisplayName("projectTabs 壳 hiddenColumns 按 projects 键算 (新键→fieldAcl 键映射, 不复制逻辑)")
    void projectTabsHiddenColumnsFollowProjectsKey() throws Exception {
        PermissionPolicy policy = new PermissionPolicy("""
                {"readAcl":{
                    "projects":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "projectTabs":{"readRoles":["*"],"denyBases":["supplier"],"scope":"serverFiltered"}},
                 "writeAcl":{},"moneyExempt":[],
                 "fieldAcl":{"projects":{"hide":["ap","ar"],"mask":[],"visible":[]}},
                 "projectScopeKeys":[]}""");
        BootstrapNarrower narrower = new BootstrapNarrower(policy);
        Map<String, Object> tables = tables();
        ReadGate gate = new ReadGate(narrower, () -> cast(tables.get("projects")));
        Map<String, Masked.Mode> pmSeed = Map.of("projects.ap", Masked.Mode.VISIBLE);
        RoleView pm = new RoleView("pm", "pm", false, "mine", List.of(), "赵一凡", null, pmSeed);
        Map<String, List<String>> tabsHidden =
                gate.page("projectTabs", List.of(), pm, ParityOut::new).hiddenColumns();
        Map<String, List<String>> projectsHidden =
                gate.page("projects", tables.get("projects"), pm, ParityOut::new).hiddenColumns();
        assertThat(tabsHidden).isEqualTo(projectsHidden);
        assertThat(tabsHidden).containsOnlyKeys("projects");
        assertThat(tabsHidden.get("projects")).containsExactly("ar");
    }

    @Test
    @DisplayName("ReadGate 懒算: SCOPE_ALL/无身份/supplier/非 projectScopeKeys 零调用 ProjectRowsSource, 连带键仅调一次")
    void lazyVisibleProjectsSkipsProjectRowsSourceWhenUnneeded() {
        PermissionPolicy policy = new PermissionPolicy("""
                {"readAcl":{
                    "customers":{"readRoles":["*"],"denyBases":["employee"],"scope":"all"},
                    "projects":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "contracts":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "urgeLogs":{"readRoles":["*"],"denyBases":[],"scope":"mine"},
                    "messages":{"readRoles":["*"],"denyBases":[],"scope":"serverFiltered"}},
                 "writeAcl":{},"fieldAcl":{},"moneyExempt":[],
                 "projectScopeKeys":["contracts"]}""");
        BootstrapNarrower narrower = new BootstrapNarrower(policy);
        Map<String, Object> tables = tables();
        int[] calls = {0};
        ProjectRowsSource countingSource = () -> {
            calls[0]++;
            return cast(tables.get("projects"));
        };
        ReadGate gate = new ReadGate(narrower, countingSource);

        RoleView admin = view("admin", "all", null);
        RoleView pm = view("pm", "mine", "赵一凡");
        RoleView supplier = view("supplier", "self", null);

        // 短路场景: 零调用 ProjectRowsSource
        gate.page("contracts", tables.get("contracts"), admin, ParityOut::new);
        gate.page("customers", tables.get("customers"), pm, ParityOut::new);
        gate.page("messages", tables.get("messages"), pm, ParityOut::new);
        gate.page("projects", tables.get("projects"), pm, ParityOut::new);
        gate.page("urgeLogs", List.of(), pm, ParityOut::new);
        gate.page("contracts", tables.get("contracts"), supplier, ParityOut::new);
        gate.page("contracts", tables.get("contracts"), null, ParityOut::new);
        assertThat(calls[0]).as("短路场景应零调用 ProjectRowsSource").isZero();

        // 真正依赖项目可见集裁行的场景: 按需加载恰好一次
        ParityOut pmContracts = gate.page("contracts", tables.get("contracts"), pm, ParityOut::new);
        assertThat(calls[0]).as("连带裁行场景应仅调用一次 ProjectRowsSource").isEqualTo(1);
        assertThat(cast(pmContracts.rows())).hasSize(1);
        assertThat(castMap(cast(pmContracts.rows()).get(0)).get("id")).isEqualTo("K1");
    }

    // ---------- 夹具 ----------

    /** 覆盖行裁分支的 tables (Map 行, 行值形状只影响字节可比不影响判定) */
    private static Map<String, Object> tables() {
        Map<String, Object> tables = new LinkedHashMap<>();
        tables.put("customers", List.of(Map.of("id", "C1", "name", "客户甲", "phone", "13800000001")));
        // projects 行带 parties (supplier self 白名单按行内归属裁): P1 归 S-0001 / P2 归 S-0002,
        // 单行对拍里 supplier 视角两行一收一裁, 分支不走过场
        tables.put("projects", List.of(
                Map.of("id", "P1", "pm", "赵一凡", "members", List.of("赵一凡"),
                        "parties", List.of(Map.of("sup", "S-0001"))),
                Map.of("id", "P2", "pm", "沈枭雄", "members", List.of("孙晓"),
                        "parties", List.of(Map.of("sup", "S-0002")))));
        tables.put("contracts", List.of(
                Map.of("id", "K1", "proj", "P1"), Map.of("id", "K2", "proj", "P2"),
                Map.of("id", "K3", "proj", ""), Map.of("id", "K4")));
        tables.put("settleBills", List.of(Map.of("id", "B1", "proj", "P1")));
        tables.put("messages", List.of(Map.of("id", "M1", "amount", "9")));
        tables.put("DICT", List.of(Map.of("k", "status")));
        return tables;
    }

    /** sid 有值即走 self 白名单分支 (supplier 档); 员工档 sid=null */
    private static RoleView view(String base, String scope, String nicknameForMine) {
        String sid = "supplier".equals(base) ? "S-0001" : null;
        String nickname = nicknameForMine != null ? nicknameForMine : base + "操作员";
        return new RoleView(base, base, true, scope, List.of(), nickname, sid);
    }

    @SuppressWarnings("unchecked")
    private static List<?> cast(Object rows) {
        return (List<?>) rows;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object row) {
        return (Map<String, Object>) row;
    }

    /** 逐字节口径: null 两侧同为 "null", 序列化器与 wire 同一 Jackson 默认形 */
    private static String json(Object value) throws Exception {
        return M.writeValueAsString(value);
    }
}
