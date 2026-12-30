package com.jc.oa;

import java.util.List;
import java.util.Map;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.customer.CustomerConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 换客户解除旧关联 (ticket 06): 仅关联合同/询报价不锁定; 保存前提示按读取权限裁剪可见单据;
 * 换客户成功后仅解除原客户单据与本项目关联, 原单据/原客户归属/历史保留, 其他项目不受影响,
 * 变更记录恰一次; 客户未变不解除也不提示.
 */
@Tag("data-safety")
class ProjectCustomerUnlinkTest extends ProjectCustomerUnlinkSupport {

    @Test
    @DisplayName("同一合同挂两个项目且待换项目另有成交询报价: 换客户仅解除本项目关联, 原单据/客户/历史保留, 留痕一次")
    void switchUnlinksOnlyThisProjectAndKeepsOriginalDocs() {
        long customerId = Long.parseLong(pool);
        String nameA = "换客户解关联甲" + sfx;
        String nameB = "换客户解关联乙" + sfx;
        String codeA = createBasicProject(nameA);
        String codeB = createBasicProject(nameB);
        String contractNo = "HT-PEB06-" + sfx;
        String contractId = saveContract(contractNo, "共享原客户合同", customerId, List.of(codeA, codeB));
        String inquiryId = createInquiry(customerId, codeA);

        Map<String, Object> beforeRow = rowOf(codeA);
        assertThat(beforeRow).containsEntry("customerChangeHasLinks", true);
        List<Map<String, Object>> docs = unlinksOf(beforeRow);
        assertThat(docs).extracting(d -> d.get("kind") + ":" + d.get("code"))
                .containsExactly("contract:" + contractNo, "inquiry:INQ-" + inquiryId);
        assertThat(docs).extracting(d -> d.get("name"))
                .containsExactly("共享原客户合同", "语音转写 · 标注");
        assertThat(rowOf(codeB)).containsEntry("customerChangeHasLinks", true);

        int logsBefore = logCount(codeA);
        String moved = post("/api/project/update", switchBody(codeA, nameA, altCustomer));
        assertThat(read(moved, "$.code", String.class)).as(moved).isEqualTo("OK");
        assertSwitched(codeA, codeB, nameA, contractNo, contractId, inquiryId, logsBefore);
    }

    private void assertSwitched(String codeA, String codeB, String nameA, String contractNo,
            String contractId, String inquiryId, int logsBefore) {
        Map<String, Object> after = rowOf(codeA);
        assertThat(after).containsEntry("customer", altCustomer).containsEntry("name", nameA)
                .containsEntry("customerChangeHasLinks", false);
        assertThat(unlinksOf(after)).isEmpty();
        assertThat(logCount(codeA)).isEqualTo(logsBefore + 1);
        List<Map<String, Object>> logs = logsOf(after);
        Map<String, Object> last = logs.get(logs.size() - 1);
        assertThat(last.get("act")).isEqualTo("维护项目信息");
        assertThat(last.get("who")).isEqualTo(SMOKE_NAME);
        assertThat(String.valueOf(last.get("at"))).isNotBlank();
        assertThat(String.valueOf(last.get("detail"))).contains("客户：项目域夹具客户 → 锁定测试客户乙");

        Map<String, Object> contract = contractRowByNo(contractNo);
        assertThat(contract).containsEntry("id", contractId).containsEntry("name", "共享原客户合同")
                .containsEntry("customer", pool).containsEntry("amount", "1000")
                .containsEntry("note", "原始合同备注");
        assertThat((List<String>) contract.get("projectIds")).containsExactly(codeB);
        assertThat(rowOf(codeB)).containsEntry("customerChangeHasLinks", true);

        Map<String, Object> inquiry = inquiryRowById(inquiryId);
        assertThat(inquiry).containsEntry("id", inquiryId).containsEntry("customerId", pool)
                .containsEntry("customerName", "项目域夹具客户")
                .containsEntry("status", 1).containsEntry("statusText", "已成交")
                .containsEntry("version", 2).containsEntry("projectId", "").containsEntry("projectCode", "");
        assertThat(logsOf(rowOf(codeA))).hasSize(logsBefore + 1);
    }

    @Test
    @DisplayName("客户未变: 不解除合同或询报价关联, 项目行仍提示存在原客户关联单据")
    void unchangedCustomerKeepsLinks() {
        long customerId = Long.parseLong(pool);
        String name = "同客户不解除" + sfx;
        String code = createBasicProject(name);
        String contractNo = "HT-PEB06-KEEP-" + sfx;
        saveContract(contractNo, "同客户保留合同", customerId, List.of(code));
        String inquiryId = createInquiry(customerId, code);

        Map<String, Object> same = switchBody(code, name + "改名", pool);
        String saved = post("/api/project/update", same);
        assertThat(read(saved, "$.code", String.class)).as(saved).isEqualTo("OK");
        Map<String, Object> row = rowOf(code);
        assertThat(row).containsEntry("customer", pool).containsEntry("customerChangeHasLinks", true);
        assertThat(unlinksOf(row)).hasSize(2);
        assertThat((List<String>) contractRowByNo(contractNo).get("projectIds")).containsExactly(code);
        assertThat(inquiryRowById(inquiryId)).containsEntry("projectId", String.valueOf(pidOf(code)))
                .containsEntry("projectCode", code);
    }

    @Test
    @DisplayName("换客户提示按读取权限裁剪: 无询报价读取权只提示可见合同, 不泄露询报价单据")
    void hintRespectsContractAndInquiryReadPermissions() {
        assertThat(BootstrapKeys.CONTRACTS).isEqualTo(CustomerConstants.KEY_CONTRACTS);
        long customerId = Long.parseLong(pool);
        String code = createBasicProject("权限提示项目" + sfx);
        String contractNo = "HT-PEB06-PERM-" + sfx;
        saveContract(contractNo, "权限可见合同", customerId, List.of(code));
        String inquiryId = createInquiry(customerId, code);

        String roleKey = "peb06_" + sfx;
        String username = "peb06_" + sfx;
        String password = "Peb06Perm123";
        ensureMaintainerRole(roleKey, username, "换客户提示员", password);
        String session = loginSession(username, password);
        org.springframework.http.ResponseEntity<String> resp = rest.exchange("/api/project/" + code,
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        @SuppressWarnings("unchecked")
        Map<String, Object> row = read(resp.getBody(), "$.data.rows[0]", Map.class);
        assertThat(row).containsEntry("customerChangeHasLinks", true);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> docs = (List<Map<String, Object>>) row.get("customerChangeUnlinks");
        assertThat(docs).extracting(d -> d.get("kind") + ":" + d.get("code"))
                .containsExactly("contract:" + contractNo);
        assertThat(String.valueOf(docs)).doesNotContain("INQ-" + inquiryId);

        org.springframework.http.ResponseEntity<String> inquiries = rest.exchange("/api/inquiries",
                org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(read(inquiries.getBody(), "$.data.rows", Object.class)).isNull();
    }

    @Test
    @DisplayName("仅关联合同或仅关联询报价都不锁定; 存在业务锁定事实时拒绝换客户且关联保持不变")
    void linksAloneAllowSwitchButLockFactBlocks() {
        long customerId = Long.parseLong(pool);
        String onlyContract = createBasicProject("仅合同关联" + sfx);
        String contractNo = "HT-PEB06-ONLY-" + sfx;
        saveContract(contractNo, "仅关联合同", customerId, List.of(onlyContract));
        String ok1 = post("/api/project/update", switchBody(onlyContract, "仅合同关联" + sfx, altCustomer));
        assertThat(read(ok1, "$.code", String.class)).as(ok1).isEqualTo("OK");
        assertThat((List<String>) contractRowByNo(contractNo).get("projectIds")).isEmpty();

        String onlyInquiry = createBasicProject("仅询报价关联" + sfx);
        String inquiryId = createInquiry(customerId, onlyInquiry);
        String ok2 = post("/api/project/update", switchBody(onlyInquiry, "仅询报价关联" + sfx, altCustomer));
        assertThat(read(ok2, "$.code", String.class)).as(ok2).isEqualTo("OK");
        assertThat(inquiryRowById(inquiryId)).containsEntry("projectId", "");

        String lockedCode = createBasicProject("有锁定事实关联" + sfx);
        String lockedContractNo = "HT-PEB06-LOCK-" + sfx;
        saveContract(lockedContractNo, "锁定事实合同", customerId, List.of(lockedCode));
        String lockedInquiryId = createInquiry(customerId, lockedCode);
        String daily = post("/api/project/daily-add", Map.of("id", lockedCode, "date", "2026-01-01",
                "quality", 98, "items", List.of()));
        assertThat(read(daily, "$.code", String.class)).as(daily).isEqualTo("OK");
        int logsBefore = logCount(lockedCode);
        String blocked = post("/api/project/update", switchBody(lockedCode, "有锁定事实关联" + sfx, altCustomer));
        assertThat(read(blocked, "$.code", String.class)).as(blocked).isEqualTo("PRJ-0079");
        assertThat(logCount(lockedCode)).isEqualTo(logsBefore);
        assertThat(rowOf(lockedCode)).containsEntry("customer", pool)
                .containsEntry("customerChangeHasLinks", true);
        assertThat((List<String>) contractRowByNo(lockedContractNo).get("projectIds")).containsExactly(lockedCode);
        assertThat(inquiryRowById(lockedInquiryId)).containsEntry("projectId", String.valueOf(pidOf(lockedCode)));
    }
}
