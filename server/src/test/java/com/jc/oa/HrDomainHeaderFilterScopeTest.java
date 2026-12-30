package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 10 组织数据域跨列表与交叉分面隔离集成测试 (governance §12.2):
 * 档位 3 本部门账号与自定义空集合账号走真 HTTP, 校验人事/合同/电子合同/招聘/社保/行政资产
 * 主列表与 /facets 均不得越权泄漏技术部员工或非授权岗位统计计数。
 */
@Tag("data-safety")
class HrDomainHeaderFilterScopeTest extends HrHeaderFilterTestSupport {

    private static final String PAGE_ONE = "?page=1&size=50";

    @Test
    void scopedAndEmptyUsersNeverLeakHiddenDeptRecordsInListOrFacets() {
        setupDeptScopedUser(DS_DEPT_USER, deptMkt, "FLOW-DS-THF10");
        setupEmptyCustomUser(DS_EMPTY_USER);
        seedScopeFixtures();

        // 1) 本部门账号 (仅可见市场部)
        authSession(DS_DEPT_USER, DS_PASS);
        assertDeptIsolation();

        // 2) 自定义空范围账号 (零部门、零员工: 列表与分面均严格为空)
        authSession(DS_EMPTY_USER, DS_PASS);
        assertEmptyScope();
    }

    private void seedScopeFixtures() {
        long mktEmp = onboardEmp("FLOW-SC-MKT", "市场可见员", deptMkt, 0,
                OaTime.today().minusDays(20));
        long techEmp = onboardEmp("FLOW-SC-TECH", "技术隐藏员", deptTech, 0,
                OaTime.today().minusDays(20));

        signId(mktEmp, typeId(1), "THF10-SC-C1", OaTime.today().minusDays(5),
                OaTime.today().plusDays(90));
        signId(techEmp, typeId(1), "THF10-SC-C2", OaTime.today().minusDays(5),
                OaTime.today().plusDays(90));
        createEcontract(mktEmp, "THF10-SC-EC1", OaTime.today().minusDays(5),
                OaTime.today().plusDays(90));
        createEcontract(techEmp, "THF10-SC-EC2", OaTime.today().minusDays(5),
                OaTime.today().plusDays(90));

        createSocial(mktEmp, 2026, 7, 1, "9000", 1);
        createSocial(techEmp, 2026, 8, 1, "9000", 1);
        createAssetAndAssign("THF10-AS-MKT", "市场笔记本", 1, mktEmp);
        createAssetAndAssign("THF10-AS-TECH", "技术服务器", 1, techEmp);
        createAssetAndAssign("THF10-AS-IDLE", "闲置无归属", 1, null);

        long posMktRec = ensureRecPosition("THF10-RMKT", "THF10市场岗", deptMkt);
        long posTechRec = ensureRecPosition("THF10-RTECH", "THF10技术岗", deptTech);
        long chanId = createChannel("THF10-内推");
        createJob(posMktRec, "THF10-市场专员", chanId);
        createJob(posTechRec, "THF10-研发专家", chanId);
        long candMkt = createCandidate("市场候选", "13900020001", "THF10-MKT", posMktRec, chanId);
        long candTech = createCandidate("技术候选", "13900020002", "THF10-TECH", posTechRec, chanId);
        markTalentpoolCandidate(candMkt, "市场池");
        markTalentpoolCandidate(candTech, "技术池");
    }

    private void markTalentpoolCandidate(long candId, String tag) {
        assertThat(code(post("/api/recruitment/candidate/transition",
                Map.of("id", String.valueOf(candId), "targetStatus", 31)))).isEqualTo(STATUS_OK);
        assertThat(code(post("/api/recruitment/candidate/transition",
                Map.of("id", String.valueOf(candId), "targetStatus", 32)))).isEqualTo(STATUS_OK);
        assertThat(code(post("/api/recruitment/talentpool/add",
                Map.of("candidateId", String.valueOf(candId), "tags", List.of(tag)))))
                .isEqualTo(STATUS_OK);
    }

    private void assertDeptIsolation() {
        assertThat(facetValues(get("/api/personnel/employees/facets?facetCol=empName")))
                .contains("市场可见员").doesNotContain("技术隐藏员");
        assertThat(facetValues(get("/api/personnel/transfer/ledger/facets?tab=entry"
                + "&facetCol=employeeName"))).contains("市场可见员").doesNotContain("技术隐藏员");

        assertThat(facetValues(get("/api/personnel/contract/signed/facets?facetCol=contractNo")))
                .contains("THF10-SC-C1").doesNotContain("THF10-SC-C2");
        assertThat(facetValues(get("/api/econtract/contracts/facets?facetCol=contractNo")))
                .contains("THF10-SC-EC1").doesNotContain("THF10-SC-EC2");

        assertThat(facetValues(get("/api/social/records/facets?facetCol=ymText")))
                .contains("2026-07").doesNotContain("2026-08");
        assertThat(total(getUri("/api/social/records" + PAGE_ONE + "&colFilters="
                + enc("{\"ymText\":{\"dateMode\":\"month\",\"values\":[\"2026-08\"]}}")))).isZero();

        assertThat(facetValues(get("/api/adminasset/assets/facets?facetCol=assetNo")))
                .contains("THF10-AS-MKT").doesNotContain("THF10-AS-TECH", "THF10-AS-IDLE");
        assertThat(total(getUri("/api/adminasset/assets" + PAGE_ONE + "&colFilters="
                + enc("{\"assetNo\":{\"contains\":\"THF10-AS-TECH\"}}")))).isZero();

        assertThat(facetValues(get("/api/recruitment/jobs/facets?facetCol=title")))
                .contains("THF10-市场专员").doesNotContain("THF10-研发专家");
        assertThat(facetValues(get("/api/recruitment/candidates/facets?facetCol=name")))
                .contains("市场候选").doesNotContain("技术候选");
        assertThat(facetValues(get("/api/recruitment/talentpools/facets?facetCol=tags")))
                .contains("市场池").doesNotContain("技术池");
    }

    private void assertEmptyScope() {
        for (String path : List.of(
                "/api/personnel/employees", "/api/personnel/leave/on-leave-list",
                "/api/personnel/contract/signed", "/api/personnel/contract/records",
                "/api/personnel/contract/not-signed", "/api/personnel/contract/need-terminate",
                "/api/econtract/contracts", "/api/social/records", "/api/adminasset/assets",
                "/api/recruitment/jobs", "/api/recruitment/candidates",
                "/api/recruitment/interviews", "/api/recruitment/offers",
                "/api/recruitment/talentpools")) {
            assertThat(total(get(path + PAGE_ONE))).as(path).isZero();
        }
        for (String facetPath : List.of(
                "/api/personnel/employees/facets?facetCol=empName",
                "/api/personnel/transfer/ledger/facets?tab=entry&facetCol=employeeName",
                "/api/personnel/contract/signed/facets?facetCol=contractNo",
                "/api/econtract/contracts/facets?facetCol=contractNo",
                "/api/social/records/facets?facetCol=ymText",
                "/api/adminasset/assets/facets?facetCol=assetNo",
                "/api/recruitment/candidates/facets?facetCol=name",
                "/api/recruitment/jobs/facets?facetCol=title",
                "/api/recruitment/talentpools/facets?facetCol=tags")) {
            assertThat(facetItems(get(facetPath))).as(facetPath).isEmpty();
        }
    }
}
