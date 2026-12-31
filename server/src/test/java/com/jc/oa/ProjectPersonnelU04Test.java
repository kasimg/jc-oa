package com.jc.oa;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.reim.mapper.ReimProjectRefMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * U04 · 项目「三组多人」的写往返 / 留痕 / L6 mine 范围 (甲方 0924-01#10/#11、0925-01#2,
 * {@code [Schema批准 2026-09-29批1]} 第 1 与第 3 项)。
 *
 * <p>前端侧 (F68/F69/F70) 早在发/收 pms / bizOwners / bizOwner / assistants, 库里没有落点 ——
 * 真库链一刷新就丢, U06 的必填与 U07 的「结算商务审批只认项目的商务负责人」都无从挂起。
 * 迁移侧 (V33 段① 四列 + 段③-1 存量回填) 已在生产稳定固化;
 * 本类钉其余三层: ① 写往返 —— 名单进数组、出数组, 单值兼容格 pm / biz_owner 恒由首位回写;
 * ② 留痕三组标签 (动了才出, 一字未改不补假留痕); ③ L6 —— mine 数据范围多认 pms 与 assistants,
 * 读链与写闸同一条判据 (改一处两边都变、两边都要测), 跨域 @Select 的 JSONB 列必须 ::text。</p>
 *
 * <p>名单键与 {@code contact/phone} 那类键是<b>方向相反</b>的两种缺省 (与 U05 同一条纪律):
 * 带了 = 以数组为准 (含空数组 = 这次一位都不选, 真落空), 键缺省 = 该组保持库里现值。
 * 两侧都有用例钉住。</p>
 *
 * <p>U06 (必填强校验) 之后本类读到的形状变了：项目负责人与商务负责人两组<b>不许再发空数组</b>
 * (被 {@link com.jc.oa.project.service.ProjectPersonnelGuard} 按甲方口径拒掉)，「空数组真清空」的语义只剩非必填的项目助理能证明
 * (见 {@link #emptyListsReallyClear})，拒判本身由 {@code ProjectPersonnelU06Test} 钉；
 * 载荷里的客户也必须是配了商务池的那一档 (见 {@link #seedPersonnelRefs})，否则商务一组直接判不了子集。</p>
 */
public class ProjectPersonnelU04Test extends ProjectPersonnelFixture {

    private static final String MINE_ROLE = "u04_mine";

    @Autowired
    SettleProjectRefMapper settleProjectMapper;
    @Autowired
    ReimProjectRefMapper reimProjectMapper;

    /** U06 的必填强校验上线后, 本类的 happy path 载荷必须带得上「客户商务池 + pa 助理账号」这两处判定依据 */
    private String poolCustomerId;

    @BeforeEach
    void seedPersonnelRefs() {
        poolCustomerId = String.valueOf(personnelCustomerPool("林川", "周颖"));
        personnelAssistantPool("孙晓");
    }

    // ---------------------------------------------------------------- ① 写往返

    @Test
    @DisplayName("新建带三组名单 → 回读为数组、库里为 JSONB 数组, pm 与 biz_owner 由首位回写")
    void createWritesThreeListsAndDerivesSingleValues() {
        String json = postJson("/api/project/create", body(null, "U04 新建名单项目",
                null, list("沈枭雄", "赵一凡"), list("林川", "周颖"), list("孙晓")));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String code = read(json, "$.data.id", String.class);
        assertThat(read(json, "$.data.pms", List.class)).containsExactly("沈枭雄", "赵一凡");
        assertThat(read(json, "$.data.bizOwners", List.class)).containsExactly("林川", "周颖");
        assertThat(read(json, "$.data.pm", String.class)).isEqualTo("沈枭雄");
        assertThat(read(json, "$.data.bizOwner", String.class)).isEqualTo("林川");
        assertThat(read(json, "$.data.assistants", List.class)).containsExactly("孙晓");
        assertThat(jsonCellIs("pms", code, "[\"沈枭雄\", \"赵一凡\"]")).isTrue();
        // 空档在 bootstrap 行上恒出数组不出 null (前端 nameList 才不用防 null)
        assertThat(projectRow(code)).containsEntry("bizOwners", List.of("林川", "周颖"))
                .containsEntry("assistants", List.of("孙晓"));
        assertThat(jsonCellIs("assistants", code, "[\"孙晓\"]")).isTrue();
    }

    @Test
    @DisplayName("客户端发来的 bizOwner 一格不算数 (兼容格恒由 bizOwners[0] 派生), 多余键不 400")
    void clientSentBizOwnerIsIgnored() {
        // 原报文照前端 baseBody: 载荷里确实带 bizOwner 这一格, 且值与数组首位不同
        String body = body(null, "U04 冒名商务", null, list("沈枭雄"), list("林川"), list("孙晓"))
                .replace("\"assistants\":[\"孙晓\"]", "\"bizOwner\":\"冒名的人\",\"assistants\":[\"孙晓\"]");
        String json = postJson("/api/project/create", body);
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.bizOwner", String.class))
                .as("数组与单值不许各说各话").isEqualTo("林川");
    }

    @Test
    @DisplayName("名单归一: trim + 去空 + 去重保序 (与前端 nameList 同口径)")
    void listsAreTrimmedDedupedAndOrderKept() {
        String json = postJson("/api/project/create", body(null, "U04 归一项目",
                null, "[\" 沈枭雄 \", \"沈枭雄\", \"\", \"  \", \"赵一凡\"]", list("林川"), null));
        assertThat(read(json, "$.data.pms", List.class)).containsExactly("沈枭雄", "赵一凡");
        assertThat(read(json, "$.data.pm", String.class)).isEqualTo("沈枭雄");
    }

    @Test
    @DisplayName("空数组 = 这次一位都不选 → 库里真落空 (MP NOT_NULL 静默跳过不许复发);"
            + " U06 上线后只有非必填的项目助理还能这样抹空")
    void emptyListsReallyClear() {
        String code = read(postJson("/api/project/create", body(null, "U04 先填后清",
                null, list("沈枭雄"), list("林川"), list("孙晓"))), "$.data.id", String.class);
        String json = postJson("/api/project/update", body(code, "U04 先填后清", null, null, null, list()));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.assistants", List.class)).isEmpty();
        assertThat(jsonCellIs("assistants", code, "[]")).as("库里落成空数组而不是留着旧值").isTrue();
        // 必填两组这次没带键 → 保持现值, 顺带证明「清空别的组不牵连必填组」
        assertThat(read(json, "$.data.pms", List.class)).containsExactly("沈枭雄");
        assertThat(read(json, "$.data.bizOwners", List.class)).containsExactly("林川");
    }

    @Test
    @DisplayName("名单键缺省 = 该组保持库里现值; 老报文只发单值 pm 真改了才塌缩, 值没动不抹名单")
    void absentListsKeepStoredValues() {
        String code = read(postJson("/api/project/create", body(null, "U04 缺省保持",
                null, list("沈枭雄", "赵一凡"), list("林川"), list("孙晓"))), "$.data.id", String.class);
        // 只动商务一组: pms / assistants 两键都不发
        postJson("/api/project/update", body(code, "U04 缺省保持", null, null, list("周颖"), null));
        assertThat(projectRow(code)).containsEntry("pms", List.of("沈枭雄", "赵一凡"))
                .containsEntry("assistants", List.of("孙晓"))
                .containsEntry("bizOwners", List.of("周颖")).containsEntry("bizOwner", "周颖");
        // 老调用方形态 (F68 之前的维护抽屉只发单值 pm): 值真变了 → 塌缩为那一人, 与 mock 轨同判
        postJson("/api/project/update", body(code, "U04 缺省保持", "白慧娟", null, null, null));
        assertThat(projectRow(code)).containsEntry("pms", List.of("白慧娟")).containsEntry("pm", "白慧娟");
        // 单值原样再发一次 (值没动) → 保持现名单, 不许把自己抹成一人
        postJson("/api/project/update", body(code, "U04 缺省保持", null, list("白慧娟", "沈枭雄"), null, null));
        postJson("/api/project/update", body(code, "U04 缺省保持", "白慧娟", null, null, null));
        assertThat(projectRow(code)).containsEntry("pms", List.of("白慧娟", "沈枭雄"))
                .as("pm 等于现名单首位 = 没改, 不许把两人名单塌成一人").containsEntry("pm", "白慧娟");
    }

    // ---------------------------------------------------------------- ② 留痕三组标签

    @Test
    @DisplayName("改一组出一条「项目负责人：A → B」, 改两组出两条, 一字未改再保存不补假留痕")
    void personnelChangesWriteLabelledTrailOnlyWhenReal() {
        String code = read(postJson("/api/project/create", body(null, "U04 留痕项目",
                null, list("沈枭雄"), list("林川"), null)), "$.data.id", String.class);
        assertThat(lastDetail(code, "创建项目")).as("新建只出创建那条, 名单不重复记").isEqualTo("创建");
        // 两组一起改
        postJson("/api/project/update", body(code, "U04 留痕项目", null,
                list("沈枭雄", "赵一凡"), list("周颖"), null));
        assertThat(lastDetail(code, "维护项目信息"))
                .isEqualTo("项目经理：沈枭雄 → 沈枭雄、赵一凡；商务负责人：林川 → 周颖；基础信息更新");
        // 原样重放 (前端维护抽屉每次都整批回发同一份名单) → 不补第二条
        postJson("/api/project/update", body(code, "U04 留痕项目", null,
                list("沈枭雄", "赵一凡"), list("周颖"), null));
        assertThat(logCount(code, "项目经理")).as("名单一字未改").isEqualTo(1);
        assertThat(logCount(code, "商务负责人")).isEqualTo(1);
        // 只动助理一组
        postJson("/api/project/update", body(code, "U04 留痕项目", null, null, null, list("孙晓")));
        assertThat(lastDetail(code, "维护项目信息")).isEqualTo("项目助理：— → 孙晓；基础信息更新");
        assertThat(logCount(code, "项目经理")).as("没动的组不跟着再出一条").isEqualTo(1);
    }

    // ---------------------------------------------------------------- ③ L6 mine 数据范围

    @Test
    @DisplayName("L6: pm 基线只认 pms 负责人组; employee 基线保持四组含 assistants; 两边不沾按不存在")
    void assistantAndSecondPmAreInRange() {
        Long customerId = Long.valueOf(poolCustomerId); String byAssistant = insertProject("U04-L6-A", "U04 助理放行项目", 1, customerId);
        String bySecondPm = insertProject("U04-L6-B", "U04 副负责人项目", 1, customerId);
        String outside = insertProject("U04-L6-C", "U04 无关项目", 1, customerId);
        seedMineRole("pm");
        jdbc.update("update prj_project set assistants = ?::jsonb where code = ?",
                "[\"" + SMOKE_NAME + "\"]", byAssistant);
        jdbc.update("update prj_project set pms = ?::jsonb where code = ?",
                "[\"别人\", \"" + SMOKE_NAME + "\"]", bySecondPm);
        bindSmokeRole(MINE_ROLE);
        assertThat(projectCodes()).as("pm 基线只认 pm/pms 负责人组").contains(bySecondPm).doesNotContain(byAssistant, outside);
        assertThat(read(postJson("/api/project/update",
                body(bySecondPm, "U04 副负责人项目", null, null, null, list("孙晓"))),
                "$.code", String.class)).as("副负责人改档放行 (读链与写闸同一判据)").isEqualTo("OK");
        assertThat(read(postJson("/api/project/update",
                body(byAssistant, "U04 助理放行项目", null, null, null, list("孙晓"))),
                "$.code", String.class)).as("pm 基线不认 assistants").isEqualTo("PRJ-0001");
        assertThat(read(postJson("/api/project/update", body(outside, "U04 无关项目",
                null, null, null, null)), "$.code", String.class))
                .as("不可见 = 不存在 (白名单方向, 不给枚举探子回话)").isEqualTo("PRJ-0001");
        jdbc.update("update sys_field_data set data = '{\"base\":\"employee\",\"points\":[\"page:project\","
                + "\"act:project.stages\",\"act:project.tab.pm\",\"act:project.tab.assistant\"]}'::jsonb"
                + " where biz_object = 'sysadmin.role' and biz_id = (select id from sys_role where role_key = ?)", MINE_ROLE);
        bindSmokeRole(MINE_ROLE);
        assertThat(projectCodes()).contains(byAssistant, bySecondPm).doesNotContain(outside);
        assertThat(read(postJson("/api/project/update",
                body(byAssistant, "U04 助理放行项目", null, null, null, list("孙晓"))),
                "$.code", String.class)).as("employee 基线 assistants 命中 → 写闸放行").isEqualTo("OK");
        // 名单改了要跟着进出范围: 摘掉助理后该行对该账号不再可见 (读链与写闸现查库里现值)
        jdbc.update("update prj_project set assistants = '[]'::jsonb where code = ?", byAssistant);
        assertThat(projectCodes()).doesNotContain(byAssistant);
    }

    @Test
    @DisplayName("跨域 @Select 投影: JSONB 三列 ::text 后是 String, 助理名在 employee 基线写闸命中 / pm 基线不命中")
    void projectionCarriersAreTextAndMatchAssistants() {
        String code = insertProject("U04-L6-D", "U04 投影载体项目", 1, null);
        jdbc.update("update prj_project set pms = ?::jsonb, assistants = ?::jsonb where code = ?",
                "[\"沈枭雄\"]", "[\"" + SMOKE_NAME + "\"]", code);
        RoleView mine = new RoleView(MINE_ROLE, "employee", false, "mine", List.of(), SMOKE_NAME);
        RoleView pm = new RoleView(MINE_ROLE, "pm", false, "mine", List.of(), SMOKE_NAME);
        // 刀⑤后 @Select 行是具名 record: ::text 载体经 people() 四组名直接断在组件类型上
        for (ScopeRules.People people : List.of(settleProjectMapper.byCode(code).people(),
                settleProjectMapper.byId(pidOf(code)).people(), reimProjectMapper.byCode(code).people(),
                reimProjectMapper.byId(pidOf(code)).people())) {
            assertThat(people.members()).as("未 ::text 时这里是 PGobject, 谓词恒不命中")
                    .isInstanceOf(String.class);
            assertThat(people.assistants()).isInstanceOf(String.class);
            assertThat(people.pms()).isInstanceOf(String.class);
            assertThat(ScopeRules.touchable(people, mine))
                    .as("employee 基线四组名里只有 assistants 命中 → 放行 (读链与写闸同一判据)").isTrue();
            assertThat(ScopeRules.touchable(people, pm))
                    .as("pm 基线只认负责人组 → 助理不命中").isFalse();
        }
    }
    // ---------------------------------------------------------------- 夹具

    /** 前端 ProjNewModal/ProjEditDrawer 的载荷形状: null = 该键不发 (缺省保持), 名单键恒在 */
    private String body(String id, String name, String pm, String pms, String bizOwners,
            String assistants) {
        StringBuilder sb = new StringBuilder("{");
        if (id != null) {
            sb.append("\"id\":\"").append(id).append("\",");
        }
        sb.append("\"name\":\"").append(name).append("\",\"customer\":\"").append(poolCustomerId).append("\",");
        if (pm != null) {
            sb.append("\"pm\":\"").append(pm).append("\",");
        }
        if (pms != null) {
            sb.append("\"pms\":").append(pms).append(",");
        }
        if (bizOwners != null) {
            sb.append("\"bizOwners\":").append(bizOwners).append(",");
        }
        if (assistants != null) {
            sb.append("\"assistants\":").append(assistants).append(",");
        }
        return sb.append("\"started\":\"2026-09-01\",\"deadline\":\"\",\"accuracy\":\"\",")
                .append("\"insiders\":0,\"stages\":[],\"tags\":[],\"pricing\":[]}").toString();
    }

    private static String list(String... names) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < names.length; i++) {
            sb.append(i == 0 ? "\"" : ", \"").append(names[i]).append('"');
        }
        return sb.append(']').toString();
    }

    @SuppressWarnings("unchecked")
    private List<Object> projectCodes() {
        return ((List<Map<String, Object>>) rows("projects")).stream()
                .map(r -> r.get("id")).toList();
    }

    private String lastDetail(String code, String action) {
        return jdbc.queryForObject("select detail from prj_change_log c"
                + " join prj_project p on p.id = c.project_id"
                + " where p.code = ? and c.action = ? order by c.id desc limit 1",
                String.class, code, action);
    }

    private int logCount(String code, String label) {
        return jdbc.queryForObject("select count(*) from prj_change_log c"
                + " join prj_project p on p.id = c.project_id"
                + " where p.code = ? and c.action = '维护项目信息' and c.detail like ?",
                Integer.class, code, "%" + label + "%");
    }

    /** 库里 JSONB 列是否恰为该形状 (用 = ?::jsonb 比, 免得依赖 text 的空格排版) */
    private boolean jsonCellIs(String column, String code, String json) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select " + column + " = ?::jsonb"
                + " from prj_project where code = ?", Boolean.class, json, code));
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    /** mine 角色载体: base (scope=mine) + 项目页点 + /api/project/update 要的 act:project.stages */
    private void seedMineRole(String base) {
        jdbc.update("delete from sys_user_role where role_id in"
                + " (select id from sys_role where role_key = ?)", MINE_ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in"
                + " (select id from sys_role where role_key = ?)", MINE_ROLE);
        jdbc.update("delete from sys_role where role_key = ?", MINE_ROLE);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)"
                + " values ('U04 范围对照', ?, 998, 5, 0, false)", MINE_ROLE);
        String data = "{\"base\":\"" + base + "\",\"points\":[\"page:project\",\"act:project.stages\",\"act:project.tab.pm\"]}";
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id,"
                + " ?::jsonb from sys_role r where r.role_key = ?", data, MINE_ROLE);
    }

    /** 冒烟账号改挂该角色并重新登录 (父类 @BeforeEach 给的 admin 一并清掉) */
    private void bindSmokeRole(String roleKey) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", smokeUserId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", smokeUserId, roleId);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }
}
