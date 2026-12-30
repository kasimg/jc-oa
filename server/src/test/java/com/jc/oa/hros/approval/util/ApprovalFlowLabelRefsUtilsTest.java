package com.jc.oa.hros.approval.util;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 标签合并流程引用改写 (刀④ T2): 五类落点 (条件 empTag / initiator 条件 / 发起申请节点 /
 * 节点 tagIds / 追加范围 values) + 旧路由 nodes 同两处; 类型保真、同值去重、无引用原文不动。
 */
class ApprovalFlowLabelRefsUtilsTest {

    private static final long OLD = 11L;
    private static final long NEW = 22L;

    private static String tree() {
        return """
            [
              {"kind":"initiator","initiatorKind":2,"values":["11","33"]},
              {"kind":"branch","branches":[
                {"name":"标签命中","priority":1,
                 "conditions":[{"dim":"empTag","values":["11","22"]},
                               {"dim":"initiator","initiatorKind":2,"values":["11","33"]},
                               {"dim":"initiator","initiatorKind":3,"values":["11"]},
                               {"dim":"dept","values":["11"]}],
                 "nodes":[{"kind":"approver","mode":"sequence","source":"tag","tagIds":["11"]}]}],
               "defaultNodes":[{"kind":"approver","mode":"sequence","source":"dept_tag",
                                "deptIds":["5"],"tagIds":["11","22"],"allowAppend":true,
                                "appendScopeKind":2,"appendScopeValues":["11"]},
                               {"kind":"cc","mode":"any","source":"members","userIds":["1"],
                                "allowAppend":true,"appendScopeKind":2,"appendScopeValues":["11"]}]}
            ]
            """;
    }

    @Test
    @DisplayName("T2 五落点全改指目标: 条件/发起节点/tagIds/追加范围, 同值去重")
    void rewriteTreeAllSpots() throws Exception {
        String out = ApprovalFlowLabelRefsUtils.rewriteTree(tree(), OLD, NEW);
        assertThat(JsonPath.parse(out).read("$[0].values", List.class))
                .containsExactly("22", "33");
        assertThat(JsonPath.parse(out).read("$[1].branches[0].conditions[0].values",
                List.class)).containsExactly("22");
        assertThat(JsonPath.parse(out).read("$[1].branches[0].conditions[1].values",
                List.class)).containsExactly("22", "33");
        // initiator kind=3 (成员) 与 dept 维的 "11" 不是标签 id, 不得改
        assertThat(JsonPath.parse(out).read("$[1].branches[0].conditions[2].values",
                List.class)).containsExactly("11");
        assertThat(JsonPath.parse(out).read("$[1].branches[0].conditions[3].values",
                List.class)).containsExactly("11");
        assertThat(JsonPath.parse(out).read("$[1].branches[0].nodes[0].tagIds",
                List.class)).containsExactly("22");
        assertThat(JsonPath.parse(out).read("$[1].defaultNodes[0].tagIds",
                List.class)).containsExactly("22");
        assertThat(JsonPath.parse(out).read("$[1].defaultNodes[0].appendScopeValues",
                List.class)).containsExactly("22");
        assertThat(JsonPath.parse(out).read("$[1].defaultNodes[1].appendScopeValues",
                List.class)).containsExactly("22");
    }

    @Test
    @DisplayName("类型保真: 数字元素改写后仍是数字 (与字符串同值合并去重)")
    void rewriteKeepsValueType() throws Exception {
        String out = ApprovalFlowLabelRefsUtils.rewriteTree(
                "[{\"kind\":\"approver\",\"mode\":\"sequence\",\"source\":\"tag\","
                        + "\"tagIds\":[11,\"11\",22]}]", OLD, NEW);
        assertThat(JsonPath.parse(out).read("$[0].tagIds[0]", Object.class))
                .isInstanceOf(Number.class);
        assertThat(JsonPath.parse(out).read("$[0].tagIds", List.class))
                .containsExactly(22);
    }

    @Test
    @DisplayName("旧路由 nodes: tag 来源 tagIds 与追加范围 values 改指, members 的 userIds 不动")
    void rewriteRouteNodes() throws Exception {
        String nodes = """
            [{"kind":"approver","mode":"sequence","source":"tag","tagIds":["11"]},
             {"kind":"approver","mode":"sequence","source":"members","userIds":["11"]},
             {"kind":"cc","mode":"any","source":"members","userIds":["1"],"allowAppend":true,
              "appendScopeKind":2,"appendScopeValues":["11","33"]}]
            """;
        String out = ApprovalFlowLabelRefsUtils.rewriteNodes(nodes, OLD, NEW);
        assertThat(JsonPath.parse(out).read("$[0].tagIds", List.class))
                .containsExactly("22");
        assertThat(JsonPath.parse(out).read("$[1].userIds", List.class))
                .containsExactly("11");
        assertThat(JsonPath.parse(out).read("$[2].appendScopeValues", List.class))
                .containsExactly("22", "33");
    }

    @Test
    @DisplayName("无引用原文不动 (含空串/空数组); 无变化返回同对象")
    void untouchedWhenNoReference() {
        String noRef = "[{\"kind\":\"approver\",\"mode\":\"sequence\",\"source\":\"tag\","
                + "\"tagIds\":[\"33\"]}]";
        assertThat(ApprovalFlowLabelRefsUtils.rewriteTree(noRef, OLD, NEW)).isSameAs(noRef);
        assertThat(ApprovalFlowLabelRefsUtils.rewriteTree("", OLD, NEW)).isEmpty();
        assertThat(ApprovalFlowLabelRefsUtils.rewriteNodes("[]", OLD, NEW)).isEqualTo("[]");
    }
}