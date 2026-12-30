package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户对接人明细 (V295) 集成回归 —— 切片 1 (方案「客户对接人与项目选择 v1」§2.1/2.2)。
 *
 * <p>钉七件事: ① 迁移落号 + 表/索引/JSONB 列/旧列保留; ② 新建 0..N 与回读同序;
 * ③ 编辑按 id 改名不换号 (项目引用语义的前提); ④ 未出现者逻辑删、显式 [] 清空;
 * ⑤ 同名去重 first-wins; ⑥ contacts 键缺省 = 这次不改 (app 兼容), 别家/已删 id 忽略;
 * ⑦ 存量 contact_name 回填。报文一律 raw JSON, 验的是真实 wire 键名 (缺键语义只能这么验)。</p>
 */
public class CustomerContactTest extends CustomerTestSupport {

    private static final String SAVE = "/api/customer/save";

    // ---------------------------------------------------------------- ① 迁移

    @Test
    @DisplayName("V295 恰好落号一次; 对接人表/部分唯一索引/prj_project.customer_contacts 列都在, 旧两列保留")
    void v295AppliedWithSchemaAndLegacyColumns() {
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where version = '295'", Integer.class))
                .as("V295 在 flyway_schema_history 里恰好一行").isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables"
                + " where table_name = 'cus_customer_contact'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from pg_indexes"
                + " where indexname = 'uk_cus_customer_contact_name'", Integer.class))
                .as("同客户同名在册唯一 (部分唯一索引)").isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from information_schema.columns"
                + " where table_name = 'prj_project' and column_name = 'customer_contacts'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForList("select column_name from information_schema.columns"
                + " where table_name = 'cus_customer' and column_name in ('contact_name','contact_phone')",
                String.class)).contains("contact_name", "contact_phone");
    }

    // ---------------------------------------------------------------- ② 新建

    @Test
    @DisplayName("新建不带 contacts 键 = 空名单: 保存成功且回读 contacts=[] (D2 0 条合法)")
    void newCustomerWithoutContactsSavesEmptyList() {
        String json = save(null, "CT-A", "客户对接人甲", null);
        assertThat(contactsOf(json)).isEmpty();
        assertThat(activeCount(customerId("CT-A"))).isZero();
    }

    @Test
    @DisplayName("新建 2 位: 回读与库内同序 (trim 落库), 列表行包 CUSTOMERS 同源含名单")
    void newCustomerContactsRoundTrip() {
        String json = save(null, "CT-B", "客户对接人乙",
                "[{\"name\":\" 张三 \"},{\"name\":\"李四\"}]");
        long cid = customerId("CT-B");
        List<Map<String, Object>> echoed = contactsOf(json);
        List<Map<String, Object>> stored = dbContacts(cid);
        assertThat(namesOf(echoed)).containsExactly("张三", "李四");
        assertThat(namesOf(stored)).containsExactly("张三", "李四");
        assertThat(idsOf(echoed)).containsExactlyElementsOf(
                dbIds(stored).stream().map(String::valueOf).toList());
        // 列表行包 = GET /api/customers 行 (web CUSTOMERS 唯一水源), 抽屉编辑回显必须同形
        assertThat(namesOf(rowContacts(bootstrapRow("CT-B")))).containsExactly("张三", "李四");
    }

    // ---------------------------------------------------------------- ③ 编辑按 id

    @Test
    @DisplayName("编辑按 id 改名: 行 id 不变、在册行数不变 (项目引用不断)")
    void editRenamesByIdKeepingIds() {
        String created = save(null, "CT-C", "客户对接人丙",
                "[{\"name\":\"张三\"},{\"name\":\"李四\"}]");
        String customerId = read(created, "$.data.id", String.class);
        long cid = Long.parseLong(customerId);
        List<Long> before = dbIds(dbContacts(cid));
        String edited = save(customerId, "CT-C", "客户对接人丙",
                "[{\"id\":\"" + before.get(0) + "\",\"name\":\"张三丰\"},"
                        + "{\"id\":\"" + before.get(1) + "\",\"name\":\"李四\"}]");
        assertThat(idsOf(contactsOf(edited)))
                .containsExactly(String.valueOf(before.get(0)), String.valueOf(before.get(1)));
        assertThat(namesOf(contactsOf(edited))).containsExactly("张三丰", "李四");
        assertThat(dbIds(dbContacts(cid))).isEqualTo(before);
    }

    @Test
    @DisplayName("编辑删一位: 在册行数减一, 被删行仍在表内 (逻辑删, 不物理 DELETE)")
    void editOmittingOneSoftDeletesIt() {
        String created = save(null, "CT-D", "客户对接人丁",
                "[{\"name\":\"张三\"},{\"name\":\"李四\"}]");
        String customerId = read(created, "$.data.id", String.class);
        long cid = Long.parseLong(customerId);
        List<Long> before = dbIds(dbContacts(cid));
        String edited = save(customerId, "CT-D", "客户对接人丁",
                "[{\"id\":\"" + before.get(0) + "\",\"name\":\"张三\"}]");
        assertThat(contactsOf(edited)).hasSize(1);
        assertThat(activeCount(cid)).isEqualTo(1);
        assertThat(allCount(cid)).as("软删行留在表内").isEqualTo(2);
        assertThat(jdbc.queryForObject("select deleted from cus_customer_contact where id = ?",
                Boolean.class, before.get(1))).isTrue();
    }

    // ---------------------------------------------------------------- ⑤ 归一

    @Test
    @DisplayName("同名直调接口去重: trim + 丢空名 + 同名 first-wins 只留一条")
    void duplicateNamesCollapseToFirst() {
        String json = save(null, "CT-E", "客户对接人戊",
                "[{\"name\":\"张三\"},{\"name\":\" 张三 \"},{\"name\":\"\"}]");
        assertThat(namesOf(contactsOf(json))).containsExactly("张三");
        assertThat(activeCount(customerId("CT-E"))).isEqualTo(1);
    }

    // ---------------------------------------------------------------- ④/⑥ 缺键 vs 空数组

    @Test
    @DisplayName("编辑报文缺 contacts 键 = 这次不改 (app 兼容), 原名单原样保留")
    void absentContactsKeyKeepsExistingList() {
        String created = save(null, "CT-F", "客户对接人己",
                "[{\"name\":\"张三\"},{\"name\":\"李四\"}]");
        String customerId = read(created, "$.data.id", String.class);
        String edited = save(customerId, "CT-F", "客户对接人己", null);
        assertThat(namesOf(contactsOf(edited))).containsExactly("张三", "李四");
        assertThat(activeCount(Long.parseLong(customerId))).isEqualTo(2);
    }

    @Test
    @DisplayName("显式 contacts:[] = 清空 (逻辑删全部在册行)")
    void explicitEmptyArrayClears() {
        String created = save(null, "CT-G", "客户对接人庚", "[{\"name\":\"张三\"}]");
        String customerId = read(created, "$.data.id", String.class);
        long cid = Long.parseLong(customerId);
        String edited = save(customerId, "CT-G", "客户对接人庚", "[]");
        assertThat(contactsOf(edited)).isEmpty();
        assertThat(activeCount(cid)).isZero();
        assertThat(allCount(cid)).as("清空走逻辑删, 行仍在表内").isEqualTo(1);
    }

    @Test
    @DisplayName("别家客户 id / 已删 id 被忽略: 不新增不复活, 别家行与本客户软删行原样不变")
    void foreignAndDeletedIdsIgnored() {
        String a = save(null, "CT-H", "客户对接人辛", "[{\"name\":\"张三\"},{\"name\":\"李四\"}]");
        long aId = Long.parseLong(read(a, "$.data.id", String.class));
        String b = save(null, "CT-I", "客户对接人壬", "[{\"name\":\"王五\"}]");
        long bId = Long.parseLong(read(b, "$.data.id", String.class));
        long foreignId = dbIds(dbContacts(bId)).get(0);
        List<Long> aIds = dbIds(dbContacts(aId));
        // 先删 A 的第二位, 制造一条已删 id
        save(String.valueOf(aId), "CT-H", "客户对接人辛",
                "[{\"id\":\"" + aIds.get(0) + "\",\"name\":\"张三\"}]");
        long deletedId = aIds.get(1);
        String edited = save(String.valueOf(aId), "CT-H", "客户对接人辛",
                "[{\"id\":\"" + aIds.get(0) + "\",\"name\":\"张三\"},"
                        + "{\"id\":\"" + foreignId + "\",\"name\":\"外人\"},"
                        + "{\"id\":\"" + deletedId + "\",\"name\":\"复活\"}]");
        assertThat(idsOf(contactsOf(edited))).containsExactly(String.valueOf(aIds.get(0)));
        assertThat(activeCount(aId)).as("别家/已删 id 不新增").isEqualTo(1);
        assertThat(allCount(aId)).as("已删 id 不复活").isEqualTo(2);
        assertThat(nameOf(deletedId)).as("本客户软删行原样不变").isEqualTo("李四");
        assertThat(nameOf(foreignId)).isEqualTo("王五");
        assertThat(activeCount(bId)).as("别家客户名单不受影响").isEqualTo(1);
    }

    // ---------------------------------------------------------------- ⑦ 存量回填

    @Test
    @DisplayName("存量回填: contact_name 有值客户出现同名第一位 (迁移在空库已跑, 此处重放 V295 同一段 INSERT)")
    void legacyContactNameBackfills() {
        String code = "CT-J";
        insertCustomer(code, "客户对接人癸");
        long cid = customerId(code);
        jdbc.update("update cus_customer set contact_name = ' 王经理 ' where id = ?", cid);
        // V295 原文: 测试库建库时该段已在空库跑过无法直接观察, 这里重放同一段回填 (V295__customer_contacts.sql)
        jdbc.update("INSERT INTO cus_customer_contact (customer_id, name) "
                + "SELECT id, btrim(contact_name) FROM cus_customer "
                + "WHERE deleted = FALSE AND contact_name IS NOT NULL AND btrim(contact_name) <> ''");
        assertThat(dbContacts(cid)).extracting(r -> r.get("name")).containsExactly("王经理");
        assertThat(namesOf(rowContacts(bootstrapRow(code)))).containsExactly("王经理");
    }

    // ---------------------------------------------------------------- 夹具

    /** 新增/编辑共用报文: id=null 走新增; contactsJson=null = 整键不发 (验缺键语义) */
    private static String body(String id, String code, String name, String contactsJson) {
        String idPart = id == null ? "" : "\"id\":\"" + id + "\",";
        String contactsPart = contactsJson == null ? "" : ",\"contacts\":" + contactsJson;
        String template = "{%s\"code\":\"%s\",\"name\":\"%s\",\"short\":\"\",\"industry\":[],"
                + "\"bizOwners\":[\"林川\"],\"status\":\"启用\",\"note\":\"\",\"invoices\":[]%s}";
        return template.formatted(idPart, code, name, contactsPart);
    }

    private String save(String id, String code, String name, String contactsJson) {
        String json = postJson(SAVE, body(id, code, name, contactsJson));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        return json;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> contactsOf(String json) {
        return read(json, "$.data.contacts", List.class);
    }

    private static List<String> namesOf(List<Map<String, Object>> contacts) {
        return contacts.stream().map(c -> (String) c.get("name")).toList();
    }

    private static List<String> idsOf(List<Map<String, Object>> contacts) {
        return contacts.stream().map(c -> (String) c.get("id")).toList();
    }

    private long customerId(String code) {
        return jdbc.queryForObject("select id from cus_customer where code = ?", Long.class, code);
    }

    private List<Map<String, Object>> dbContacts(long customerId) {
        return jdbc.queryForList("select id, name from cus_customer_contact"
                + " where customer_id = ? and deleted = false order by id", customerId);
    }

    private static List<Long> dbIds(List<Map<String, Object>> rows) {
        return rows.stream().map(r -> ((Number) r.get("id")).longValue()).toList();
    }

    private int activeCount(long customerId) {
        return jdbc.queryForObject("select count(*) from cus_customer_contact"
                + " where customer_id = ? and deleted = false", Integer.class, customerId);
    }

    private int allCount(long customerId) {
        return jdbc.queryForObject("select count(*) from cus_customer_contact"
                + " where customer_id = ?", Integer.class, customerId);
    }

    private String nameOf(long contactId) {
        return jdbc.queryForObject("select name from cus_customer_contact where id = ?",
                String.class, contactId);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> bootstrapRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("customers");
        return rows.stream().filter(r -> code.equals(r.get("code"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rowContacts(Map<String, Object> row) {
        return (List<Map<String, Object>>) row.get("contacts");
    }
}