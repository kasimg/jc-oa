package com.jc.oa.flow;

import com.jc.oa.FlowTestSupport;
import com.jc.oa.flow.entity.FlowRecordEntity;
import com.jc.oa.flow.service.FlowTexts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * flow 读契约 (D-flow §4): bootstrap flowTypes/flowInsts 逐键 —— 组装规则
 * defId 推导/ico 映射/files 剥 _files/cur=seq-1/steps 组装 role 反查/ver 现算。
 */
public class FlowReadTest extends FlowTestSupport {

    @Test
    void flowTypes_逐键组装() {
        formCond();
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("flowTypes");
        assertThat(rows).hasSize(1);
        Map<String, Object> t = rows.get(0);
        assertThat(t.get("code")).isEqualTo("FM-TESTA");
        assertThat(t.get("defId")).isEqualTo("FD-TESTA");
        assertThat(t.get("name")).isEqualTo("采购测试");
        assertThat(String.valueOf(t.get("desc"))).endsWith("模板");
        assertThat(t.get("enabled")).isEqualTo(true);
        assertThat(t.get("ver")).isEqualTo(1);
        List<Map<String, Object>> fields = (List<Map<String, Object>>) t.get("fields");
        assertThat(fields).hasSize(2);
        assertThat(fields.get(0)).containsEntry("key", "amount").containsEntry("req", true);
        assertThat(fields.get(1)).containsEntry("opts", "办公,生产");
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) t.get("nodes");
        assertThat(nodes).hasSize(2);
        Map<String, Object> when = (Map<String, Object>) nodes.get(1).get("when");
        assertThat(when).containsEntry("op", ">=").containsEntry("val", "5000");
    }

    /** 留痕行直插 (V169 写链退役后 steps 组装造数; id ASC = 时间线序) */
    private void record(long instId, String node, int action, Long operatorId,
            String operatorName, String comment) {
        FlowRecordEntity r = new FlowRecordEntity();
        r.setInstanceId(instId);
        r.setNodeName(node);
        r.setAction(action);
        r.setOperatorId(operatorId);
        r.setOperatorName(operatorName);
        r.setComment(comment);
        recordMapper.insert(r);
    }

    @Test
    void 种子八类_ico映射_新增兜底file() {
        assertThat(FlowTexts.icoOf("FM-SEAL")).isEqualTo("tag");
        assertThat(FlowTexts.icoOf("FM-BIZ-HC")).isEqualTo("users");
        assertThat(FlowTexts.icoOf("FM-BIZ-FIX")).isEqualTo("clock");
        assertThat(FlowTexts.icoOf("FM-NEW")).isEqualTo("file");
    }

    @Test
    @SuppressWarnings("unchecked")
    void flowInsts_发起后逐键() {
        formCond();
        inst("FM-TESTA", "{\"amount\":8000,\"cat\":\"办公\"}", condNodes);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("flowInsts");
        assertThat(rows).hasSize(1);
        Map<String, Object> r = rows.get(0);
        assertThat(String.valueOf(r.get("id"))).startsWith("FA-TESTA-").hasSize("FA-TESTA-".length() + 8);
        assertThat(r.get("formId")).isEqualTo("FM-TESTA");
        // B8a 行包砍 defId/defVer 两快照键 (B9b 端点轨): 快照语义由 def-save-nodes 写回读 + nodes 在行承载
        assertThat(r).doesNotContainKeys("defId", "defVer");
        assertThat(r.get("formName")).isEqualTo("采购测试");
        assertThat(r.get("by")).isEqualTo(SMOKE_USER);
        assertThat(r.get("byName")).isEqualTo(SMOKE_NAME);
        assertThat(r).doesNotContainKey("dept"); // B8a 行包砍 dept (B9b 端点轨)
        assertThat(String.valueOf(r.get("at"))).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(((Map<String, Object>) r.get("data"))).containsEntry("amount", 8000)
                .doesNotContainKey("_files");
        assertThat((List<?>) r.get("files")).isEmpty();
        assertThat(r.get("cur")).isEqualTo(0);
        assertThat(r.get("state")).isEqualTo("审批中");
        assertThat(r.get("note")).isEqualTo("");
        assertThat(r.get("ver")).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void steps_组装与role反查_含skip现算() {
        formCond();
        long instId = inst("FM-TESTA", "{\"amount\":100,\"cat\":\"办公\"}", condNodes);
        // 终态留痕直插 (V169 写链退役): 发起行 / 财务通过行 / 总经办条件跳过行 (系统+固定文案)
        record(instId, "发起", 0, smokeUserId, SMOKE_NAME, null);
        record(instId, "财务审核", 1, smokeUserId, SMOKE_NAME, "金额小于五千, 免总经办批");
        record(instId, "总经办审批", 1, null, "系统", "条件不满足，自动跳过");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) ((List<Map<String, Object>>) rows("flowInsts"))
                .get(0).get("steps");
        assertThat(steps).hasSize(3);
        assertThat(steps.get(0)).containsEntry("node", "发起").containsEntry("ok", true)
                .containsEntry("who", SMOKE_NAME).containsEntry("role", "员工");
        assertThat(steps.get(1)).containsEntry("node", "财务审核").containsEntry("ok", true)
                .containsEntry("role", "财务").containsEntry("note", "金额小于五千, 免总经办批");
        assertThat(steps.get(2)).containsEntry("node", "总经办审批").containsEntry("skip", true)
                .containsEntry("ok", true).containsEntry("who", "系统").containsEntry("role", "—")
                .containsEntry("note", "条件不满足，自动跳过");
    }
}
