package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 固资数据域读侧专项测试 (governance §12.2 域内闸; 计划档 任务计划-固资数据权限-2026-12-16 §3.1
 * 例子表 #1–4/6/12/13/17–19, 照 OrgDataScopeIntegrationTest 基建)。夹具树走 V163 演示树只读
 * (SEED-GM/ZJK/CZ/ZQ); 账号 ensureUser + hros_employee 桥 + data_scope 档位, 资产行自建自清。
 * 期望值锚 Flyway-only 迁移终态 (V35 五行 V325 后 org=总经办×2、NULL×3, 迁移用例以「V62 后形态
 * 夹具 + V325 重放」重构) + 测试自建行。readRoles 收敛后测试账号一律挂 assetadmin (角色管职能、范围走账号档)。
 */
@Tag("data-safety") class AssetDataScopeIntegrationTest extends AssetTestSupport {

    private static final String USER_PFX = "asset_ds_";
    private static final String PASSWORD = "AssetDs123";
    private static final String V325 = "src/main/resources/db/migration/V325__asset_org_dept_ref.sql";

    /** #1 本部门档 + #17 日志/维修一跳 + #12 NULL 行不可见: 挂镇江保密区只见 DS-ZJK 三键 */
    @Test
    void ownDeptScopeTrimsItemsLogsRepairs() {
        seedRows();
        account("01", "SEED-ZJK", OrgScopeConstants.SCOPE_DEPT);
        authSession(USER_PFX + "01", PASSWORD);
        assertThat(itemIds()).containsExactly("DS-ZJK");
        assertThat(logAssetIds()).containsExactly("DS-ZJK");
        assertThat(repairAssetCodes()).containsExactly("DS-ZJK");
        assertThat(JsonPath.parse(get("/api/asset/dept-scope")).read("$.data.deptIds", List.class))
                .containsExactly(deptId("SEED-ZJK")); // 建档/筛选候选可见部门集单源
    }

    /** #2 手动清单勾镇江保密区+常州子公司 = 两子树并集 (勾兄弟节点覆盖「多部门非全部」形态) */
    @Test
    void manualScopeUnionTrimsToCheckedSubtrees() {
        seedRows();
        long userId = account("02", null, OrgScopeConstants.SCOPE_MANUAL);
        jdbc.update("insert into sys_user_scope_node (user_id, dept_id) values (?, ?)",
                userId, Long.parseLong(deptId("SEED-ZJK")));
        jdbc.update("insert into sys_user_scope_node (user_id, dept_id) values (?, ?)",
                userId, Long.parseLong(deptId("SEED-CZ")));
        authSession(USER_PFX + "02", PASSWORD);
        assertThat(itemIds()).containsExactlyInAnyOrder("DS-ZJK", "DS-CZ");
        assertThat(logAssetIds()).containsExactlyInAnyOrder("DS-ZJK", "DS-CZ");
        assertThat(repairAssetCodes()).containsExactlyInAnyOrder("DS-ZJK", "DS-CZ");
    }

    /** #3 admin 恒全部 + #4 全部档 (默认) 不受限 + #12 NULL/空串行两档照见 */
    @Test
    void adminAndDefaultScopeSeeAllIncludingUnattributed() {
        seedRows();
        // 冒烟账号 = admin (夹具 @BeforeEach 已登录): 全量含无归属行
        assertThat(itemIds()).containsExactlyInAnyOrder("DS-ZJK", "DS-CZ", "DS-GM", "DS-NULL", "DS-EMPTY");
        assertThat(logAssetIds()).containsExactlyInAnyOrder("DS-ZJK", "DS-CZ", "DS-NULL");
        assertThat(repairAssetCodes()).containsExactlyInAnyOrder("DS-ZJK", "DS-CZ", "DS-NULL");
        assertThat((Object) JsonPath.parse(get("/api/asset/dept-scope")).read("$.data.deptIds")).isNull(); // 不受限 → null
        // 默认档账号 (data_scope 列默认 1, 无员工档) = 不受限, 与 admin 同集
        account("03", null, null);
        authSession(USER_PFX + "03", PASSWORD);
        assertThat(itemIds()).containsExactlyInAnyOrder("DS-ZJK", "DS-CZ", "DS-GM", "DS-NULL", "DS-EMPTY");
        assertThat(logAssetIds()).hasSize(3);
        assertThat(repairAssetCodes()).hasSize(3);
    }

    /** #19 空集 = 全拒 (白名单四条): 无员工档的本部门档 / 空清单的手动档, 三键 0 行 */
    @Test
    void emptyScopeFailsClosedOnAllThreeKeys() {
        seedRows();
        account("04", null, OrgScopeConstants.SCOPE_DEPT);
        authSession(USER_PFX + "04", PASSWORD);
        assertThat(itemIds()).isEmpty();
        assertThat(logAssetIds()).isEmpty();
        assertThat(repairAssetCodes()).isEmpty();
        account("05", null, OrgScopeConstants.SCOPE_MANUAL);
        authSession(USER_PFX + "05", PASSWORD);
        assertThat(itemIds()).isEmpty();
        assertThat(logAssetIds()).isEmpty();
        assertThat(repairAssetCodes()).isEmpty();
    }

    /** #18 预警配置面不裁: 受限账号 (空集档) 照见全量配置行 */
    @Test
    void warnConfigNotTrimmed() {
        jdbc.update("insert into asset_warn_cfg (asset_cat, min_qty, updated_at) values (?, 3, now())",
                dictRowId("assetCat", "BJBDN"));
        account("06", null, OrgScopeConstants.SCOPE_DEPT);
        authSession(USER_PFX + "06", PASSWORD);
        assertThat(itemIds()).isEmpty();
        assertThat(rows("assetWarn")).hasSize(1);
    }

    /** #6 assetSelf 身份闸不动: holder=会话显示名行照见, 不吃部门裁 (主键列表里不可见的行 self 仍见) */
    @Test
    void selfKeyKeepsIdentityGateNotOrgScope() {
        seedRows();
        // 账号挂常州 + 本部门档: DS-ZJK 在主列表不可见, 但持有人 = 会话显示名 → self 照见
        String username = USER_PFX + "07";
        long userId = ensureUser(username, "域测持有人", PASSWORD);
        grantAssetAdmin(username);
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id,
                    work_status, created_at, updated_at, deleted)
                values (?, ?, 1, ?, ?, 1, now(), now(), false)
                """, "ASDS-07", "域测持有人", Long.parseLong(deptId("SEED-CZ")), userId);
        jdbc.update("update sys_user set data_scope = ? where id = ?", OrgScopeConstants.SCOPE_DEPT, userId);
        authSession(username, PASSWORD);
        assertThat(itemIds()).containsExactly("DS-CZ");
        // self 端点路径 /api/asset/self (读键 assetSelf, 非 /api/<key> 直拼), 取数照 ReadEndpointTest 手法;
        // 三行持有人均 = 会话显示名 → self 照见 (含主列表不可见的 DS-ZJK 与无归属 DS-NULL), 身份闸不吃部门裁
        List<Map<String, Object>> self = JsonPath.parse(get("/api/asset/self")).read("$.data.rows");
        assertThat(self).extracting(r -> r.get("id"))
                .containsExactlyInAnyOrder("DS-ZJK", "DS-CZ", "DS-NULL");
    }

    /** #13 + Flyway-only 迁移终态: 字典仅「总公司」一行 (V41 形态), V35 五行 org=字典 id×2/NULL×3
     *  → V325 重放后 org=总经办 id×2/NULL×3, 字典退役, 视图 org 段换部门名 */
    @Test
    void migrationBackfillsFlywayOnlyEndState() {
        // 真链已跑钉: 建库 Flyway 按序落过 V325 (共享临时库的种子行可能被他类清走, 终态以重放重构)
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '325' and success",
                Long.class)).isEqualTo(1L);
        fixtureOrgDictType();
        String zgsId = insertOrgDictRow("总公司");
        // V35 五行台账的 V62 后形态 (org='01'×2 经 V58/V62 刷为字典行 id; NULL×3)
        insertDsItem("ZC-2026-001", null);
        insertDsItem("ZC-2026-002", null);
        insertDsItem("AS0001", null);
        insertDsItem("01-04-2026-00001", zgsId);
        insertDsItem("01-01-2026-00001", zgsId);
        replayV325();
        String gmId = deptId("SEED-GM");
        assertThat(orgOf("01-04-2026-00001")).isEqualTo(gmId);
        assertThat(orgOf("01-01-2026-00001")).isEqualTo(gmId);
        assertThat(orgOf("ZC-2026-001")).isNull();
        assertThat(orgOf("ZC-2026-002")).isNull();
        assertThat(orgOf("AS0001")).isNull();
        // 字典 assetOrg 类型 + 行退役
        assertThat(jdbc.queryForObject(
                "select count(*) from sys_dict_data where dict_type = 'assetOrg'", Long.class)).isZero();
        assertThat(jdbc.queryForObject(
                "select count(*) from sys_dict_type where dict_type = 'assetOrg'", Long.class)).isZero();
        // 可读性视图 org 段换 hros_department.name 内联
        assertThat(jdbc.queryForObject(
                "select org_label from v_asset_item where code = '01-01-2026-00001'", String.class))
                .isEqualTo("总经办");
    }

    /** #13 dev 运行库形态: 精确同名 + 三特例 (总公司→总经办/镇江管理区→项目部/肇庆分公司→肇庆基地) + 未命中/多名→NULL; 重放幂等 */
    @Test
    void migrationSpecialCasesMissesAndIdempotentReplay() {
        fixtureOrgDictType();
        String zgs = insertOrgDictRow("总公司");
        String zjgl = insertOrgDictRow("镇江管理区");
        String zqfg = insertOrgDictRow("肇庆分公司");
        String zjbm = insertOrgDictRow("镇江保密区");
        String ghost = insertOrgDictRow("幽灵公司");
        // 多名命中夹具: 同名两部门 (name 无唯一约束, serial_no 区分)
        jdbc.update("""
                insert into hros_department (parent_id, name, serial_no, sort, created_at, updated_at, deleted)
                values (null, '域测重名部', 'DS-DUP-A', 99, now(), now(), false),
                       (null, '域测重名部', 'DS-DUP-B', 99, now(), now(), false)
                """);
        String dup = insertOrgDictRow("域测重名部");
        insertDsItem("MIG-ZGS", zgs);
        insertDsItem("MIG-ZJGL", zjgl);
        insertDsItem("MIG-ZQFG", zqfg);
        insertDsItem("MIG-ZJBM", zjbm);
        insertDsItem("MIG-GHOST", ghost);
        insertDsItem("MIG-DUP", dup);
        insertDsItem("MIG-NULL", null);
        insertDsItem("MIG-LEGACY", "ZGS");
        replayV325();
        assertThat(orgOf("MIG-ZGS")).isEqualTo(deptId("SEED-GM"));
        assertThat(orgOf("MIG-ZJGL")).isEqualTo(deptId("SEED-PRJ"));
        assertThat(orgOf("MIG-ZQFG")).isEqualTo(deptId("SEED-ZQ"));
        assertThat(orgOf("MIG-ZJBM")).isEqualTo(deptId("SEED-ZJK"));
        assertThat(orgOf("MIG-GHOST")).isNull();
        assertThat(orgOf("MIG-DUP")).isNull();
        assertThat(orgOf("MIG-NULL")).isNull();
        assertThat(orgOf("MIG-LEGACY")).isEqualTo("ZGS");
        replayV325(); // 幂等: 字典已退役, 重放零命中不二次回填
        assertThat(orgOf("MIG-ZGS")).isEqualTo(deptId("SEED-GM"));
        assertThat(orgOf("MIG-ZJGL")).isEqualTo(deptId("SEED-PRJ"));
        assertThat(orgOf("MIG-LEGACY")).isEqualTo("ZGS");
    }

    // ---- 夹具 ----

    /** 代表行集: 三部门各一行 + NULL/空串无归属两行; 日志/维修各挂可见两行 + NULL 行 (一跳裁剪源) */
    private void seedRows() {
        insertDsItem("DS-ZJK", deptId("SEED-ZJK"));
        insertDsItem("DS-CZ", deptId("SEED-CZ"));
        insertDsItem("DS-GM", deptId("SEED-GM"));
        insertDsItem("DS-NULL", null);
        insertDsItem("DS-EMPTY", "");
        for (String code : List.of("DS-ZJK", "DS-CZ", "DS-NULL")) {
            jdbc.update("insert into asset_log (asset_code, kind, who, operator_name, created_at) "
                    + "values (?, 1, '域测持有人', '管理员', now())", code);
            jdbc.update("insert into asset_repair (asset_code, sent_at, state, src_inst) "
                    + "values (?, DATE '2026-12-01', '维修中', 'FA-DS-01')", code);
        }
    }

    private void insertDsItem(String code, String org) {
        jdbc.update("insert into asset_item (code, name, cat, org, buy_on, price, record_by, created_at) "
                + "values (?, ?, '01', ?, DATE '2026-12-01', 100, '管理员', now())", code, code, org);
    }

    /** 账号 + 员工档 (挂部门, serialNo null = 无员工档) + 档位 (null = 不设, 列默认 1 全部) + 挂
     * assetadmin 角色 (切片 2 readRoles 白名单: 不挂角色落 NO_ROLE base=employee 整键拒) */
    private long account(String no, String deptSerial, Integer scope) {
        String username = USER_PFX + no;
        long userId = ensureUser(username, "域测" + no, PASSWORD);
        grantAssetAdmin(username);
        if (deptSerial != null) {
            jdbc.update("insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id, "
                    + "work_status, created_at, updated_at, deleted) "
                    + "values (?, ?, 1, ?, ?, 1, now(), now(), false)",
                    "ASDS-" + no, "域测" + no, Long.parseLong(deptId(deptSerial)), userId);
        }
        if (scope != null) {
            jdbc.update("update sys_user set data_scope = ? where id = ?", scope, userId);
        }
        return userId;
    }

    /** 挂 assetadmin 角色 (单选: 先清既有绑定再挂; V326 随临时库自动建) */
    private void grantAssetAdmin(String username) {
        jdbc.update("delete from sys_user_role where user_id = (select id from sys_user where username = ?)", username);
        jdbc.update("insert into sys_user_role (user_id, role_id) select u.id, r.id from sys_user u, "
                + "sys_role r where u.username = ? and r.role_key = 'assetadmin' and r.deleted = false", username);
    }

    /** assetOrg 字典类型夹具 (V325 已退役该型, 迁移用例自建; 先清防同 JVM 残留撞唯一索引) */
    private void fixtureOrgDictType() {
        jdbc.update("delete from sys_dict_data where dict_type = 'assetOrg'");
        jdbc.update("delete from sys_dict_type where dict_type = 'assetOrg'");
        jdbc.update("insert into sys_dict_type (dict_name, dict_type, status) values ('使用部门', 'assetOrg', 0)");
    }

    private String insertOrgDictRow(String label) {
        // dict_value 用 label 保唯一 (uk_sys_dict_data_type_value 同型活行键重复拒)
        jdbc.update("insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort) "
                + "values ('assetOrg', ?, ?, 10)", label, label);
        return jdbc.queryForObject(
                "select id::text from sys_dict_data where dict_type = 'assetOrg' and dict_label = ?",
                String.class, label);
    }

    /** V325 重放 (幂等迁移, 照 loadV35 手法; 工作目录 = server/ surefire basedir) */
    private void replayV325() {
        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn,
                    new EncodedResource(new FileSystemResource(V325), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new AssertionError("V325 重放失败: " + V325, e);
        }
    }

    private String orgOf(String code) {
        return jdbc.queryForObject("select org from asset_item where code = ?", String.class, code);
    }

    private List<Object> itemIds() {
        return rows("assetItems").stream().map(r -> r.get("id")).toList();
    }

    private List<Object> logAssetIds() {
        return rows("assetLogs").stream().map(r -> r.get("assetId")).toList();
    }

    private List<Object> repairAssetCodes() {
        return rows("assetRepairs").stream().map(r -> r.get("assetCode")).toList();
    }

    /** 自建自清: 账号/员工档/清单/重名部门/字典夹具随用例走, 不污染同 JVM 他类 (资产表由父类清) */
    @AfterEach
    void cleanFixtures() {
        jdbc.update("delete from sys_user_scope_node where user_id in "
                + "(select id from sys_user where username like 'asset_ds_%')");
        jdbc.update("delete from hros_employee where emp_no like 'ASDS-%'");
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username like 'asset_ds_%')");
        jdbc.update("delete from sys_user where username like 'asset_ds_%'");
        jdbc.update("delete from hros_department where serial_no in ('DS-DUP-A', 'DS-DUP-B')");
        jdbc.update("delete from sys_dict_data where dict_type = 'assetOrg'");
        jdbc.update("delete from sys_dict_type where dict_type = 'assetOrg'");
    }
}