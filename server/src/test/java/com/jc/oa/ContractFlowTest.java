package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 合同管理族集成测试 (签订线): 类型字典/签约主体 → 签订校验 → 台账与记录 →
 * 类型窗口与展示态 → 批量续签。
 */
class ContractFlowTest extends ContractFlowTestSupport {

    @Test
    void dictionariesAreReadable() {
        List<Map<String, Object>> types = plainRows(get("/api/personnel/contract/types"));
        assertThat(types).hasSize(9);
        assertThat(types.get(0)).satisfies(row -> {
            assertThat(String.valueOf(row.get("title"))).isEqualTo("固定期限劳动合同");
            assertThat(String.valueOf(row.get("typeNumber"))).isEqualTo("1");
            assertThat(String.valueOf(row.get("workTypes"))).isEqualTo("[0]");
        });
        assertThat(plainRows(get("/api/personnel/contract/types?usedOnly=1"))).hasSize(9);

        List<Map<String, Object>> companies =
                plainRows(get("/api/personnel/contract/companies"));
        assertThat(companies).hasSize(1);
        assertThat(String.valueOf(companies.get(0).get("name"))).isEqualTo("示例科技有限公司");
        assertThat(String.valueOf(companies.get(0).get("isManage"))).isEqualTo("true");
    }

    @Test
    void signValidations() {
        long employee = onboard("FLOW-CTR-A", "合同甲", 0, OaTime.today().minusDays(40));
        long typeFixed = typeId(1);
        LocalDate start = OaTime.today().minusDays(30);
        LocalDate end = OaTime.today().plusDays(180);

        assertThat(code(signRaw(employee, typeFixed, "FLOW-CTR-001", start, end))).isEqualTo("OK");
        assertThat(code(signRaw(employee, typeFixed, "FLOW-CTR-001", start, end)))
                .isEqualTo("CTR-1002");
        assertThat(code(signRaw(employee, typeId(2), "FLOW-CTR-002", start, end)))
                .isEqualTo("CTR-1006");
        assertThat(code(post("/api/personnel/contract/sign", Map.of(
                "employeeId", String.valueOf(employee),
                "contractTypeId", String.valueOf(typeFixed),
                "contractCompanyId", String.valueOf(companyId()),
                "contractNo", "FLOW-CTR-003",
                "startDate", OaTime.DATE.format(start))))).isEqualTo("CTR-1010");
        assertThat(code(signRaw(employee, typeFixed, "FLOW-CTR-004", start, start.minusDays(1))))
                .isEqualTo("CTR-1009");
        assertThat(code(signRaw(employee, 99999999L, "FLOW-CTR-005", start, end)))
                .isEqualTo("CTR-1005");
        assertThat(code(post("/api/personnel/contract/sign", Map.of(
                "employeeId", String.valueOf(employee),
                "contractTypeId", String.valueOf(typeFixed),
                "contractCompanyId", "99999999",
                "contractNo", "FLOW-CTR-006",
                "startDate", OaTime.DATE.format(start),
                "endDate", OaTime.DATE.format(end))))).isEqualTo("CTR-1007");
        assertThat(code(signRaw(99999999L, typeFixed, "FLOW-CTR-007", start, end)))
                .isEqualTo("CTR-1003");

        long leaving = onboard("FLOW-CTR-B", "合同乙", 1, OaTime.today().minusDays(10));
        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(leaving), "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(3)))))).isEqualTo("OK");
        assertThat(code(signRaw(leaving, typeFixed, "FLOW-CTR-008", start, end)))
                .isEqualTo("CTR-1004");
    }

    @Test
    void signedLedgerAndRecordArchive() {
        long employee = onboard("FLOW-CTR-A2", "合同甲二", 0, OaTime.today().minusDays(40));
        String signed = signRaw(employee, typeId(1), "FLOW-CTR-011",
                OaTime.today().minusDays(30), OaTime.today().plusDays(180));
        assertThat(dataValue(signed, "statusRaw")).isEqualTo("0");
        assertThat(dataValue(signed, "statusText")).isEqualTo("执行中");
        assertThat(dataValue(signed, "signNum")).isEqualTo("1");
        assertThat(dataValue(signed, "departmentName")).isEqualTo("技术部");
        assertThat(dataValue(signed, "contractCompanyName")).isEqualTo("示例科技有限公司");
        assertThat(dataValue(signed, "expiring")).isEqualTo("false");

        List<Map<String, Object>> ledger = rows(
                get("/api/personnel/contract/signed?keyword=FLOW-CTR-A2"));
        assertThat(ledger).hasSize(1);
        assertThat(String.valueOf(ledger.get(0).get("contractNo"))).isEqualTo("FLOW-CTR-011");
        assertThat(String.valueOf(ledger.get(0).get("empName"))).isEqualTo("合同甲二");

        long id = Long.parseLong(dataValue(signed, "id"));
        assertThat(code(post("/api/personnel/contract/remove",
                Map.of("id", String.valueOf(id), "date",
                        OaTime.DATE.format(OaTime.today()))))).isEqualTo("OK");
        assertThat(rows(get("/api/personnel/contract/signed?keyword=FLOW-CTR-A2"))).isEmpty();
        List<Map<String, Object>> archive = rows(
                get("/api/personnel/contract/records?keyword=FLOW-CTR-A2"));
        assertThat(archive).hasSize(1);
        assertThat(String.valueOf(archive.get(0).get("statusText"))).isEqualTo("已解除");
    }

    @Test
    void windowRulesAndDisplayStatus() {
        long employee = onboard("FLOW-CTR-C", "合同丙", 0, OaTime.today().minusDays(60));

        String open = signRaw(employee, typeId(4), "FLOW-CTR-101",
                OaTime.today().minusDays(5), null);
        assertThat(code(open)).isEqualTo("OK");
        assertThat(dataValue(open, "endDate")).isEmpty();
        assertThat(code(signRaw(employee, typeId(4), "FLOW-CTR-102",
                OaTime.today().minusDays(5), OaTime.today().plusDays(100))))
                .isEqualTo("CTR-1011");
        assertThat(code(signRaw(employee, typeId(7), "FLOW-CTR-103",
                OaTime.today().minusDays(5), null))).isEqualTo("OK");

        String future = signRaw(employee, typeId(1), "FLOW-CTR-104",
                OaTime.today().plusDays(5), OaTime.today().plusDays(400));
        assertThat(dataValue(future, "statusRaw")).isEqualTo("3");
        assertThat(dataValue(future, "statusText")).isEqualTo("未执行");

        String expiring = signRaw(employee, typeId(1), "FLOW-CTR-105",
                OaTime.today().minusDays(5), OaTime.today().plusDays(10));
        assertThat(dataValue(expiring, "expiring")).isEqualTo("true");
        assertThat(rows(get("/api/personnel/contract/signed?keyword=FLOW-CTR-C&expiring=1")))
                .hasSize(1);
        assertThat(rows(get("/api/personnel/contract/signed?keyword=FLOW-CTR-C"))).hasSize(4);
    }

    @Test
    void renewKeepsContinuityOrSignDate() {
        long employee = onboard("FLOW-CTR-D", "合同丁", 0, OaTime.today().minusDays(200));
        String signed = signRaw(employee, typeId(1), "FLOW-CTR-201",
                OaTime.today().minusDays(100), OaTime.today().plusDays(30));
        long oldId = Long.parseLong(dataValue(signed, "id"));
        LocalDate oldEnd = OaTime.today().plusDays(30);

        String renewed = post("/api/personnel/contract/renew", Map.of(
                "contractIds", List.of(String.valueOf(oldId), "99999999"),
                "endDate", OaTime.DATE.format(OaTime.today().plusDays(500)),
                "keepContinue", true));
        assertThat(code(renewed)).isEqualTo("OK");
        assertThat(number(renewed, "successCount")).isEqualTo(1);
        assertThat(number(renewed, "errorCount")).isEqualTo(1);
        assertThat(String.valueOf(((List<?>) JsonPath.parse(renewed)
                .read("$.data.errorList", Object.class)).get(0))).contains("99999999");

        List<Map<String, Object>> second = rows(
                get("/api/personnel/contract/records?keyword=FLOW-CTR-201-R2"));
        assertThat(second).hasSize(1);
        assertThat(String.valueOf(second.get(0).get("contractNo"))).isEqualTo("FLOW-CTR-201-R2");
        assertThat(String.valueOf(second.get(0).get("startDate")))
                .isEqualTo(OaTime.DATE.format(oldEnd.plusDays(1)));
        assertThat(String.valueOf(second.get(0).get("signNum"))).isEqualTo("2");

        String third = post("/api/personnel/contract/renew", Map.of(
                "contractIds", List.of(String.valueOf(second.get(0).get("id"))),
                "endDate", OaTime.DATE.format(OaTime.today().plusDays(600)),
                "signDate", OaTime.DATE.format(OaTime.today().minusDays(1)),
                "keepContinue", false));
        assertThat(code(third)).isEqualTo("OK");
        List<Map<String, Object>> tail = rows(
                get("/api/personnel/contract/records?keyword=FLOW-CTR-201-R2-R3"));
        assertThat(tail).hasSize(1);
        assertThat(String.valueOf(tail.get(0).get("startDate")))
                .isEqualTo(OaTime.DATE.format(OaTime.today().minusDays(1)));
        assertThat(String.valueOf(tail.get(0).get("statusRaw"))).isEqualTo("0");
        assertThat(String.valueOf(tail.get(0).get("signNum"))).isEqualTo("3");
    }
}
