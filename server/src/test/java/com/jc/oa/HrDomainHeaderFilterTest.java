package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 10 全域表头筛选、排序、交叉分面与非法列拦截集成测试 (真 HTTP + 真 PG)。
 */
class HrDomainHeaderFilterTest extends HrHeaderFilterTestSupport {

    private static final String FILTER_KW_PARAM = "&colFilters=";

    @Test
    void personnelFlowsAndIntentSupportColFiltersAndFacets() {
        long empId = onboardEmp("FLOW-HF-1", "筛选甲", deptMkt, 3, OaTime.today().minusDays(20));
        long intentId = createIntent("待入职甲", "13900010001", OaTime.today().plusDays(3));
        assertThat(code(get("/api/personnel/employee/probations"))).isEqualTo(STATUS_OK);
        jdbc.update("update hros_employee set emp_no = ? where id = ?", "FLOW-INT-1", intentId);

        assertIntentAndEmployeeFilters(empId, intentId);
        assertLedgerAndFlowEndpoints();
    }

    private void assertIntentAndEmployeeFilters(long empId, long intentId) {
        String intentFilter = enc("{\"empName\":{\"contains\":\"待入职甲\"}}");
        assertThat(total(getUri("/api/personnel/intent/list?page=1&size=20"
                + FILTER_KW_PARAM + intentFilter))).isGreaterThanOrEqualTo(1L);
        assertThat(facetValues(getUri("/api/personnel/intent/list/facets?facetCol=workTypeText"
                + FILTER_KW_PARAM + intentFilter))).isNotEmpty();

        assertThat(code(post("/api/personnel/intent/give-up",
                Map.of("ids", List.of(String.valueOf(intentId)))))).isEqualTo(STATUS_OK);
        assertThat(total(getUri("/api/personnel/intent/give-up-list?page=1&size=20"
                + FILTER_KW_PARAM + intentFilter))).isGreaterThanOrEqualTo(1L);
        assertThat(facetValues(get("/api/personnel/intent/give-up-list/facets?facetCol=workTypeText")))
                .isNotEmpty();

        String empFilter = enc("{\"empName\":{\"contains\":\"筛选甲\"}}");
        assertThat(total(getUri("/api/personnel/employees?page=1&size=20"
                + FILTER_KW_PARAM + empFilter))).isEqualTo(1L);
        assertThat(facetValues(getUri("/api/personnel/employees/facets?facetCol=departmentName"
                + FILTER_KW_PARAM + empFilter))).isNotEmpty();

        assertThat(code(get("/api/personnel/employee/probations"))).contains(STATUS_OK);
        assertThat(facetValues(get("/api/personnel/employee/probations/facets?facetCol=depName")))
                .isNotNull();
        assertThat(code(get("/api/personnel/employee/careers?id=" + empId))).contains(STATUS_OK);
        assertThat(code(get("/api/personnel/employee/careers/facets?id=" + empId
                + "&facetCol=recordType"))).contains(STATUS_OK);
    }

    private void assertLedgerAndFlowEndpoints() {
        String ledgerFilter = enc("{\"employeeName\":{\"contains\":\"筛选甲\"}}");
        assertThat(total(getUri("/api/personnel/transfer/ledger?tab=entry&page=1&size=20"
                + FILTER_KW_PARAM + ledgerFilter))).isGreaterThanOrEqualTo(1L);
        assertThat(facetValues(getUri("/api/personnel/transfer/ledger/facets?tab=entry"
                + "&facetCol=departmentName" + FILTER_KW_PARAM + ledgerFilter))).isNotEmpty();
        assertThat(code(postUri("/api/personnel/transfer/ledger/export?tab=entry"
                + FILTER_KW_PARAM + ledgerFilter, Map.of()))).isEqualTo(STATUS_OK);

        assertThat(code(get("/api/personnel/employee/hr-history?page=1&size=20"))).contains(STATUS_OK);
        assertThat(code(get("/api/personnel/employee/hr-history/facets?facetCol=content")))
                .contains(STATUS_OK);
        assertThat(code(get("/api/personnel/transfer/records?page=1&size=20"))).contains(STATUS_OK);
        assertThat(code(get("/api/personnel/transfer/records/facets?facetCol=taskTypeName")))
                .contains(STATUS_OK);
        assertThat(code(get("/api/personnel/leave/on-leave-list?page=1&size=20"))).contains(STATUS_OK);
        assertThat(code(get("/api/personnel/leave/on-leave-list/facets?facetCol=departmentName")))
                .contains(STATUS_OK);
        assertThat(code(get("/api/personnel/recycle?page=1&size=20"))).contains(STATUS_OK);
        assertThat(code(get("/api/personnel/recycle/facets?facetCol=empName"))).contains(STATUS_OK);
        assertThat(code(getUri("/api/personnel/intent/list?page=1&size=20"
                + FILTER_KW_PARAM + enc("{\"unknownCol\":{\"values\":[\"x\"]}}"))))
                .isEqualTo("TF-1002");
    }

    @Test
    void contractsAndEcontractsSupportHeaderFilterAndExpiringSync() {
        long emp1 = onboardEmp("FLOW-HF-C1", "合同甲", deptMkt, 0, OaTime.today().minusDays(40));
        long emp2 = onboardEmp("FLOW-HF-C2", "合同未签乙", deptMkt, 0, OaTime.today().minusDays(10));
        assertThat(emp2).isPositive();
        signId(emp1, typeId(1), "THF10-C-001", OaTime.today().minusDays(10),
                OaTime.today().plusDays(15));
        signId(emp1, typeId(1), "THF10-C-002", OaTime.today().minusDays(10),
                OaTime.today().plusDays(180));
        createEcontract(emp1, "THF10-EC-01", OaTime.today().minusDays(5),
                OaTime.today().plusDays(20));

        String expiringFilter = enc("{\"contractNo\":{\"contains\":\"THF10-C-\"}}");
        assertThat(total(getUri("/api/personnel/contract/signed?expiring=1&page=1&size=20"
                + FILTER_KW_PARAM + expiringFilter))).isEqualTo(1L);
        assertThat(facetValues(getUri("/api/personnel/contract/signed/facets?expiring=1"
                + "&facetCol=contractNo" + FILTER_KW_PARAM + expiringFilter)))
                .containsExactly("THF10-C-001");
        assertThat(total(getUri("/api/personnel/contract/records?page=1&size=20"
                + FILTER_KW_PARAM + expiringFilter))).isEqualTo(2L);
        assertThat(facetValues(getUri("/api/personnel/contract/records/facets?facetCol=status"
                + FILTER_KW_PARAM + expiringFilter))).isNotEmpty();

        String notSignedFilter = enc("{\"empNo\":{\"contains\":\"FLOW-HF-C2\"}}");
        assertThat(total(getUri("/api/personnel/contract/not-signed?page=1&size=20"
                + FILTER_KW_PARAM + notSignedFilter))).isEqualTo(1L);
        assertThat(facetValues(getUri("/api/personnel/contract/not-signed/facets?facetCol=empNo"
                + FILTER_KW_PARAM + notSignedFilter))).contains("FLOW-HF-C2");
        assertThat(code(get("/api/personnel/contract/need-terminate?page=1&size=20")))
                .contains(STATUS_OK);
        assertThat(code(get("/api/personnel/contract/need-terminate/facets?facetCol=empNo")))
                .contains(STATUS_OK);

        String ecFilter = enc("{\"contractNo\":{\"contains\":\"THF10-EC-01\"}}");
        assertThat(total(getUri("/api/econtract/contracts?page=1&size=20"
                + FILTER_KW_PARAM + ecFilter))).isEqualTo(1L);
        assertThat(facetValues(getUri("/api/econtract/contracts/facets?facetCol=status"
                + FILTER_KW_PARAM + ecFilter))).isNotEmpty();
    }

    @Test
    void recruitmentSocialAndAdminAssetSupportHeaderFilterAndFacets() {
        long posId = ensureRecPosition("THF10-POS-1", "THF10招聘岗", deptMkt);
        long chanId = createChannel("THF10-猎聘");
        createJob(posId, "THF10-Java工程师", chanId);
        long candId = createCandidate("张招聘", "13900010011", "THF10-Java", posId, chanId);
        advanceCandidateToTalentpool(candId);

        assertRecruitmentFiltersAndFacets();
        assertSocialAndAdminAssetFilters();
    }

    private void advanceCandidateToTalentpool(long candId) {
        assertThat(code(post("/api/recruitment/candidate/transition",
                Map.of("id", String.valueOf(candId), "targetStatus", 31)))).isEqualTo(STATUS_OK);
        String ivRes = post("/api/recruitment/interview/save", Map.of(
                "candidateId", String.valueOf(candId),
                "interviewAt", OaTime.DATE.format(OaTime.today().plusDays(1)) + " 14:00",
                "way", 1, "place", "THF10会议室"));
        assertThat(code(ivRes)).isEqualTo(STATUS_OK);
        long ivId = Long.parseLong(dataValue(ivRes, PATH_ROW_ID));
        assertThat(code(post("/api/recruitment/interview/finish",
                Map.of("id", String.valueOf(ivId), "result", 2, "opinion", "通过"))))
                .isEqualTo(STATUS_OK);
        assertThat(code(post("/api/recruitment/candidate/transition",
                Map.of("id", String.valueOf(candId), "targetStatus", 40)))).isEqualTo(STATUS_OK);
        assertThat(code(post("/api/recruitment/candidate/transition",
                Map.of("id", String.valueOf(candId), "targetStatus", 50)))).isEqualTo(STATUS_OK);
        assertThat(code(post("/api/recruitment/offer/save", Map.of(
                "candidateId", String.valueOf(candId), "salaryText", "20k",
                "salaryAmount", "20000", "entryDate", OaTime.DATE.format(OaTime.today().plusDays(10)),
                "validUntil", OaTime.DATE.format(OaTime.today().plusDays(20)))))).isEqualTo(STATUS_OK);
        assertThat(code(post("/api/recruitment/candidate/transition",
                Map.of("id", String.valueOf(candId), "targetStatus", 54)))).isEqualTo(STATUS_OK);
        assertThat(code(post("/api/recruitment/talentpool/add", Map.of(
                "candidateId", String.valueOf(candId), "tags", List.of("Java", "Java、架构，全栈")))))
                .isEqualTo(STATUS_OK);
    }

    private void assertRecruitmentFiltersAndFacets() {
        String jobF = enc("{\"title\":{\"contains\":\"THF10-Java\"}}");
        assertThat(total(getUri("/api/recruitment/jobs?page=1&size=20" + FILTER_KW_PARAM + jobF)))
                .isEqualTo(1L);
        assertThat(facetValues(getUri("/api/recruitment/jobs/facets?facetCol=recruiting"
                + FILTER_KW_PARAM + jobF))).isNotEmpty();
        assertThat(total(getUri("/api/recruitment/candidates?page=1&size=20" + FILTER_KW_PARAM
                + enc("{\"intentPosition\":{\"contains\":\"THF10-Java\"}}")))).isEqualTo(1L);
        assertThat(facetLabels(get("/api/recruitment/candidates/facets?facetCol=channelName")))
                .contains("THF10-猎聘");
        assertThat(total(getUri("/api/recruitment/interviews?scope=all&page=1&size=20"
                + FILTER_KW_PARAM + enc("{\"place\":{\"contains\":\"THF10会议室\"}}"))))
                .isEqualTo(1L);
        assertThat(facetValues(get("/api/recruitment/interviews/facets?scope=all&facetCol=way")))
                .isNotEmpty();
        assertThat(total(getUri("/api/recruitment/offers?page=1&size=20" + FILTER_KW_PARAM
                + enc("{\"candidateName\":{\"contains\":\"张招聘\"}}")))).isEqualTo(1L);
        assertThat(facetValues(get("/api/recruitment/offers/facets?facetCol=status"))).isNotEmpty();
        assertThat(total(getUri("/api/recruitment/talentpools?page=1&size=20" + FILTER_KW_PARAM
                + enc("{\"tags\":{\"values\":[\"全栈\"]}}")))).isEqualTo(1L);
        String poolFacet = getUri("/api/recruitment/talentpools/facets?facetCol=tags&colFilters="
                + enc("{\"candidateName\":{\"contains\":\"张招聘\"}}"));
        assertThat(facetValues(poolFacet)).contains("Java", "架构", "全栈");
        List<Map<String, Object>> poolItems = JsonPath.parse(poolFacet).read("$.data.rows.items", List.class);
        assertThat(poolItems).filteredOn(m -> "Java".equals(m.get("value")))
                .extracting(m -> ((Number) m.get("count")).intValue()).containsExactly(1);
    }

    private void assertSocialAndAdminAssetFilters() {
        long empId = onboardEmp("FLOW-HF-SA", "社保资产甲", deptMkt, 0, OaTime.today().minusDays(20));
        createSocial(empId, 2026, 5, 1, "10000", 1);
        createAssetAndAssign("THF10-AS-01", "MacBook", 1, empId);

        String socFilter = enc("{\"ymText\":{\"dateMode\":\"month\",\"values\":[\"2026-05\"]}}");
        assertThat(total(getUri("/api/social/records?page=1&size=20" + FILTER_KW_PARAM
                + socFilter))).isGreaterThanOrEqualTo(1L);
        assertThat(facetValues(getUri("/api/social/records/facets?facetCol=ymText"
                + FILTER_KW_PARAM + socFilter))).contains("2026-05");

        String asFilter = enc("{\"assetNo\":{\"contains\":\"THF10-AS-01\"}}");
        assertThat(total(getUri("/api/adminasset/assets?page=1&size=20" + FILTER_KW_PARAM
                + asFilter))).isEqualTo(1L);
        assertThat(facetValues(getUri("/api/adminasset/assets/facets?facetCol=assetNo"
                + FILTER_KW_PARAM + asFilter))).containsExactly("THF10-AS-01");
    }
}
