package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.customer.dto.CustomerSaveRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 批 2/4 多账号视角契约 (设计稿 §9): 真 HTTP + Session Cookie, 同一批数据逐个身份看各域读端点 ——
 * admin 全量原样; pm 客户两键整键不发 (B4 数据钉, denyBases+=pm; 字段级 V45 简称档格保留但
 * 随整键拦除对 pm 不再出线); employee 客户两键整键不发;
 * 写端点回读同链 (pm 保存客户拿回的行是收窄后的, 写一次不白捡全字段 —— 写回读走 Jackson
 * 全局 filter 不经读链 denyBases, B4 不翻此格);
 * 批 4 行范围 (data_scope=5): pm 只见自己项目与衍生报销、跨 PM 聚合键不发、employee 行空键在。
 */
public class NarrowedViewIntegrationTest extends OaIntegrationTest {

    private static final String PASSWORD = "Narrow123";

    @Autowired
    TestRestTemplate rest;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;

    private String fullCookie;
    private String pmCookie;
    private String employeeCookie;

    @BeforeEach
    void seedCustomerAndSessions() {
        // 测试库只跑 Flyway, 预置角色 key 是 V4 旧名; baseOf 回落 role_key 找 BASES 目录,
        // 旧 key 找不到会落 orElse=admin (全通) —— 先照 db/seed/auth.sql 同款改名对齐
        jdbc.execute("update sys_role set role_key = 'pdirector' where role_key = 'project-director'");
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        jdbc.execute("update sys_role set role_key = 'employee' where role_key = 'staff'");
        // 批 4 行范围载体: V4 的 pm data_scope=1 (迁移期快照), dev seed=5 —— 行裁只在 5 生效
        jdbc.execute("update sys_role set data_scope = 5 where role_key = 'pm'");

        seedCustomerRows();
        seedProjectRows();

        // 批 3 写闸: /api/customer/save 挂 customer.edit 点。测试库无载体点, pm 会被写闸拒 ——
        // 在实例层载体给 pm 角色补 act:customer.edit (dev 矩阵无「pm 既能写客户又脱敏」的组合,
        // 这里造出来正是要钉的回归: 脱敏角色持写点时, 回读必须仍走收窄链, 写一次不白捡全字段)。
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id,
                       '{"base":"pm","points":["act:project.stages","act:customer.edit"]}'::jsonb
                from sys_role r where r.role_key = 'pm'
                on conflict (biz_object, biz_id)
                do update set data = excluded.data, deleted = false
                """);
        // 全量视角对照 = bdirector 基线 (money=true, 客户可见, scope=all);
        // 不用 admin 账号 —— 首登强制改密闸 403, 且 AuthChainTest 钉着 admin 的 must_change_password 状态
        fullCookie = login(asUserWithRole("narrow_full", "narrow_full", "bdirector"), PASSWORD);
        pmCookie = login(asUserWithRole("narrow_pm", "narrow_pm", "pm"), PASSWORD);
        employeeCookie = login(asUserWithRole("narrow_emp", "narrow_emp", "employee"), PASSWORD);
    }

    /** 客户档案两行 (显式 id 9700 段哨兵, DBG 纪律; 9700002 空简称钉 R5 保真) */
    private void seedCustomerRows() {
        jdbc.update("delete from cus_customer_invoice where customer_id in (9700001, 9700002)");
        jdbc.update("delete from cus_customer where id in (9700001, 9700002)");
        jdbc.update("""
                insert into cus_customer (id, name, code, short_name, industry, contact_name,
                    contact_phone, status, biz_owners, biz_owner, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9700001, '北京望春科技有限公司', 'C990', '望春', '信息传输', '赵六',
                    '13900000000', 0, '管理员', '管理员', now(), now(), false),
                       (9700002, '上海无简称科技有限公司', 'C991', '', '信息传输', '赵六',
                    '13900000001', 0, '管理员', '管理员', now(), now(), false)
                """);
        jdbc.execute("select setval(pg_get_serial_sequence('cus_customer','id'), " // 避开 91880001~91880008 桩段
                + "greatest((select coalesce(max(id), 0) from cus_customer where id < 91880000), 1))");
    }

    /** 批 4 行级行: P-A 归 narrow_pm (mine 命中), P-B 归别人; 报销两行分别挂两项目 */
    private void seedProjectRows() {
        jdbc.update("delete from reim_reimbursement where id in (9700001, 9700002)");
        jdbc.update("delete from prj_pricing where project_id in (9700002, 9700003)");
        jdbc.update("delete from prj_project where id in (9700002, 9700003)");
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, acceptance_stages, tags, status,
                    customer_id, pm, pms, biz_owners, biz_owner, insider_count, members, created_by, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9700002, 'PRJ-NA', '行裁命中项目', DATE '2026-09-01', '[]'::jsonb, '[]'::jsonb, 1,
                    9700001, 'narrow_pm', '["narrow_pm"]'::jsonb, '["管理员"]'::jsonb, '管理员', 0, '[]'::jsonb, 1, now(), now(), false),
                       (9700003, 'PRJ-NB', '行裁不命中项目', DATE '2026-09-01', '[]'::jsonb, '[]'::jsonb, 1,
                    9700001, 'narrow_full', '["narrow_full"]'::jsonb, '["管理员"]'::jsonb, '管理员', 0, '[]'::jsonb, 1, now(), now(), false)
                """);
        resetSequence("prj_project");
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, amount, reason,
                    fee_type, project_id, project_name, created_by, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9700001, 'BX-NA-001', 1, 'narrow_pm', 100, '行裁命中报销', 1, 9700002,
                    '行裁命中项目', 1, now(), now(), false),
                       (9700002, 'BX-NA-002', 1, 'narrow_pm', 200, '行裁不命中报销', 1, 9700003,
                    '行裁不命中项目', 1, now(), now(), false)
                """);
        jdbc.execute("select setval(pg_get_serial_sequence('reim_reimbursement','id'), "
                + "greatest((select max(id) from reim_reimbursement), 1))");
        jdbc.update("delete from cus_contract where id in (9700101, 9700102)"); // T-304: 9700101 挂 P-A, 9700102 只挂 P-B
        jdbc.update("""
                insert into cus_contract (id, no, name, customer_id, kind, amount, tax_rate,
                    signed_on, from_date, to_date, owner, terms, files, project_ids, note,
                    created_by, created_at, updated_at, deleted)
                OVERRIDING SYSTEM VALUE
                values (9700101, 'FA2-HT-NA-1', 'T304命中合同', 9700001, '单项合同', 100, 6,
                    DATE '2026-01-01', DATE '2026-01-01', DATE '2026-12-31', 'narrow',
                    '[]'::jsonb, '[]'::jsonb, '["PRJ-NA"]'::jsonb, '', 1, now(), now(), false),
                       (9700102, 'FA2-HT-NA-2', 'T304不命中合同', 9700001, '单项合同', 200, 6,
                    DATE '2026-01-01', DATE '2026-01-01', DATE '2026-12-31', 'narrow',
                    '[]'::jsonb, '[]'::jsonb, '["PRJ-NB"]'::jsonb, '', 1, now(), now(), false)
                """);
    }

    @Test
    @DisplayName("商务总监视角 (money=true, 客户可见): customers 行原样 (真名/简称都在); 空简称保真空串不回退全称")
    void fullBaseSeesCustomersVerbatim() {
        Map<String, Object> customer = byId(rows(fullCookie, "customers"), "9700001");
        assertThat(customer.get("name")).isEqualTo("北京望春科技有限公司");
        assertThat(customer.get("short")).isEqualTo("望春");
        // B2 行包拆分: 列表行包无 ar 现算键 (详情/写回读才有) —— 端点轨该格翻形状钉
        assertThat(customer).doesNotContainKey("ar");
        // R5 翻案 (2026-11-07, 总板 280): 空简称保真下发空串, 不再装配期回退全称 ——
        // 回退值给简称可见档泄漏真名; 显示层回退由前端按本账号可见的名称格自补
        Map<String, Object> emptyShort = byId(rows(fullCookie, "customers"), "9700002");
        assertThat(emptyShort.get("name")).isEqualTo("上海无简称科技有限公司");
        assertThat(emptyShort.get("short")).isEqualTo("");
    }

    @Test
    @DisplayName("pm 视角 (B4 数据钉): customers/custMap 整键不发 —— V45 简称档字段格随整键拦除退役")
    void pmIsDeniedCustomerKeys() {
        assertThat(rows(pmCookie, "customers")).isNull();
        assertThat(rows(pmCookie, "custMap")).isNull();
        // 项目/看板页 B3 起断奶 customers 吃行内字段, 整键拦除不伤 pm 正常路径
        assertThat(rows(pmCookie, "projects")).isNotNull();
        assertThat(rows(pmCookie, "messages")).isNotNull();
    }

    @Test
    @DisplayName("employee 视角: customers/custMap 整键不发 (denyBases), 其余键照常")
    void employeeIsDeniedCustomerKeys() {
        assertThat(rows(employeeCookie, "customers")).isNull();
        assertThat(rows(employeeCookie, "custMap")).isNull();
        assertThat(rows(employeeCookie, "projects")).isNotNull();
        assertThat(rows(employeeCookie, "messages")).isNotNull();
    }

    @Test
    @DisplayName("批 4 行范围: pm 只见自己项目 (P-A), 衍生报销连带裁剪, settleBills 并集裁行, urgeLogs 仍整键不发")
    void pmScopeNarrowsProjectRowsAndDerivatives() {
        assertThat(rows(pmCookie, "projects")).extracting(p -> p.get("id")).containsExactly("PRJ-NA");
        assertThat(rows(pmCookie, "reimbursements")).extracting(r -> r.get("id")).containsExactly("BX-NA-001");
        // 2026-12-17 数据域页签权限: settleBills 移出 MINE_DROP_KEYS, 改按项目并集裁行 (无可见单=空数组);
        // urgeLogs 留 DROP 仍整键不发
        assertThat(JsonPath.<List<Object>>read(rowsRaw(pmCookie, "settleBills"), "$.data.rows")).isEmpty();
        assertThat(JsonPath.<Object>read(rowsRaw(pmCookie, "urgeLogs"), "$.data.rows")).isNull();
    }

    /** 读端点原始报文 (为取「整键不发 rows=null」与「空数组 rows=[]」之分) */
    private String rowsRaw(String session, String key) {
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @Test
    @DisplayName("T-304 行范围: pm 合同行按 projectIds 任一命中裁剪 —— 自己项目的合同可见, 别人的不发")
    void pmScopeNarrowsContractRowsByProjectIds() {
        assertThat(rows(pmCookie, "contracts")).extracting(c -> c.get("no"))
                .containsExactly("FA2-HT-NA-1");
        // all 基线对照: 两行都不被行裁掉
        assertThat(rows(fullCookie, "contracts")).extracting(c -> c.get("no"))
                .contains("FA2-HT-NA-1", "FA2-HT-NA-2");
    }

    @Test
    @DisplayName("批 4 行范围: employee 无项目归属 → projects 键在但空数组 (0 行合法)")
    void employeeScopeLeavesProjectsEmptyButPresent() {
        assertThat(rows(employeeCookie, "projects")).isEmpty();
        // 词表外键不裁: suppliers 照发 (键级 scope=all)
        assertThat(rows(employeeCookie, "suppliers")).isNotNull();
    }

    @Test
    @DisplayName("批 4 行范围: all 基线 (bdirector) 目标行全发 —— 角色scope求交的对照格")
    void allScopeBaselineSeesEveryRow() {
        // 共享临时库: 其他域契约测试的哨兵行也在, 只断目标行不被行裁掉
        assertThat(rows(fullCookie, "projects")).extracting(p -> p.get("id"))
                .contains("PRJ-NA", "PRJ-NB");
        assertThat(rows(fullCookie, "reimbursements")).extracting(r -> r.get("id"))
                .contains("BX-NA-001", "BX-NA-002");
        assertThat(rows(fullCookie, "settleBills")).isNotNull();
        assertThat(rows(fullCookie, "urgeLogs")).isNotNull();
    }

    @Test
    @DisplayName("写端点回读同链: pm 保存客户拿回的是收窄后的行 (name 代号+short 简称+无 ar), 不是全字段")
    void writeEchoFollowsTheSameChain() {
        // 编辑同闸 (2026-10-28): 商务负责人恒必填, 编辑夹具带原名单
        CustomerSaveRequest req = new CustomerSaveRequest("9700001", "北京望春科技有限公司",
                "C990", "望春", List.of("信息传输"), List.of("赵六"), "赵七", "13911112222", "启用",
                "回读同链用例", List.of(), null);
        ResponseEntity<String> resp = rest.exchange("/api/customer/save", HttpMethod.POST,
                new HttpEntity<>(req, cookieHeader(pmCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).contains("\"code\":\"OK\"");
        Map<String, Object> echoed = JsonPath.parse(resp.getBody()).read("$.data");
        assertThat(echoed.get("name")).isEqualTo("C990");
        assertThat(echoed.get("short")).isEqualTo("望春"); // FA3 刀 2 换格: 回读同吃简称档 (V45 pm 档)
        assertThat(echoed).doesNotContainKey("ar");
    }

    // ---------- 夹具 ----------

    /** 现建账号并挂预置角色, 回登录请求体用的用户名 */
    private String asUserWithRole(String username, String nickname, String roleKey) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(PASSWORD));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?) "
                + "on conflict (user_id, role_id) do nothing", userId, roleId);
        return username;
    }

    private String login(String username, String password) {
        return loginSession(username, password);
    }

    /** 读端点行 (B9b 端点轨): GET /api/<key> 的 $.data.rows; 整键不发 = null (与聚合缺键同判) */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rows(String cookie, String key) {
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return (List<Map<String, Object>>) JsonPath.parse(resp.getBody()).read("$.data['rows']", Object.class);
    }

    /** 按哨兵 id 取行 (customers 按 code 升序, 共享库他域桩行会抢 first —— 顺序无关取行) */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> byId(List<Map<String, Object>> rows, String id) {
        return rows.stream()
                .filter(r -> id.equals(r.get("id"))).findFirst().orElseThrow();
    }
}
