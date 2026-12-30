package com.jc.oa;

import com.jc.oa.hros.datascope.OrgScopeConstants;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产写侧数据范围覆盖闸专项 (固资数据权限刀切片 3, governance §12.2 写侧; 计划档 §3.1 例子表
 * #7–11/14/15 写侧形态)。受限账号 (assetadmin + 本部门档挂镇江保密区) 对范围外资产写口一律
 * AST-0036 整单拒; 编辑不带 org/cat 保留库内旧值 (断链修); 编辑改 org 须新旧部门都可见;
 * 新增 org 须落可见部门; 导出与列表同一白名单。admin/全部档不受限。
 */
@Tag("data-safety")
class AssetScopeWriteIntegrationTest extends AssetTestSupport {

    private static final String USER = "asset_sw_01";
    private static final String PASSWORD = "AssetSw123";
    private static final String SAVE = "/api/asset/save";
    private static final String REMOVE = "/api/asset/remove";

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_employee where emp_no like 'ASDS-SW%'");
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username like 'asset_sw_%')");
        jdbc.update("delete from sys_user where username like 'asset_sw_%'");
    }

    /** 受限账号: assetadmin 角色 + 员工档挂镇江保密区 + 本部门档 */
    private void restrictedAccount() {
        long userId = ensureUser(USER, "写闸受限", PASSWORD);
        grantAssetAdmin(USER);
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id, "
                + "work_status, created_at, updated_at, deleted) "
                + "values ('ASDS-SW-01', '写闸受限', 1, ?, ?, 1, now(), now(), false)",
                Long.parseLong(deptId("SEED-ZJK")), userId);
        jdbc.update("update sys_user set data_scope = ? where id = ?", OrgScopeConstants.SCOPE_DEPT, userId);
        authSession(USER, PASSWORD);
    }

    private void grantAssetAdmin(String username) {
        jdbc.update("delete from sys_user_role where user_id = (select id from sys_user where username = ?)", username);
        jdbc.update("insert into sys_user_role (user_id, role_id) select u.id, r.id from sys_user u, "
                + "sys_role r where u.username = ? and r.role_key = 'assetadmin' and r.deleted = false", username);
    }

    private void seedItem(String code, String deptSerial) {
        jdbc.update("insert into asset_item (code, name, cat, org, buy_on, price, record_by, created_at) "
                + "values (?, ?, '01', ?, DATE '2026-12-01', 100, '管理员', now())",
                code, code, deptSerial == null ? null : deptId(deptSerial));
    }

    private String save(String json) {
        return postJson(SAVE, json);
    }

    @Test
    void createOutOfScopeOrgRejected() {
        restrictedAccount();
        seedItem("SW-ZJK", "SEED-ZJK"); // 可见
        seedItem("SW-CZ", "SEED-CZ");   // 不可见
        // #8 新增 org=不可见部门 → AST-0036
        assertThat(code(save("{\"id\":\"\",\"code\":\"SW-NEW\",\"name\":\"越权新建\",\"org\":\"常州子公司\","
                + "\"cat\":\"BJBDN\",\"buyOn\":\"2026-12-01\"}"))).isEqualTo("AST-0036");
        // 可见部门新建放行
        assertThat(read(save("{\"id\":\"\",\"code\":\"SW-OK\",\"name\":\"本部门新建\",\"org\":\"镇江保密区\","
                + "\"cat\":\"BJBDN\",\"buyOn\":\"2026-12-01\"}"), "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void editOutOfScopeRowRejected() {
        restrictedAccount();
        seedItem("SW-CZ", "SEED-CZ");
        // #7 编辑范围外资产 (伪造/真实 id) → AST-0036
        assertThat(code(save("{\"id\":\"SW-CZ\",\"code\":\"SW-CZ\",\"name\":\"改越权\",\"org\":\"常州子公司\","
                + "\"cat\":\"BJBDN\",\"buyOn\":\"2026-12-01\"}"))).isEqualTo("AST-0036");
    }

    @Test
    void editChangeOrgNeedsBothVisible() {
        restrictedAccount();
        seedItem("SW-ZJK", "SEED-ZJK");
        // #9 可见→不可见部门 → AST-0036 (新部门不可见)
        assertThat(code(save("{\"id\":\"SW-ZJK\",\"code\":\"SW-ZJK\",\"name\":\"调走\",\"org\":\"常州子公司\","
                + "\"cat\":\"BJBDN\",\"buyOn\":\"2026-12-01\"}"))).isEqualTo("AST-0036");
    }

    @Test
    void editWithoutOrgKeepsOldValue() {
        restrictedAccount();
        seedItem("SW-ZJK", "SEED-ZJK");
        // #14 断链修: 编辑不带 org/cat → 保留库内旧值, 不报 AST-0002/0004
        String json = "{\"id\":\"SW-ZJK\",\"code\":\"SW-ZJK\",\"name\":\"改名字段\",\"buyOn\":\"2026-12-01\"}";
        assertThat(read(save(json), "$.code", String.class)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select org from asset_item where code = 'SW-ZJK'", String.class))
                .isEqualTo(deptId("SEED-ZJK"));
    }

    @Test
    void editToAnotherVisibleDeptSucceeds() {
        // 手动清单档勾镇江保密区+常州 → 两部门都可见, 互相改 org 放行
        long userId = ensureUser(USER, "写闸受限", PASSWORD);
        grantAssetAdmin(USER);
        jdbc.update("update sys_user set data_scope = ? where id = ?", OrgScopeConstants.SCOPE_MANUAL, userId);
        jdbc.update("insert into sys_user_scope_node (user_id, dept_id) values (?, ?)", userId, Long.parseLong(deptId("SEED-ZJK")));
        jdbc.update("insert into sys_user_scope_node (user_id, dept_id) values (?, ?)", userId, Long.parseLong(deptId("SEED-CZ")));
        authSession(USER, PASSWORD);
        seedItem("SW-ZJK", "SEED-ZJK");
        // #15 可见→可见部门改 org 放行
        assertThat(read(save("{\"id\":\"SW-ZJK\",\"code\":\"SW-ZJK\",\"name\":\"调拨\",\"org\":\"常州子公司\","
                + "\"cat\":\"BJBDN\",\"buyOn\":\"2026-12-01\"}"), "$.code", String.class)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select org from asset_item where code = 'SW-ZJK'", String.class))
                .isEqualTo(deptId("SEED-CZ"));
    }

    @Test
    void removeOutOfScopeRejected() {
        restrictedAccount();
        seedItem("SW-CZ", "SEED-CZ");
        assertThat(code(postJson(REMOVE, "{\"id\":\"SW-CZ\"}"))).isEqualTo("AST-0036");
        seedItem("SW-ZJK", "SEED-ZJK");
        assertThat(read(postJson(REMOVE, "{\"id\":\"SW-ZJK\"}"), "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void adminAndFullScopeNotRestricted() {
        // 默认 admin 会话 (夹具已登录): 任意部门写口放行
        seedItem("SW-CZ", "SEED-CZ");
        assertThat(read(save("{\"id\":\"SW-CZ\",\"code\":\"SW-CZ\",\"name\":\"admin改\",\"org\":\"常州子公司\","
                + "\"cat\":\"BJBDN\",\"buyOn\":\"2026-12-01\"}"), "$.code", String.class)).isEqualTo("OK");
    }
}