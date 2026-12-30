package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 换客户解除旧关联的拒绝与回滚 (ticket 06): 目标重名、人员校验失败、保存时权限回收均拒绝,
 * 主档/人员/合同/询报价/变更记录完整保留原状且无成功日志.
 */
@Tag("data-safety")
class ProjectCustomerUnlinkRejectTest extends ProjectCustomerUnlinkSupport {

    private void assertOriginal(String code, String name, String contractNo, String inquiryId,
            long contactId, String contactName, int logsBefore) {
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("customer", pool).containsEntry("name", name)
                .containsEntry("pms", List.of("沈枭雄")).containsEntry("bizOwners", List.of("林川"))
                .containsEntry("customerChangeHasLinks", true);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> contacts = (List<Map<String, Object>>) row.get("customerContacts");
        assertThat(contacts).hasSize(1);
        assertThat(contacts.get(0)).containsEntry("id", String.valueOf(contactId))
                .containsEntry("name", contactName);
        assertThat(logCount(code)).isEqualTo(logsBefore);
        Map<String, Object> contract = contractRowByNo(contractNo);
        assertThat(contract).containsEntry("customer", pool).containsEntry("name", "拒绝保留合同");
        assertThat((List<String>) contract.get("projectIds")).containsExactly(code);
        Map<String, Object> inquiry = inquiryRowById(inquiryId);
        assertThat(inquiry).containsEntry("customerId", pool)
                .containsEntry("projectId", String.valueOf(pidOf(code))).containsEntry("projectCode", code);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("目标客户已有同名在册项目: 拒绝换客户, 主档/人员/合同/询报价/日志原状保留")
    void targetNameConflictKeepsAllOriginal() {
        long customerId = Long.parseLong(pool);
        long targetId = upsertCustomer("PEB06-NAME-" + sfx, "重名目标客户" + sfx, "林川,周颖");
        String name = "跨客户重名项目" + sfx;
        long contactId = insertContact(customerId, "重名保留对接" + sfx);
        String code = createBasicProject(name);
        setContact(code, name, contactId);
        String contractNo = "HT-PEB06-RN-" + sfx;
        saveContract(contractNo, "拒绝保留合同", customerId, List.of(code));
        String inquiryId = createInquiry(customerId, code);
        String other = post("/api/project/create", Map.of("name", name, "customer", String.valueOf(targetId),
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"), "started", "2026-09-01"));
        assertThat(read(other, "$.code", String.class)).as(other).isEqualTo("OK");
        int logsBefore = logCount(code);

        Map<String, Object> move = switchBody(code, name, String.valueOf(targetId));
        move.put("bizOwners", List.of("林川"));
        String rejected = post("/api/project/update", move);
        assertThat(read(rejected, "$.code", String.class)).as(rejected).isEqualTo("PRJ-0022");
        assertThat(read(rejected, "$.message", String.class)).contains("同名");
        assertOriginal(code, name, contractNo, inquiryId, contactId, "重名保留对接" + sfx, logsBefore);
    }

    @Test
    @DisplayName("人员校验失败 (无交集/旧客户专属商务/旧客户对接人): 均拒绝且关联与主档/人员不变")
    void personnelFailureKeepsAllOriginal() {
        long customerId = Long.parseLong(pool);
        String disjoint = String.valueOf(upsertCustomer("PEB06-DJ-" + sfx, "无交集目标客户" + sfx, "钱七"));
        String name = "人员校验关联项目" + sfx;
        long contactId = insertContact(customerId, "校验保留对接" + sfx);
        String code = createBasicProject(name);
        setContact(code, name, contactId);
        String contractNo = "HT-PEB06-RJ-" + sfx;
        saveContract(contractNo, "拒绝保留合同", customerId, List.of(code));
        String inquiryId = createInquiry(customerId, code);
        int logsBefore = logCount(code);

        Map<String, Object> omit = switchBody(code, name, disjoint);
        assertThat(read(post("/api/project/update", omit), "$.code", String.class)).isEqualTo("PRJ-0017");
        Map<String, Object> stale = switchBody(code, name, disjoint);
        stale.put("bizOwners", List.of("林川"));
        assertThat(read(post("/api/project/update", stale), "$.code", String.class)).isEqualTo("PRJ-0019");
        Map<String, Object> oldContact = switchBody(code, name, altCustomer);
        oldContact.put("bizOwners", List.of("林川"));
        oldContact.put("customerContacts", List.of(String.valueOf(contactId)));
        assertThat(read(post("/api/project/update", oldContact), "$.code", String.class)).isEqualTo("PRJ-0039");
        assertOriginal(code, name, contractNo, inquiryId, contactId, "校验保留对接" + sfx, logsBefore);
    }

    @Test
    @DisplayName("保存时权限被回收: 旧页面提交换客户 403, 主档/人员/合同/询报价/日志原状保留")
    void permissionRevokedBeforeSaveKeepsAllOriginal() {
        long customerId = Long.parseLong(pool);
        long targetId = upsertCustomer("PEB06-PERM-" + sfx, "权限目标客户" + sfx, "林川,周颖");
        String name = "权限变化关联项目" + sfx;
        long contactId = insertContact(customerId, "权限保留对接" + sfx);
        String code = createBasicProject(name);
        setContact(code, name, contactId);
        String contractNo = "HT-PEB06-RP-" + sfx;
        saveContract(contractNo, "拒绝保留合同", customerId, List.of(code));
        String inquiryId = createInquiry(customerId, code);
        String roleKey = "peb06p_" + sfx;
        String username = "peb06p_" + sfx;
        String password = "Peb06Perm123";
        ensureMaintainerRole(roleKey, username, "换客户权限员", password);
        String session = loginSession(username, password);
        int logsBefore = logCount(code);

        ResponseEntity<String> allowed = rest.exchange("/api/project/update", HttpMethod.POST,
                new HttpEntity<>(switchBody(code, name, pool), cookieHeader(session)), String.class);
        assertThat(allowed.getStatusCode().value()).isEqualTo(200);
        assertThat(read(allowed.getBody(), "$.code", String.class)).isEqualTo("OK");
        logsBefore = logCount(code);

        jdbc.update("update sys_field_data set data = '{\"base\":\"employee\","
                + "\"points\":[\"page:project\"]}'::jsonb where biz_object = 'sysadmin.role' "
                + "and biz_id = (select id from sys_role where role_key = ?)", roleKey);
        ResponseEntity<String> denied = rest.exchange("/api/project/update", HttpMethod.POST,
                new HttpEntity<>(switchBody(code, name, String.valueOf(targetId)), cookieHeader(session)),
                String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertOriginal(code, name, contractNo, inquiryId, contactId, "权限保留对接" + sfx, logsBefore);
    }
}
