package com.jc.oa;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.util.StringUtils;
import java.util.HashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * U03 · L1 权限点种子修复的行为回归 (甲方口头需求③「维护计价区间的权限给了项目负责人还是不生效」)。
 *
 * <p>根因是数据不是代码: permission-policy.json 里 /api/project/{range-save,range-del,pricing-save}
 * 三条要 project.price、bases 只含 admin, 而授予载体若缺 act:project.price —— WriteGateInterceptor
 * 走 base ∉ bases 的分支落到点判定, pm 恒 403。</p>
 *
 * <p>沙箱口径 (2026-10-22 存量债刀): 原文钉的「db/seed/auth.sql §4 载体已补点」一半随该 seed
 * 未拷入沙箱而失效 (README「冒烟与复位」), 用例改测试内自造 pm 载体 (WriteGateIntegrationTest
 * #seedRoleCarrier 同构先例)。本类仍钉三件事: ① V33 的数据值 UPDATE 能把既有库里缺计价点的
 * pm 载体补回来且可反复重放 (既有 dev 库口径; 载体 seed 与 UPDATE 不同步一律视为未完成);
 * ② 补点后 pm 账号在三个写端点上真的过闸; ③ 载体缺点的对照角色仍 403 + AUTH-403 (证明点就是
 * 判据, 不是恰好放行的别的东西)。另记: sys_role_menu 那条 (3,1018) 补不补都无用 —— 若依 perms
 * 一支不经 toResolved 剥 act: 前缀, 与 policy 的 project.price 对不上, 载体才是权威点集。</p>
 *
 * <p>纪律: 涉权限的 U 行验收固定真库链 (8083 + dev PG + 前端缺省实 API 轨), mock 轨恒放行不参与验收 ——
 * 本类只是后端侧的机械回归, 不替代浏览器真库链那一步。</p>
 */
@Tag("data-safety")
public class ProjectPricePermU03Test extends ProjectTestSupport {

    private static final String V33 = "src/main/resources/db/migration/V33__permission_and_project_personnel.sql";
    private static final String PRICE = "act:project.price";
    private static final String CONTROL_ROLE = "pm_no_price";
    private static final List<String> PRICING_PATHS =
            List.of("/api/project/range-save", "/api/project/range-del", "/api/project/pricing-save");

    @Autowired
    DataSource dataSource;

    // ---------------------------------------------------------------- ① V33 数据值段

    @Test
    @DisplayName("V33 已随 Flyway 落号一次; 既有库 pm 载体被剥点后重放 V33 补回, 再重放不出双份 (幂等)")
    void v33BackfillsExistingCarrierAndIsIdempotent() {
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '33'", Integer.class))
                .as("V33 在 flyway_schema_history 里恰好一行").isEqualTo(1);
        // 沙箱适配 (2026-10-22 存量债刀): 「既有 dev 库载体在而点缺」前置原由 auth.sql 重放供给
        // (该 seed 未拷入沙箱), 改测试内直插修复前形态 (有页面/日报点、独缺计价点)
        seedPmCarrier(List.of("page:project", "act:project.daily"));
        assertThat(pmCarrierPoints()).doesNotContain(PRICE);
        replay(V33);
        assertThat(pmCarrierPoints()).contains(PRICE);
        replay(V33);
        assertThat(StringUtils.countOccurrencesOf(pmCarrierPoints(), PRICE)).as("重放不追加第二份").isEqualTo(1);
    }

    // ---------------------------------------------------------------- ③ 过闸行为

    @Test
    @DisplayName("补点后 pm 账号三动作全过闸: 新增区间 / 编辑区间 / 删区间 / 维护计价明细一律 code=OK")
    void pmAccountPassesAllPricingWrites() {
        // 沙箱适配: 修复前载体 + 重放 V33 补点 (走生产修复路径, 不手抄 auth.sql 旧点集)
        seedPmCarrier(List.of("page:project", "act:project.daily"));
        replay(V33);
        String code = insertProject("PR-U03-1", "计价权限冒烟项目", 1, null);
        jdbc.update("update prj_project set pm = ?, pms = ?::jsonb where code = ?",
                SMOKE_NAME, "[\"" + SMOKE_NAME + "\"]", code);
        insertSupplier(1, "数点科技有限公司");
        insertSelfItem(pidOf(code), "内容审核", "条", "标注");
        insertPartyItem(pidOf(code), 1, "内容审核", "条", "标注", "0.8", "0",
                "[{\"ap\":0.8,\"ar\":null,\"from\":\"2026-01-01\",\"to\":\"2026-06-30\",\"note\":\"启动价\"}]");
        bindSmokeRole("pm");
        Map<String, Object> combo = Map.of("type", "内容审核", "unit", "条", "stage", "标注");
        // 新增区间 (与启动价首尾相接)
        assertThat(read(rangeSave(code, combo, "0.9", "2026-07-01", "2026-12-31", null),
                "$.code", String.class)).isEqualTo("OK");
        // 编辑第 2 条 (判交时排除自身)
        assertThat(read(rangeSave(code, combo, "0.95", "2026-07-01", "2026-12-31", 1),
                "$.code", String.class)).isEqualTo("OK");
        // 删除第 2 条, 退回只剩启动价
        assertThat(read(post("/api/project/range-del", Map.of("id", code, "sup", "S-0001",
                "combo", combo, "idx", 1, "reason", "权限冒烟")), "$.code", String.class)).isEqualTo("OK");
        assertThat(rowRangeCount(code)).isEqualTo(1);
        // 维护计价明细 (flat 抹平区间历史)
        assertThat(read(post("/api/project/pricing-save", Map.of("id", code, "sup", "S-0001",
                "reason", "权限冒烟",
                "items", List.of(Map.of("type", "内容审核", "unit", "条", "stage", "标注", "ap", 0.9)))),
                "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    @DisplayName("对照: base=pm 但载体无 act:project.price 的角色, 三端点一律 403 + AUTH-403 (点即判据)")
    void roleWithoutThePricePointIsStillDenied() {
        seedControlRole();
        bindSmokeRole(CONTROL_ROLE);
        for (String path : PRICING_PATHS) {
            ResponseEntity<String> resp = rawPost(path, Map.of("id", "PR-U03-NONE", "sup", "S-0001"));
            assertThat(resp.getStatusCode().value()).as(path).isEqualTo(403);
            assertThat(resp.getBody()).as(path).contains("AUTH-403");
        }
    }

    @Test
    @DisplayName("对照角色补上同一个点后即放行 (证明上一例的 403 只因缺这一个点)")
    void grantingThePointOnTheControlRoleOpensTheGate() {
        seedControlRole();
        jdbc.update("update sys_field_data set data = data || '{\"points\":[\"page:project\","
                + "\"act:project.daily\",\"act:project.price\"]}'::jsonb where biz_object = 'sysadmin.role' "
                + "and biz_id = (select id from sys_role where role_key = ?)", CONTROL_ROLE);
        bindSmokeRole(CONTROL_ROLE);
        assertThat(rawPost("/api/project/range-save", Map.of("id", "PR-U03-NONE", "sup", "S-0001"))
                .getStatusCode().value()).as("过闸后交给业务校验, 不再是 403").isEqualTo(200);
    }

    // ---------------------------------------------------------------- 夹具

    /** pm 载体的 points 原文 (jsonb → text) */
    private String pmCarrierPoints() {
        return jdbc.queryForObject("""
                select coalesce(d.data -> 'points', '[]'::jsonb)::text
                  from sys_field_data d join sys_role r on r.id = d.biz_id
                 where d.biz_object = 'sysadmin.role' and r.role_key = 'pm' and not d.deleted
                """, String.class);
    }

    /** 模拟修复前的既有 dev 库载体 (直插 = WriteGateIntegrationTest#seedRoleCarrier 同构先例;
     *  沙箱无 db/seed/auth.sql, 「载体在」前置由测试自带, points 传不含计价点的修复前形态) */
    private void seedPmCarrier(List<String> points) {
        String json = points.stream().map(p -> "\"" + p + "\"")
                .reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, ('{"base":"pm","points":[%s]}'::jsonb)
                from sys_role r where r.role_key = 'pm'
                on conflict (biz_object, biz_id)
                do update set data = excluded.data, deleted = false
                """.formatted(json));
    }

    /** 对照角色: 基线 pm + 载体带页面点与日报点, 独缺计价点 (每次重建, 与 seed 行互不污染) */
    private void seedControlRole() {
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = ?)", CONTROL_ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", CONTROL_ROLE);
        jdbc.update("delete from sys_role where role_key = ?", CONTROL_ROLE);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('计价闸对照', ?, 999, 1, 0, false)", CONTROL_ROLE);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                + "select 'sysadmin.role', r.id, '{\"base\":\"pm\",\"points\":[\"page:project\","
                + "\"act:project.daily\"]}'::jsonb from sys_role r where r.role_key = ?", CONTROL_ROLE);
    }

    /** 冒烟账号改挂指定角色并重新登录 (先清后插 = 一期单选语义; 父类 @BeforeEach 给的 admin 一并清掉) */
    private void bindSmokeRole(String roleKey) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", smokeUserId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", smokeUserId, roleId);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    private String rangeSave(String code, Map<String, Object> combo, String ap, String from, String to,
            Integer idx) {
        Map<String, Object> req = new HashMap<>();
        req.put("id", code);
        req.put("sup", "S-0001");
        req.put("combo", combo);
        req.put("range", Map.of("ap", ap, "from", from, "to", to, "note", "权限冒烟"));
        req.put("reason", "权限冒烟");
        if (idx != null) {
            req.put("idx", idx);
        }
        return post("/api/project/range-save", req);
    }

    /** 原始报文 POST: 403 由闸口直接回状态码, 父类 post() 的「恒 200」断言在这里不适用 */
    private ResponseEntity<String> rawPost(String path, Object body) {
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, cookieHeader()), String.class);
    }

    private HttpHeaders cookieHeader() {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookie);
        return headers;
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    /** 库里该供应商条目的区间数 (走 SQL 不走 bootstrap: pm 基线 scope=mine, 读链会把非本人项目裁掉) */
    private int rowRangeCount(String code) {
        return jdbc.queryForObject("""
                select jsonb_array_length(p.ranges) from prj_pricing p
                  join prj_project j on j.id = p.project_id
                 where j.code = ? and p.deleted = false and p.supplier_id is not null
                """, Integer.class, code);
    }

    private void replay(String path) {
        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn,
                    new EncodedResource(new FileSystemResource(path), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("脚本重放失败: " + path, e);
        }
    }
}
