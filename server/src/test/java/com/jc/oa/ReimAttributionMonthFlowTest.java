package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 报销费用归属月填报表单链路 (ticket 02): 报销人填报发生日期与可选归属月; 归属月缺省取发生月份,
 * 填了以填报为准; 非法归属月/越权改归属月被拒; 财务可改归属月并留痕。
 */
@SuppressWarnings("unchecked")
class ReimAttributionMonthFlowTest extends ReimAttributionTestSupport {

    @Test
    void formCapturesOccurrenceDateAndAttributionMonthDefaultingToOccurrenceMonth() {
        ledgerProject(9121, "PRJ-ATTR", "归属月项目", BIZ_NICK);
        long defaultForm = applyReim("PRJ-ATTR", "归属月项目", "2026-11-12", null, "50000");
        assertThat(reimRow(defaultForm)).containsEntry("occurredOn", "2026-11-12")
                .containsEntry("attributionMonth", "2026-11")
                .containsEntry("state", "待财务审批");
        long explicitForm = applyReim("PRJ-ATTR", "归属月项目", "2026-11-20", "2026-10", "120");
        assertThat(reimRow(explicitForm)).containsEntry("occurredOn", "2026-11-20")
                .containsEntry("attributionMonth", "2026-10");
        String bad = applyReimRaw("PRJ-ATTR", "归属月项目", "2026-11-20", "2026-13", "100");
        assertThat(code(bad)).as(bad).isEqualTo("REIM-0004");
    }

    @Test
    void financeAdjustsAttributionMonthWithoutFinancePointIsDenied() {
        ledgerProject(9122, "PRJ-ATTR2", "归属月调整项目", BIZ_NICK);
        long form = applyReim("PRJ-ATTR2", "归属月调整项目", "2026-11-12", null, "50000");
        String code = String.valueOf(reimRow(form).get("id"));

        String biz = bizCookie();
        assertThat(postStatus(biz, PERIOD_PATH,
                Map.of("id", code, "attributionMonth", "2026-12"))).isEqualTo(403);
        assertThat(reimRow(form)).containsEntry("attributionMonth", "2026-11");

        String fin = baseSession("attr_fin", "归属月财务", "finance",
                "[\"act:reim.finance\"]", 1);
        String ok = postAs(fin, PERIOD_PATH,
                Map.of("id", code, "attributionMonth", "2026-12"));
        assertOk(ok);
        Map<String, Object> adjusted = reimRow(form);
        assertThat(adjusted).containsEntry("attributionMonth", "2026-12");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) adjusted.get("logs");
        assertThat(logs).extracting(l -> l.get("what"))
                .anyMatch(what -> String.valueOf(what).contains("调整费用归属月"));

        assertThat(code(postAs(fin, PERIOD_PATH,
                Map.of("id", code, "attributionMonth", "2026-1")))).isEqualTo("REIM-0004");
        assertThat(reimRow(form)).containsEntry("attributionMonth", "2026-12");
    }
}
