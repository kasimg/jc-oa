package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.entity.ApprovalRouteEntity;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalRouteMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 员工标签合并补全端点级 (刀④ T1~T4/T9~T10): 一次事务四件事 —— 挂人迁移去重、两标签计数按
 * 绑定表重数、流程定义树/旧路由引用改指目标、删源标签; 承接方失败整单回滚。员工桩 FLOW- 段,
 * 标签桩「刀4合并标签」前缀, 流程/路由桩「刀4合并流程/路由」前缀 (各例前物理清, 重跑幂等)。
 */
class OrgEmployeeLabelMergeFlowTest extends PersonnelFlowTestSupport {

    private static final String LABEL_PREFIX = "刀4合并标签";
    private static final String FLOW_PREFIX = "刀4合并流程";
    private static final String ROUTE_PREFIX = "刀4合并路由";
    private static final String ADD_PATH = "/api/org/employee-label/add";
    private static final String BIND_PATH = "/api/org/employee-label/bind";
    private static final String MERGE_PATH = "/api/org/employee-label/to-one";

    @Autowired
    private ApprovalFlowDefMapper flowDefMapper;
    @Autowired
    private ApprovalRouteMapper routeMapper;

    private long labelA;
    private long labelB;
    private long emp1;
    private long emp2;
    private long emp3;
    private long flowDefId;
    private long routeId;

    @BeforeEach
    void seedLabelsBindingsAndRefs() {
        cleanupFixtures();
        labelA = addLabel("刀4合并标签甲");
        labelB = addLabel("刀4合并标签乙");
        emp1 = onboard("FLOW-MERGE-1", "合并测试一", 0, LocalDate.of(2026, 1, 1));
        emp2 = onboard("FLOW-MERGE-2", "合并测试二", 0, LocalDate.of(2026, 1, 1));
        emp3 = onboard("FLOW-MERGE-3", "合并测试三", 0, LocalDate.of(2026, 1, 1));
        bind(labelA, List.of(emp1, emp2, emp3));
        bind(labelB, List.of(emp2));
        flowDefId = insertFlowDef();
        routeId = insertRoute();
    }

    private void cleanupFixtures() {
        jdbc.update("delete from hros_emp_label_rel where label_id in "
                + "(select id from hros_employee_label where label_name like ?)", LABEL_PREFIX + "%");
        jdbc.update("delete from hros_employee_label where label_name like ?", LABEL_PREFIX + "%");
        jdbc.update("delete from hros_approval_flow_def where name like ?", FLOW_PREFIX + "%");
        jdbc.update("delete from hros_approval_route where name like ?", ROUTE_PREFIX + "%");
    }

    private long addLabel(String name) {
        String resp = post(ADD_PATH, Map.of("labelName", name));
        assertThat(code(resp)).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "id"));
    }

    private void bind(long labelId, List<Long> employeeIds) {
        String resp = post(BIND_PATH, Map.of("labelId", String.valueOf(labelId),
                "employeeIds", employeeIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).isEqualTo("OK");
    }

    private long insertFlowDef() {
        ApprovalFlowDefEntity def = new ApprovalFlowDefEntity();
        def.setFormType(nextFormType());
        def.setName("刀4合并流程树");
        def.setTree(treeJson(labelA));
        def.setDedupMode(1);
        def.setEmptyNodeMode(1);
        def.setEnabled(true);
        def.setDefKind(1);
        flowDefMapper.insert(def);
        return def.getId();
    }

    private long insertRoute() {
        ApprovalRouteEntity route = new ApprovalRouteEntity();
        route.setFormType(nextFormType() + 1);
        route.setName("刀4合并路由");
        route.setPriority(10);
        route.setNodes(nodesJson(labelA));
        route.setIsDefault(false);
        route.setEnabled(true);
        routeMapper.insert(route);
        return route.getId();
    }

    private int nextFormType() {
        Integer max = jdbc.queryForObject(
                "select coalesce(max(form_type), 3000) from hros_approval_flow_def", Integer.class);
        return (max == null ? 3000 : max) + 1;
    }

    private String treeJson(long tagId) {
        String tag = String.valueOf(tagId);
        return """
            [
              {"kind":"initiator","initiatorKind":2,"values":["%1$s"]},
              {"kind":"branch","branches":[
                {"name":"标签命中","priority":1,
                 "conditions":[{"dim":"empTag","values":["%1$s","%2$s"]},
                               {"dim":"initiator","initiatorKind":2,"values":["%1$s"]}],
                 "nodes":[{"kind":"approver","mode":"sequence","source":"tag","tagIds":["%1$s"]}]}],
               "defaultNodes":[{"kind":"approver","mode":"sequence","source":"dept_tag",
                                "deptIds":["%3$d"],"tagIds":["%1$s"],"allowAppend":true,
                                "appendScopeKind":2,"appendScopeValues":["%1$s"]}]}
            ]
            """.formatted(tag, labelB, deptTech);
    }

    private String nodesJson(long tagId) {
        return """
            [{"kind":"approver","mode":"sequence","source":"tag","tagIds":["%1$s"]},
             {"kind":"cc","mode":"any","source":"members","userIds":["1"],"allowAppend":true,
              "appendScopeKind":2,"appendScopeValues":["%1$s"]}]
            """.formatted(String.valueOf(tagId));
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private long countOfLabel(long labelId) {
        return count("select employee_number from hros_employee_label where id = ?", labelId);
    }

    private boolean labelDeleted(long labelId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select deleted from hros_employee_label where id = ?", Boolean.class, labelId));
    }

    @Test
    @DisplayName("T1/T3 合并甲→乙: 乙挂 3 人去重并入、计数按绑定表重数、甲消失")
    void mergeMigratesPeopleAndRecounts() {
        String resp = post(MERGE_PATH, Map.of("oldLabel", String.valueOf(labelA),
                "newLabel", String.valueOf(labelB)));
        assertThat(code(resp)).isEqualTo("OK");
        assertThat(labelDeleted(labelA)).isTrue();
        assertThat(labelDeleted(labelB)).isFalse();
        assertThat(countOfLabel(labelB)).isEqualTo(3);
        assertThat(count("select count(distinct employee_id) from hros_emp_label_rel "
                + "where deleted = false and label_id = ?", labelB)).isEqualTo(3);
        assertThat(count("select count(*) from hros_emp_label_rel where deleted = false "
                + "and label_id = ?", labelA)).isZero();
        assertThat(count("select count(*) from hros_emp_label_rel where deleted = true "
                + "and label_id = ?", labelA)).isEqualTo(3);
    }

    @Test
    @DisplayName("T2 合并后流程定义树五落点与旧路由同两处全部改指目标, 原 B 值去重")
    void mergeRewritesFlowRefs() throws Exception {
        String resp = post(MERGE_PATH, Map.of("oldLabel", String.valueOf(labelA),
                "newLabel", String.valueOf(labelB)));
        assertThat(code(resp)).isEqualTo("OK");
        String tree = jdbc.queryForObject("select tree from hros_approval_flow_def where id = ?",
                String.class, flowDefId);
        assertThat(tree).doesNotContain("\"" + labelA + "\"");
        assertThat(JsonPath.parse(tree).read("$[0].values", List.class))
                .containsExactly(String.valueOf(labelB));
        assertThat(JsonPath.parse(tree).read("$[1].branches[0].conditions[0].values", List.class))
                .containsExactly(String.valueOf(labelB)); // 甲+乙 去重为一
        assertThat(JsonPath.parse(tree).read("$[1].branches[0].conditions[1].values", List.class))
                .containsExactly(String.valueOf(labelB));
        assertThat(JsonPath.parse(tree).read("$[1].branches[0].nodes[0].tagIds", List.class))
                .containsExactly(String.valueOf(labelB));
        assertThat(JsonPath.parse(tree).read("$[1].defaultNodes[0].tagIds", List.class))
                .containsExactly(String.valueOf(labelB));
        assertThat(JsonPath.parse(tree).read("$[1].defaultNodes[0].appendScopeValues", List.class))
                .containsExactly(String.valueOf(labelB));
        String nodes = jdbc.queryForObject("select nodes from hros_approval_route where id = ?",
                String.class, routeId);
        assertThat(JsonPath.parse(nodes).read("$[0].tagIds", List.class))
                .containsExactly(String.valueOf(labelB));
        assertThat(JsonPath.parse(nodes).read("$[1].appendScopeValues", List.class))
                .containsExactly(String.valueOf(labelB));
    }

    @Test
    @DisplayName("T4 承接方失败整单回滚: 脏流程树致改写抛错, 标签/绑定/流程全不变")
    void mergeRollsBackWhenFlowRewriteFails() {
        ApprovalFlowDefEntity dirty = new ApprovalFlowDefEntity();
        dirty.setFormType(nextFormType() + 2);
        dirty.setName("刀4合并流程脏树");
        dirty.setTree("{}");
        dirty.setDedupMode(1);
        dirty.setEmptyNodeMode(1);
        dirty.setEnabled(true);
        dirty.setDefKind(1);
        flowDefMapper.insert(dirty);
        // 承接方 IllegalState 走 500 (非业务码信封); post() 恒断 200, 此处用原语取状态
        ResponseEntity<String> resp = rest.exchange(MERGE_PATH, HttpMethod.POST,
                new HttpEntity<>(Map.of("oldLabel", String.valueOf(labelA),
                        "newLabel", String.valueOf(labelB)), cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(500);
        assertThat(labelDeleted(labelA)).isFalse();
        assertThat(countOfLabel(labelA)).isEqualTo(3);
        assertThat(count("select count(*) from hros_emp_label_rel where deleted = false "
                + "and label_id = ?", labelA)).isEqualTo(3);
        assertThat(count("select count(*) from hros_emp_label_rel where deleted = false "
                + "and label_id = ?", labelB)).isEqualTo(1);
    }

    @Test
    @DisplayName("T9/T10 自合拒 ORG-1072; 目标查无拒 ORG-1070 (整单不落)")
    void mergeGuards() {
        assertThat(code(post(MERGE_PATH, Map.of("oldLabel", String.valueOf(labelA),
                "newLabel", String.valueOf(labelA))))).isEqualTo("ORG-1072");
        assertThat(code(post(MERGE_PATH, Map.of("oldLabel", String.valueOf(labelA),
                "newLabel", "99999999")))).isEqualTo("ORG-1070");
        assertThat(labelDeleted(labelA)).isFalse();
    }
}