package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 换客户保存中途失败整体回滚 (ticket 06): 主档/人员/计价/询报价解除已开始写入后合同解除失败,
 * 公开接口返回失败而非成功; 回读主档、人员、合同、询报价与变更记录全部保持原状, 无成功日志.
 */
@Tag("data-safety")
class ProjectCustomerUnlinkRollbackTest extends ProjectCustomerUnlinkSupport {

    @AfterEach
    void dropFailObjects() {
        jdbc.execute("drop trigger if exists peb06_fail_contract_trg on cus_contract");
        jdbc.execute("drop function if exists peb06_fail_fn()");
    }

    @Test
    @DisplayName("已开始写入后合同解除失败: 返回 500 且主档/人员/合同/询报价/日志完整回滚")
    void midSaveFailureRollsBackAllWrites() {
        long customerId = Long.parseLong(pool);
        String name = "中途失败回滚项目" + sfx;
        long contactId = insertContact(customerId, "回滚保留对接" + sfx);
        String code = createBasicProject(name);
        setContact(code, name, contactId);
        String contractNo = "HT-PEB06-ROLLBACK-" + sfx;
        String contractId = saveContract(contractNo, "回滚保留合同", customerId, List.of(code));
        String inquiryId = createInquiry(customerId, code);
        long pid = pidOf(code);
        Map<String, Object> before = rowOf(code);
        Object pricingBefore = before.get("pricingRows");
        Object partiesBefore = before.get("parties");
        int logsBefore = logCount(code);
        jdbc.execute("""
            create function peb06_fail_fn() returns trigger language plpgsql as $$
            begin
                raise exception 'peb06 mid-save failure';
            end $$""");
        jdbc.execute("create trigger peb06_fail_contract_trg before update on cus_contract "
                + "for each row when (new.id = " + contractId + ") execute function peb06_fail_fn()");

        ResponseEntity<String> resp = rest.exchange("/api/project/update", HttpMethod.POST,
                new HttpEntity<>(switchBody(code, name, altCustomer), cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(500);
        assertThat(resp.getBody()).contains("SYS-500");
        assertRolledBack(code, name, contactId, contractNo, inquiryId, pid, pricingBefore, partiesBefore,
                logsBefore);
    }

    private void assertRolledBack(String code, String name, long contactId, String contractNo,
            String inquiryId, long pid, Object pricingBefore, Object partiesBefore, int logsBefore) {
        Map<String, Object> after = rowOf(code);
        assertThat(after).containsEntry("customer", pool).containsEntry("name", name)
                .containsEntry("pms", List.of("沈枭雄")).containsEntry("bizOwners", List.of("林川"))
                .containsEntry("customerChangeHasLinks", true);
        assertThat(after.get("pricingRows")).isEqualTo(pricingBefore);
        assertThat(after.get("parties")).isEqualTo(partiesBefore);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> contacts = (List<Map<String, Object>>) after.get("customerContacts");
        assertThat(contacts).hasSize(1);
        assertThat(contacts.get(0)).containsEntry("id", String.valueOf(contactId))
                .containsEntry("name", "回滚保留对接" + sfx);
        assertThat(logCount(code)).isEqualTo(logsBefore);
        Map<String, Object> contract = contractRowByNo(contractNo);
        assertThat(contract).containsEntry("customer", pool).containsEntry("name", "回滚保留合同");
        assertThat((List<String>) contract.get("projectIds")).containsExactly(code);
        Map<String, Object> inquiry = inquiryRowById(inquiryId);
        assertThat(inquiry).containsEntry("customerId", pool)
                .containsEntry("projectId", String.valueOf(pid)).containsEntry("projectCode", code);
    }
}
