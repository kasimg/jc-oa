package com.jc.oa.flow.dto;

import java.util.List;
import java.util.Map;

/**
 * 流程模板定义行 (契约 §1 flowTypes[] / §2 配置面四端点返回体)。
 * fields/nodes/hooks 是用户可配的动态 JSON 形状, 原样透传不具名。
 */
public record FlowTypeView(String code, String defId, String name, String desc, boolean enabled,
        String ico, String cat, List<Map<String, Object>> fields, List<Map<String, Object>> nodes,
        List<Map<String, Object>> hooks, int ver) {
}
