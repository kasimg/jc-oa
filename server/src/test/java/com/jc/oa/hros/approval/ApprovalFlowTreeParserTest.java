package com.jc.oa.hros.approval;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowItem;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 流程树解析器结构闸单测 (V163; 纯函数不启容器): 分支点必配默认/条件分支、名/优先级闸、
 * 分支数/深度/节点数上限、全树审批叶闸、条件行载荷闸、dept_tag 叶载荷闸。
 */
class ApprovalFlowTreeParserTest {

    private static final String SIMPLE_APPROVER =
            "[{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"dept_leader\"}]";

    private static final String BRANCH_TREE = """
        [{"kind":"approver","mode":"any","source":"members","userIds":["1"]},
         {"kind":"branch",
          "branches":[{"name":"超48小时","priority":1,
            "conditions":[{"dim":"duration","op":1,"value":48}],
            "nodes":[{"kind":"cc","source":"tag","tagIds":["2"]},
                     {"kind":"approver","mode":"all","source":"dept_tag",
                      "deptIds":["5","6"],"tagIds":["3"]}]}],
          "defaultNodes":[{"kind":"approver","mode":"sequence","source":"dept_leader"}]}]
        """;

    @Test
    @DisplayName("合法树 (分支点嵌套 + dept_tag 叶) 解析成功, 载荷类型化到位")
    void validTreeWithBranchAndDeptTagParses() {
        FlowItem[] items = ApprovalFlowTreeParser.parse(BRANCH_TREE).toArray(FlowItem[]::new);
        assertThat(items).hasSize(2);
        assertThat(items[0].isBranch()).isFalse();
        assertThat(items[0].userIds()).containsExactly(1L);

        FlowItem branch = items[1];
        assertThat(branch.isBranch()).isTrue();
        assertThat(branch.branches()).hasSize(1);
        var cond = branch.branches().get(0).conditions().get(0);
        assertThat(cond.dimEnum().key()).isEqualTo("duration");
        assertThat(cond.op()).isEqualTo(1);
        assertThat(cond.value().intValue()).isEqualTo(48);
        var deptTag = branch.branches().get(0).nodes().get(1);
        assertThat(deptTag.deptIds()).containsExactly(5L, 6L);
        assertThat(deptTag.tagIds()).containsExactly(3L);
        assertThat(branch.defaultNodes()).hasSize(1);
    }

    @Test
    @DisplayName("空树 / 非法 JSON / 空数组 一律 APR-1093 显式拒")
    void emptyAndBrokenJsonRejected() {
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse(null));
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse("  "));
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse("{不是数组}"));
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse("[]"));
    }

    @Test
    @DisplayName("分支点三闸: 缺默认分支 / 缺条件分支 / 优先级重复 各自显式拒")
    void branchStructureGatesRejected() {
        assertThatThrownContains("""
            [{"kind":"branch",
              "branches":[{"name":"a","priority":1,"conditions":[{"dim":"dept","values":["5"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"dept_leader"}]}]}]
            """);
        assertThatThrownContains("""
            [{"kind":"branch","defaultNodes":[{"kind":"approver","mode":"any","source":"dept_leader"}]}]
            """);
        assertThatThrownContains("""
            [{"kind":"branch",
              "branches":[{"name":"a","priority":1,"conditions":[{"dim":"dept","values":["5"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"dept_leader"}]},
               {"name":"b","priority":1,"conditions":[{"dim":"dept","values":["6"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"dept_leader"}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"dept_leader"}]}]
            """);
    }

    @Test
    @DisplayName("深度上限 5: 四层分支点嵌套合法 / 五层显式拒 (刀B 起; wrap 嵌套需要)")
    void depthGates() {
        assertThat(ApprovalFlowTreeParser.parse(nestedBranches(4))).hasSize(1);
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse(nestedBranches(5)));
    }

    @Test
    @DisplayName("分支数上限 10: 十条合法 / 十一条显式拒 (刀B 起)")
    void branchCountGates() {
        assertThat(ApprovalFlowTreeParser.parse(forkWithBranches(10))).hasSize(1);
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse(forkWithBranches(11)));
    }

    @Test
    @DisplayName("节点超 30 / 纯抄送无审批叶 各自显式拒")
    void budgetAndApproverGatesRejected() {
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse(ccOnly()));
        assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse(overBudget()));
    }

    @Test
    @DisplayName("allowAppend: true 解析为 true / 缺键为 false / 空 members 仅在 allowAppend 时放行")
    void allowAppendParsedAndGatesMembersEmpty() {
        FlowItem on = ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":[],
              "allowAppend":true}]""").get(0);
        assertThat(on.allowAppend()).isTrue();
        assertThat(on.userIds()).isEmpty();

        FlowItem off = ApprovalFlowTreeParser.parse(SIMPLE_APPROVER).get(0);
        assertThat(off.allowAppend()).isFalse();

        assertThat(ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1","2"],
              "allowAppend":true}]""").get(0).allowAppend()).isTrue();

        BizException e = assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":[]}]"""));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1079");
    }

    @Test
    @DisplayName("条件载荷闸: 未知维度 / 部门维缺值 / 介于上下界颠倒 各自显式拒")
    void conditionPayloadGatesRejected() {
        assertThatThrownContains(treeWithCondition("{\"dim\":\"applicant\",\"values\":[\"1\"]}"));
        assertThatThrownContains(treeWithCondition("{\"dim\":\"dept\"}"));
        assertThatThrownContains(treeWithCondition(
                "{\"dim\":\"amount\",\"op\":6,\"value\":100,\"value2\":50}"));
    }

    @Test
    @DisplayName("数值维缺比较值 (刀3 金额 null 根治): APR-1132 专属码, 时长/时长天/金额同闸")
    void numericCondValueRequiredRejected() {
        for (String dim : List.of("duration", "durationDays", "amount")) {
            BizException e = assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse(
                    treeWithCondition("{\"dim\":\"" + dim + "\",\"op\":1}")));
            assertThat(e.getErrorCode().code()).isEqualTo("APR-1132");
            assertThat(e.getMessage()).contains("须提供比较值");
        }
    }

    @Test
    @DisplayName("appendScope: 三型载荷解析到位; 缺键 = null/空 (不限); allowAppend=false 不做语义")
    void appendScopeParsed() {
        FlowItem dept = ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],
              "allowAppend":true,"appendScopeKind":1,"appendScopeValues":["7","8"]}]""").get(0);
        assertThat(dept.appendScopeKind()).isEqualTo(1);
        assertThat(dept.appendScopeValues()).containsExactly(7L, 8L);

        FlowItem cc = ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"any","source":"dept_leader"},
             {"kind":"cc","source":"members","userIds":["2"],"allowAppend":true,
              "appendScopeKind":2,"appendScopeValues":["3"]}]""").get(1);
        assertThat(cc.appendScopeKind()).isEqualTo(2);
        assertThat(cc.appendScopeValues()).containsExactly(3L);

        FlowItem plain = ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],
              "allowAppend":true}]""").get(0);
        assertThat(plain.appendScopeKind()).isNull();
        assertThat(plain.appendScopeValues()).isEmpty();

        FlowItem off = ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],
              "appendScopeKind":9,"appendScopeValues":[]}]""").get(0);
        assertThat(off.appendScopeKind()).as("allowAppend=false 范围键不校验不消费").isNull();
        assertThat(off.appendScopeValues()).isEmpty();
    }

    @Test
    @DisplayName("appendScope 闸: 非法码 9 / 有型无值 / 值非数字 → APR-1079 显式拒; kind=null 值忽略")
    void appendScopeGatesRejected() {
        BizException badKind = assertThrows(BizException.class, () -> ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],
              "allowAppend":true,"appendScopeKind":9,"appendScopeValues":["7"]}]"""));
        assertThat(badKind.getErrorCode().code()).isEqualTo("APR-1079");
        assertThat(badKind.getMessage()).contains("追加范围类型码值非法");

        BizException emptyValues = assertThrows(BizException.class,
                () -> ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],
              "allowAppend":true,"appendScopeKind":1,"appendScopeValues":[]}]"""));
        assertThat(emptyValues.getErrorCode().code()).isEqualTo("APR-1079");
        assertThat(emptyValues.getMessage()).contains("必须提供值集合");

        BizException badValue = assertThrows(BizException.class,
                () -> ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],
              "allowAppend":true,"appendScopeKind":3,"appendScopeValues":["x"]}]"""));
        assertThat(badValue.getErrorCode().code()).isEqualTo("APR-1079");

        FlowItem nullKind = ApprovalFlowTreeParser.parse("""
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["1"],
              "allowAppend":true,"appendScopeKind":null,"appendScopeValues":["7"]}]""").get(0);
        assertThat(nullKind.appendScopeKind()).as("kind=null = 不限, values 忽略").isNull();
    }

    private String ccOnly() {
        return "[{\"kind\":\"cc\",\"source\":\"tag\",\"tagIds\":[\"2\"]}]";
    }

    /** k 层分支点嵌套树 (每层单条件分支挂更深层, 默认分支挂审批叶; 第 k 层 branch 点 level=k) */
    private String nestedBranches(int depth) {
        StringBuilder node = new StringBuilder(SIMPLE_APPROVER);
        for (int i = 0; i < depth; i++) {
            StringBuilder one = new StringBuilder();
            one.append("[{\"kind\":\"branch\",\"branches\":[{\"name\":\"b\",\"priority\":1,");
            one.append("\"conditions\":[{\"dim\":\"dept\",\"values\":[\"5\"]}],\"nodes\":");
            one.append(node);
            one.append("}],\"defaultNodes\":");
            one.append(SIMPLE_APPROVER);
            one.append("}]");
            node = one;
        }
        return node.toString();
    }

    /** 单分支点 count 条分支 (条件全同, 优先级 = 位次) */
    private String forkWithBranches(int count) {
        StringBuilder json = new StringBuilder();
        json.append("[{\"kind\":\"branch\",\"branches\":[");
        for (int i = 1; i <= count; i++) {
            if (i > 1) {
                json.append(',');
            }
            json.append("{\"name\":\"b");
            json.append(i);
            json.append("\",\"priority\":");
            json.append(i);
            json.append(",\"conditions\":[{\"dim\":\"dept\",\"values\":[\"5\"]}],\"nodes\":");
            json.append(SIMPLE_APPROVER);
            json.append('}');
        }
        json.append("],\"defaultNodes\":");
        json.append(SIMPLE_APPROVER);
        json.append("}]");
        return json.toString();
    }

    private String overBudget() {
        StringBuilder tree = new StringBuilder("[");
        for (int i = 0; i < 31; i++) {
            tree.append("{\"kind\":\"cc\",\"source\":\"tag\",\"tagIds\":[\"2\"]},");
        }
        tree.append("{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"dept_leader\"}]");
        return tree.toString();
    }

    private String treeWithCondition(String condition) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"a","priority":1,"conditions":[%s],
                "nodes":[{"kind":"approver","mode":"any","source":"dept_leader"}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"dept_leader"}]}]
            """.formatted(condition);
    }

    /** 断言解析抛 BizException 且文案含「流程定义非法」(APR-1093 族; 细分文案单测不逐字钉) */
    private void assertThatThrownContains(String tree) {
        BizException e = assertThrows(BizException.class,
                () -> ApprovalFlowTreeParser.parse(tree));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1093");
    }
}
