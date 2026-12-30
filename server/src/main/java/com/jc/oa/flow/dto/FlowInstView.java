package com.jc.oa.flow.dto;

import java.util.List;
import java.util.Map;

/**
 * 流程实例聚合行 (契约 §1 flowInsts[] / §2 流转面六端点返回体)。
 * data = 发起表单动态数据, nodes = 发起时快照, 两者原样透传不具名。
 */
public record FlowInstView(String id, String formId, String defId, Integer defVer, String formName,
        String by, String byName, String dept, String at, Map<String, Object> data,
        List<FlowFileView> files, List<Map<String, Object>> nodes, int cur, String state,
        List<FlowStepView> steps, List<FlowUrgeView> urges, String note, int ver) {
}
