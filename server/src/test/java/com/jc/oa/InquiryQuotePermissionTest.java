package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 询报价记录权限隔离 (ticket 03): 沿用客户/项目/报价数据范围与字段权限,
 * 执行侧项目经理/员工/人事无法查看客户报价与未成交询价记录; 商务有写点可写, 财务只读.
 */
@Tag("data-safety")
@SuppressWarnings("unchecked")
class InquiryQuotePermissionTest extends InquiryTestSupport {

    @Test
    void executionSideRolesCannotViewCustomerQuotesOrLostInquiries() {
        long custId = insertCustomer("INQ-PRM-C1", "权限隔离测试客户");
        String projectCode = "INQ-PRM-PRJ";
        insertProject(projectCode, "权限隔离项目", 1, custId);
        String biz = businessCookie();
        String openId = String.valueOf(dataOf(postAs(biz, "/api/inquiry/save",
                inquiryBody(custId, null, null))).get("id"));
        postAs(biz, "/api/inquiry/link", Map.of("id", openId, "projectCode", projectCode));
        String lostRecord = postAs(biz, "/api/inquiry/save",
                inquiryBody(custId, null, Map.of("quotePrice", "8.80", "quoteAmount", "880.00")));
        String lostId = String.valueOf(dataOf(lostRecord).get("id"));
        postAs(biz, "/api/inquiry/lost", Map.of("id", lostId, "reason", "报价过高"));

        for (String session : List.of(pmCookie(), employeeCookie(), hrCookie())) {
            String list = getAs(session, "/api/inquiries");
            assertThat(code(list)).isEqualTo("OK");
            assertThat(dataOf(list).get("rows")).as("无权限角色整键不发询报价记录").isNull();
            String byProject = getAs(session, "/api/inquiries?project=" + projectCode);
            assertThat(code(byProject)).isEqualTo("OK");
            assertThat(dataOf(byProject).get("rows")).isNull();

            ResponseEntity<String> write = postRawStatus(session, "/api/inquiry/save",
                    inquiryBody(custId, null, null));
            assertThat(write.getStatusCode().value()).isEqualTo(403);
            assertThat(code(write.getBody())).isEqualTo("AUTH-403");
        }
    }

    @Test
    void businessWithPointWritesFinanceReadsOnly() {
        long custId = insertCustomer("INQ-PRM-C2", "财务只读测试客户");
        String biz = businessCookie();
        String created = postAs(biz, "/api/inquiry/save", inquiryBody(custId, null, null));
        assertThat(code(created)).isEqualTo("OK");
        String id = String.valueOf(dataOf(created).get("id"));

        String fin = financeCookie();
        String finList = getAs(fin, "/api/inquiries");
        assertThat(code(finList)).isEqualTo("OK");
        List<Map<String, Object>> rows = listOfRows(finList);
        Map<String, Object> row = rows.stream()
                .filter(r -> id.equals(String.valueOf(r.get("id")))).findFirst().orElseThrow();
        assertThat(row).containsEntry("quotePrice", "12.5").containsEntry("quoteAmount", "1250.00")
                .containsEntry("customerName", "财务只读测试客户");
        assertThat((Map<String, Object>) dataOf(finList).get("hiddenColumns")).isEmpty();

        ResponseEntity<String> financeWrite = postRawStatus(fin, "/api/inquiry/save",
                inquiryBody(custId, null, null));
        assertThat(financeWrite.getStatusCode().value()).isEqualTo(403);
        assertThat(code(financeWrite.getBody())).isEqualTo("AUTH-403");

        // 管理员基线可写
        String adminCreated = postAs(cookie, "/api/inquiry/save", inquiryBody(custId, null, null));
        assertThat(code(adminCreated)).isEqualTo("OK");
        List<Map<String, Object>> adminRows = listOfRows(getAs(cookie, "/api/inquiries"));
        assertThat(adminRows).extracting(r -> String.valueOf(r.get("id"))).contains(id);
    }
}
