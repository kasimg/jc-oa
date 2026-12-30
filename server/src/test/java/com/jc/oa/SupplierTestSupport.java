package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.supplier.entity.SupChangeLogEntity;
import com.jc.oa.supplier.entity.SupContactEntity;
import com.jc.oa.supplier.entity.SupInviteEntity;
import com.jc.oa.supplier.mapper.SupChangeLogMapper;
import com.jc.oa.supplier.mapper.SupContactMapper;
import com.jc.oa.supplier.mapper.SupInviteMapper;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.LinkedHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商域集成测试公共夹具 (D-sup) —— 照 ProjectTestSupport 模式: 真 HTTP + Session Cookie,
 * 冒烟账号不碰 admin 口令; checkstyle 300 行上限倒逼用例拆类 (读/邀约/维护/变更/门户 五面)。
 */
public abstract class SupplierTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "sup_smoke";
    protected static final String SMOKE_NAME = "供应商域冒烟账号";
    protected static final String SMOKE_PASSWORD = "SupSmoke123";

    @Autowired
    protected SupInviteMapper inviteMapper;
    @Autowired
    protected SupContactMapper contactMapper;
    @Autowired
    protected SupChangeLogMapper changeLogMapper;
    @Autowired
    protected JdbcTemplate jdbc;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        smokeUserId = ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        grantAdminRole(SMOKE_USER);
        // 他域测试/seed 会用显式 id 插 sup_supplier 桩 (不推进 identity 序列),
        // 不复位则本域首个 invite 主键撞档 → 复位到 max(id) (与 seed 末尾 setval 同口径)。
        // 下限抬到 9200 = 全仓唯一「擦除带」上界 +1: settle 系 @BeforeEach 删
        // [9100,9199] 供应商桩但不删已激活的 sys_user, invite 落带内会「档案被擦、
        // 账号成孤儿、下一轮同 id 再邀约撞已激活账号」(s9104 activated=true≠false,
        // 2026-10-31 full 三红实证)。invite 恒在擦除带之上 ⇒ 账号只挂在不会被擦的
        // id 上, 同 id 复用整类不可能。100 那版 (77f9bed8) 只治了演示档 1~12 抢 s000x。
        // 新增更高的擦除带时必须同步抬这里 (带在上、invite 在下必撞)。
        jdbc.execute("select setval(pg_get_serial_sequence('sup_supplier','id'), "
                + "greatest((select coalesce(max(id), 0) from sup_supplier), 9200))");
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    /** 指定会话 POST (BP3: 门户激活建立的供应商会话直提 change-submit 走写闸) */
    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 指定会话 GET (B6b: 门户会话读本档草稿 /api/portal/draft) */
    protected String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /**
     * 角色实例层载体 upsert (base + 树点, 形状同 db/seed/auth.sql §4; WriteGateIntegrationTest.seedRoleCarrier 同构):
     * 测试库只跑 Flyway 不灌 seed, 预置角色无载体 = 写闸点集为空。do update 覆盖 —— 同 fork 别的测试类
     * 留下的载体不作数, 本域用例要什么点就灌什么点。
     */
    protected void seedRoleCarrier(String roleKey, String base, String... points) {
        String acts = String.join(",", Arrays.stream(points).map(p -> "\"" + p + "\"").toList());
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, ('{"base":"%s","points":[%s]}'::jsonb)
                from sys_role r where r.role_key = ?
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """.formatted(base, acts), roleKey);
    }

    /** supplier 角色最小点集载体: 门户会话直提 change-submit / draft-save 过写闸 (act:supplier.selfEdit 一点即够) */
    protected void seedSupplierSelfEdit() {
        seedRoleCarrier("supplier", "supplier", "act:supplier.selfEdit");
    }

    /** 匿名 GET (门户邀约落地页: 无 Cookie, 一次性 token 即凭证) */
    protected String getAnon(String path) {
        ResponseEntity<String> resp = rest.getForEntity(path, String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 匿名 POST (门户端点: 无 Cookie) */
    protected String postAnon(String path, Object body) {
        ResponseEntity<String> resp = rest.postForEntity(path, body, String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 读端点原始报文 (JSON 线上证据轨: number/null 形状) */
    protected String endpointRaw(String key) {
        return TestTableReader.raw(rest, cookieHeader(cookie), key);
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** tables.suppliers 里按档案编号取行, 缺行即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> supplierRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("suppliers");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    /** 信封取值简写 */
    protected static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    /** 直连 jdbc 插供应商主档桩 (identity 列显式 id 需 OVERRIDING; 缺则补), NOT NULL 列全给占位 */
    protected void insertSupplier(long id, String name, int status) {
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, legal_name,
                    register_country, register_address, registered_capital, founded_on,
                    revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                    person_id_type, person_id_no, person_id_expiry, status, headcount)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, false, '数据标注', '法人甲', '成都市', '高新区天府三街', 100,
                    DATE '2020-01-01', 30, 6, true, true, '居民身份证', ?, DATE '2030-12-31', ?, 5)
                on conflict (id) do nothing
                """, id, name, "IDNO" + id, status);
    }

    /** 直连 mapper 插联系人 (role: 1 主 2 备 3 普通; is_main 同步) */
    protected long insertContact(long supplierId, String name, String phone, int role) {
        SupContactEntity row = new SupContactEntity();
        row.setSupplierId(supplierId);
        row.setName(name);
        row.setPhone(phone);
        row.setContactRole(role);
        row.setIsMain(role == 1);
        contactMapper.insert(row);
        return row.getId();
    }

    /** 直连 mapper 插邀约 token (expiresAtMinutes 负数造过期行) */
    protected String insertInvite(long supplierId, String token, long expiresAtMinutes) {
        SupInviteEntity row = new SupInviteEntity();
        row.setSupplierId(supplierId);
        row.setToken(token);
        row.setExpiresAt(LocalDateTime.now().plusMinutes(expiresAtMinutes));
        inviteMapper.insert(row);
        return token;
    }

    /** 直连 mapper 插留痕 (created_at 显式给值定序; created_by 指冒烟账号 → who 反查) */
    protected void insertLog(long supplierId, String field, String from, String to, String at) {
        SupChangeLogEntity row = new SupChangeLogEntity();
        row.setSupplierId(supplierId);
        row.setFieldKey(field);
        row.setOldValue(from);
        row.setNewValue(to);
        row.setCreatedBy(smokeUserId);
        row.setCreatedAt(LocalDateTime.parse(at.replace(' ', 'T')));
        changeLogMapper.insert(row);
    }

    /** /invite 最小调用, 返回 data (id/url/token/expiresAt/account) */
    protected Map<String, Object> invite(String name) {
        return read(post("/api/supplier/invite", Map.of("name", name)), "$.data", Map.class);
    }

    /** /save 或 /change-submit 的最小合法 body (企业类型带全必填; 可变 Map, 用例可增删字段)。
     *  乙3 起 SupplierFormatGuard 挂闸: phone 11 位 / usci 18 位字符集 / legalIdNo 过校验位 /
     *  acct 纯数字 9~25 —— 旧占位 ("USCI-S-xxxx" 等) 会被 SUP-0018 拦, 全部换成按编号派生的合法值 */
    protected Map<String, Object> profileBody(String code, String name) {
        String digits = code.replaceAll("\\D", "");
        String d4 = digits.length() >= 4
                ? digits.substring(digits.length() - 4)
                : String.format("%04d", digits.isEmpty() ? 0 : Integer.parseInt(digits));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("type", "企业");
        body.put("cat", "数据标注");
        body.put("legal", "法人甲");
        body.put("usci", "91350211MA" + d4 + "0000");
        body.put("licenseExp", "2030-12-31");
        // 校验位合法的 18 位样例号 (legal_id_no 无唯一约束, 各档可共用)
        body.put("legalIdNo", "110101199003070003");
        body.put("contacts", List.of(
                new LinkedHashMap<>(Map.of("name", "联系人一", "phone",
                        "1380000" + d4, "role", "主对接人")),
                new LinkedHashMap<>(Map.of("name", "联系人二", "phone",
                        "1390000" + d4, "role", "普通"))));
        body.put("accounts", List.of(
                new LinkedHashMap<>(Map.of("bank", "招商银行", "acct", "6225" + d4 + "0000",
                        "holder", name))));
        return body;
    }

}
