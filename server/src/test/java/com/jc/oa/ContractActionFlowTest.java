package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 合同管理族集成测试 (动作线): 办结 (单+批) → 解除/终止 (单+批, 日期窗口) →
 * 调整类型 → 未签员工/待解除员工/概况五计数。
 */
class ContractActionFlowTest extends ContractFlowTestSupport {

    @Test
    void finalizeSingleAndBatch() {
        long employee = onboard("FLOW-CTR-E1", "合同戊一", 0, OaTime.today().minusDays(120));
        LocalDate start = OaTime.today().minusDays(90);
        LocalDate end = OaTime.today().plusDays(90);
        long first = signId(employee, typeId(1), "FLOW-CTR-101", start, end);
        long second = signId(employee, typeId(1), "FLOW-CTR-102", start, end);
        String today = OaTime.DATE.format(OaTime.today());

        String finalized = post("/api/personnel/contract/finalize",
                Map.of("id", String.valueOf(first), "finalizeDate", today));
        assertThat(code(finalized)).isEqualTo("OK");
        assertThat(dataValue(finalized, "finalizeDate")).isEqualTo(today);

        String batch = post("/api/personnel/contract/batch-finalize",
                Map.of("ids", List.of(String.valueOf(second), "99999999"), "finalizeDate", today));
        assertThat(number(batch, "successCount")).isEqualTo(1);
        assertThat(number(batch, "errorCount")).isEqualTo(1);

        List<Map<String, Object>> ledger = rows(
                get("/api/personnel/contract/signed?keyword=FLOW-CTR-E1"));
        assertThat(ledger).hasSize(2);
        assertThat(ledger).allSatisfy(row -> assertThat(
                String.valueOf(row.get("finalizeDate"))).isEqualTo(today));
    }

    @Test
    void removeGuardedByStateAndWindow() {
        long employee = onboard("FLOW-CTR-E2", "合同戊二", 0, OaTime.today().minusDays(120));
        LocalDate start = OaTime.today().minusDays(90);
        LocalDate end = OaTime.today().plusDays(90);
        long first = signId(employee, typeId(1), "FLOW-CTR-201", start, end);
        long second = signId(employee, typeId(1), "FLOW-CTR-202", start, end);
        String today = OaTime.DATE.format(OaTime.today());

        String removed = post("/api/personnel/contract/remove",
                Map.of("id", String.valueOf(first), "date", today, "remark", "协商解除"));
        assertThat(dataValue(removed, "statusText")).isEqualTo("已解除");
        assertThat(dataValue(removed, "endDateActual")).isEqualTo(today);
        assertThat(dataValue(removed, "endReason")).isEqualTo("协商解除");
        assertThat(code(post("/api/personnel/contract/remove",
                Map.of("id", String.valueOf(first), "date", today)))).isEqualTo("CTR-1012");
        assertThat(code(post("/api/personnel/contract/remove", Map.of(
                "id", String.valueOf(second),
                "date", OaTime.DATE.format(end.plusDays(3)))))).isEqualTo("CTR-1013");

        String batch = post("/api/personnel/contract/batch-remove",
                Map.of("ids", List.of(String.valueOf(second), "99999999"), "date", today));
        assertThat(number(batch, "successCount")).isEqualTo(1);
        assertThat(number(batch, "errorCount")).isEqualTo(1);
        assertThat(rows(get("/api/personnel/contract/signed?keyword=FLOW-CTR-E2"))).isEmpty();
        assertThat(rows(get("/api/personnel/contract/records?keyword=FLOW-CTR-E2"))).hasSize(2);
    }

    @Test
    void terminateSingleAndBatch() {
        long employee = onboard("FLOW-CTR-E3", "合同戊三", 0, OaTime.today().minusDays(120));
        LocalDate start = OaTime.today().minusDays(90);
        LocalDate end = OaTime.today().plusDays(90);
        long first = signId(employee, typeId(1), "FLOW-CTR-301", start, end);
        long second = signId(employee, typeId(1), "FLOW-CTR-302", start, end);
        long third = signId(employee, typeId(1), "FLOW-CTR-303", start, end);
        String today = OaTime.DATE.format(OaTime.today());

        String terminated = post("/api/personnel/contract/terminate",
                Map.of("id", String.valueOf(first), "date", today));
        assertThat(dataValue(terminated, "statusText")).isEqualTo("已终止");
        assertThat(code(post("/api/personnel/contract/terminate",
                Map.of("id", String.valueOf(first), "date", today)))).isEqualTo("CTR-1012");

        String outOfRange = post("/api/personnel/contract/batch-terminate",
                Map.of("ids", List.of(String.valueOf(second)), "date",
                        OaTime.DATE.format(start.minusDays(1))));
        assertThat(number(outOfRange, "successCount")).isZero();
        assertThat(number(outOfRange, "errorCount")).isEqualTo(1);
        String batch = post("/api/personnel/contract/batch-terminate",
                Map.of("ids", List.of(String.valueOf(second), String.valueOf(third)),
                        "date", today));
        assertThat(number(batch, "successCount")).isEqualTo(2);
        assertThat(rows(get("/api/personnel/contract/signed?keyword=FLOW-CTR-E3"))).isEmpty();
        assertThat(rows(get("/api/personnel/contract/records?keyword=FLOW-CTR-E3")))
                .hasSize(3);
    }

    @Test
    void changeTypeRespectsApplicabilityAndWindow() {
        long employee = onboard("FLOW-CTR-F", "合同己", 0, OaTime.today().minusDays(60));
        long id = signId(employee, typeId(1), "FLOW-CTR-401",
                OaTime.today().minusDays(30), OaTime.today().plusDays(300));

        String changed = post("/api/personnel/contract/change-type",
                Map.of("id", String.valueOf(id), "contractTypeId", String.valueOf(typeId(7))));
        assertThat(code(changed)).isEqualTo("OK");
        assertThat(dataValue(changed, "contractTypeTitle")).isEqualTo("以完成一定工作任务为期限");
        assertThat(code(post("/api/personnel/contract/change-type",
                Map.of("id", String.valueOf(id), "contractTypeId", String.valueOf(typeId(2))))))
                .isEqualTo("CTR-1006");
        assertThat(code(post("/api/personnel/contract/change-type",
                Map.of("id", String.valueOf(id), "contractTypeId", String.valueOf(typeId(4))))))
                .isEqualTo("CTR-1011");

        assertThat(code(post("/api/personnel/contract/remove", Map.of(
                "id", String.valueOf(id), "date", OaTime.DATE.format(OaTime.today())))))
                .isEqualTo("OK");
        assertThat(code(post("/api/personnel/contract/change-type",
                Map.of("id", String.valueOf(id), "contractTypeId", String.valueOf(typeId(7))))))
                .isEqualTo("CTR-1012");
    }

    @Test
    void notSignedAndNeedTerminate() {
        long employee = onboard("FLOW-CTR-G", "合同庚", 0, OaTime.today().minusDays(50));
        List<Map<String, Object>> notSigned = rows(
                get("/api/personnel/contract/not-signed?keyword=FLOW-CTR-G"));
        assertThat(notSigned).hasSize(1);
        assertThat(String.valueOf(notSigned.get(0).get("workStatusText"))).isEqualTo("正式");
        assertThat(String.valueOf(notSigned.get(0).get("lastContractEndDate"))).isEmpty();

        signId(employee, typeId(1), "FLOW-CTR-501",
                OaTime.today().minusDays(20), OaTime.today().plusDays(200));
        assertThat(rows(get("/api/personnel/contract/not-signed?keyword=FLOW-CTR-G"))).isEmpty();

        assertThat(code(post("/api/personnel/leave/apply", Map.of(
                "employeeId", String.valueOf(employee), "leaveType", 4, "leaveReason", 19,
                "leaveDate", OaTime.DATE.format(OaTime.today().plusDays(5)))))).isEqualTo("OK");
        List<Map<String, Object>> needTerminate = rows(
                get("/api/personnel/contract/need-terminate"));
        assertThat(needTerminate).anySatisfy(row -> {
            assertThat(String.valueOf(row.get("empNo"))).isEqualTo("FLOW-CTR-G");
            assertThat(String.valueOf(row.get("contractCount"))).isEqualTo("1");
        });
        assertThat(rows(get("/api/personnel/contract/signed?keyword=FLOW-CTR-G"))).hasSize(1);
    }

    @Test
    void statsDeltas() {
        Map<String, Object> base = stats();
        long unsignBase = statOf(base, "unsignCount");
        long expireBase = statOf(base, "expireCount");
        long unrenewBase = statOf(base, "unrenewCount");
        long abnormalBase = statOf(base, "abnormalCount");
        long signBase = statOf(base, "signCount");

        long employee = onboard("FLOW-CTR-H", "合同辛", 0, OaTime.today().minusDays(50));
        assertThat(statOf(stats(), "unsignCount")).isEqualTo(unsignBase + 1);

        signId(employee, typeId(1), "FLOW-CTR-601",
                OaTime.today().minusDays(20), OaTime.today().plusDays(10));
        Map<String, Object> afterSign = stats();
        assertThat(statOf(afterSign, "unsignCount")).isEqualTo(unsignBase);
        assertThat(statOf(afterSign, "expireCount")).isEqualTo(expireBase + 1);
        assertThat(statOf(afterSign, "signCount")).isEqualTo(signBase + 1);

        long stale = signId(employee, typeId(1), "FLOW-CTR-602",
                OaTime.today().minusDays(100), OaTime.today().minusDays(1));
        assertThat(statOf(stats(), "unrenewCount")).isEqualTo(unrenewBase + 1);

        assertThat(code(post("/api/personnel/contract/remove", Map.of(
                "id", String.valueOf(stale),
                "date", OaTime.DATE.format(OaTime.today().minusDays(1)))))).isEqualTo("OK");
        Map<String, Object> afterRemove = stats();
        assertThat(statOf(afterRemove, "unrenewCount")).isEqualTo(unrenewBase);
        assertThat(statOf(afterRemove, "abnormalCount")).isEqualTo(abnormalBase + 1);
    }
}
