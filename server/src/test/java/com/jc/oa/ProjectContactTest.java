package com.jc.oa;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目多选客户对接人 (V295, 方案「客户对接人与项目选择 v1」切片 2) 集成回归。
 *
 * <p>钉七件事: ① create 缺键 = 空数组 (库内 '[]'); ② 带本客户 id 存字符串数组、回显按序姓名
 * (trim/去重); ③ 带别家客户 id 拒 PRJ-0039 且不落项目; ④ update 缺键保持现值; ⑤ 显式 [] 清空;
 * ⑥ update 带别家 id 拒 PRJ-0039 且库内名单不变; ⑦ 对接人改名/逻辑删后项目行姓名跟随/少一位
 * (读侧现查, 项目不存姓名)。</p>
 */
public class ProjectContactTest extends ProjectPersonnelFixture {

    private long customerA;
    private long customerB;
    private long aFirst;
    private long aSecond;
    private long bOnly;

    @BeforeEach
    void seedContactPools() {
        customerA = personnelCustomerPool("林川");
        customerB = upsertCustomerB();
        jdbc.update("delete from cus_customer_contact where customer_id in (?, ?)", customerA, customerB);
        aFirst = insertContact(customerA, "张三");
        aSecond = insertContact(customerA, "李四");
        bOnly = insertContact(customerB, "王五");
    }

    // ---------------------------------------------------------------- create

    @Test
    void createWithoutContactsKeyDefaultsToEmptyArray() {
        String json = createWithoutKey("对接人缺键项目");
        String code = codeOf(json);
        assertThat(read(json, "$.data.customerContacts", List.class)).isEmpty();
        assertThat(storedJson(code)).isEqualTo("[]");
    }

    @Test
    void createStoresIdsAndEchoesNamesInOrder() {
        String json = create("对接人双选项目", List.of(" " + aFirst + " ", String.valueOf(aFirst),
                "", String.valueOf(aSecond)));
        String code = codeOf(json);
        List<Map<String, Object>> echoed = contactsOf(json);
        assertThat(names(echoed)).containsExactly("张三", "李四");
        assertThat(echoed).extracting(c -> c.get("id"))
                .containsExactly(String.valueOf(aFirst), String.valueOf(aSecond));
        assertThat(storedIds(code)).containsExactly(String.valueOf(aFirst), String.valueOf(aSecond));
    }

    @Test
    void createWithForeignCustomerContactRejected() {
        String json = create("对接人别家项目", List.of(String.valueOf(bOnly)));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0039");
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = ?",
                Integer.class, "对接人别家项目")).isZero();
    }

    // ---------------------------------------------------------------- update

    @Test
    void updateWithoutKeyKeepsExistingContacts() {
        String code = codeOf(create("对接人更新缺键项目",
                List.of(String.valueOf(aFirst), String.valueOf(aSecond))));
        List<String> before = storedIds(code);
        String updated = update(code, "对接人更新缺键项目", null, false);
        assertThat(read(updated, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(updated, "$.data.customerContacts", List.class)).hasSize(2);
        assertThat(storedIds(code)).isEqualTo(before);
    }

    @Test
    void updateExplicitEmptyArrayClears() {
        String code = codeOf(create("对接人清空项目", List.of(String.valueOf(aFirst))));
        String updated = update(code, "对接人清空项目", List.of(), true);
        assertThat(read(updated, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(updated, "$.data.customerContacts", List.class)).isEmpty();
        assertThat(storedJson(code)).isEqualTo("[]");
    }

    @Test
    void updateWithForeignContactRejectedAndStoredListUnchanged() {
        String code = codeOf(create("对接人更新别家项目", List.of(String.valueOf(aFirst))));
        List<String> before = storedIds(code);
        String updated = update(code, "对接人更新别家项目", List.of(String.valueOf(bOnly)), true);
        assertThat(read(updated, "$.code", String.class)).isEqualTo("PRJ-0039");
        assertThat(storedIds(code)).isEqualTo(before);
    }

    // ---------------------------------------------------------------- 读侧现查

    @Test
    void renameContactFlowsIntoProjectRow() {
        String code = codeOf(create("对接人改名项目", List.of(String.valueOf(aFirst))));
        jdbc.update("update cus_customer_contact set name = '张三丰' where id = ?", aFirst);
        List<Map<String, Object>> contacts = contactsOf(projectRow(code));
        assertThat(names(contacts)).containsExactly("张三丰");
        assertThat(contacts.get(0).get("id")).isEqualTo(String.valueOf(aFirst));
    }

    @Test
    void softDeletedContactDisappearsFromProjectRow() {
        String code = codeOf(create("对接人删人项目",
                List.of(String.valueOf(aFirst), String.valueOf(aSecond))));
        jdbc.update("update cus_customer_contact set deleted = true where id = ?", aSecond);
        assertThat(names(contactsOf(projectRow(code)))).containsExactly("张三");
    }

    // ---------------------------------------------------------------- 夹具/取数

    private long upsertCustomerB() {
        jdbc.update("insert into cus_customer (name, code, biz_owners, biz_owner)"
                + " select '对接人测试客户乙', 'PCT-B', '林川', '林川' where not exists"
                + " (select 1 from cus_customer where code = 'PCT-B')");
        return jdbc.queryForObject("select id from cus_customer where code = 'PCT-B'", Long.class);
    }

    private long insertContact(long customerId, String name) {
        jdbc.update("insert into cus_customer_contact (customer_id, name) values (?, ?)", customerId, name);
        return jdbc.queryForObject("select id from cus_customer_contact"
                + " where customer_id = ? and name = ? and deleted = false", Long.class, customerId, name);
    }

    private String createWithoutKey(String name) {
        return post("/api/project/create", createBody(name));
    }

    private String create(String name, List<String> contacts) {
        Map<String, Object> body = createBody(name);
        body.put("customerContacts", contacts);
        return post("/api/project/create", body);
    }

    private Map<String, Object> createBody(String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("customer", String.valueOf(customerA));
        body.put("pms", List.of("管理员"));
        body.put("bizOwners", List.of("林川"));
        body.put("started", "2026-09-01");
        return body;
    }

    private String update(String code, String name, List<String> contacts, boolean withKey) {
        Map<String, Object> body = new HashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("started", "2026-09-01");
        if (withKey) {
            body.put("customerContacts", contacts);
        }
        return post("/api/project/update", body);
    }

    private String codeOf(String json) {
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        return read(json, "$.data.id", String.class);
    }

    private String storedJson(String code) {
        return jdbc.queryForObject("select customer_contacts::text from prj_project where code = ?",
                String.class, code);
    }

    private List<String> storedIds(String code) {
        return jdbc.queryForList("select jsonb_array_elements_text(customer_contacts)"
                + " from prj_project where code = ?", String.class, code);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> contactsOf(String json) {
        return read(json, "$.data.customerContacts", List.class);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> contactsOf(Map<String, Object> row) {
        return (List<Map<String, Object>>) row.get("customerContacts");
    }

    private static List<String> names(List<Map<String, Object>> contacts) {
        return contacts.stream().map(c -> (String) c.get("name")).toList();
    }
}