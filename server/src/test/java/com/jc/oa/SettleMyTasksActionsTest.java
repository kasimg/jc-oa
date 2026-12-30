package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** App 待办动作集成测试: 发起人动作里撤回仅在待商务审批 (status=1) 下发 */
class SettleMyTasksActionsTest extends SettleChainSupport {

    @Test
    @SuppressWarnings("unchecked")
    void withdrawActionOnlyOnPendingBizStatus() {
        insertSup(9101, "待办供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-MT", "待办项目");
        for (int status = 0; status <= 6; status++) {
            insertApply(9300 + status, "SA-2612-T" + status, 9101, "待办供应商", 9101,
                    "2026-12", status, 1, "镇江嘉创", 3, "100", smokeUserId, SMOKE_NAME);
        }
        Map<String, Object> data = JsonPath.parse(get("/api/settle/my-tasks")).read("$.data");
        List<Map<String, Object>> mine = (List<Map<String, Object>>) data.get("mine");
        Map<String, List<String>> actions = mine.stream().collect(Collectors.toMap(
                m -> (String) m.get("code"), m -> (List<String>) m.get("actions")));
        assertThat(actions.get("SA-2612-T0")).containsExactly("draft-submit");
        assertThat(actions.get("SA-2612-T1")).containsExactly("withdraw");
        assertThat(actions.get("SA-2612-T2")).isEmpty();
        assertThat(actions.get("SA-2612-T3")).isEmpty();
        assertThat(actions.get("SA-2612-T4")).isEmpty();
        assertThat(actions.get("SA-2612-T5")).isEmpty();
        assertThat(actions.get("SA-2612-T6")).containsExactly("resubmit");
    }
}
