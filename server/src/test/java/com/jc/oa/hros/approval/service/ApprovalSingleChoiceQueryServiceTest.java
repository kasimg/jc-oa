package com.jc.oa.hros.approval.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 单人节点发起选人候选查询测试 (flowdef 读口 singleNodes): 只出 mode=single 且候选 >1 的审批叶,
 * 候选口径与物化同源 (成员 = 节点载荷; 标签/部门含下级 = 全树同源叶并集展开)。
 */
class ApprovalSingleChoiceQueryServiceTest {

    private final ApprovalFlowDefMapper flowDefMapper = mock(ApprovalFlowDefMapper.class);
    private final ApprovalOrgRefMapper orgRefMapper = mock(ApprovalOrgRefMapper.class);
    private final ApprovalSingleChoiceQueryService service =
            new ApprovalSingleChoiceQueryService(flowDefMapper, orgRefMapper);

    private static ApprovalFlowDefEntity def(String tree) {
        ApprovalFlowDefEntity def = new ApprovalFlowDefEntity();
        def.setEnabled(true);
        def.setTree(tree);
        return def;
    }

    @Test
    @DisplayName("三类单人节点各出一条; 候选 ≤1 与非单人节点不出")
    void nodesWithMultipleCandidates() {
        when(flowDefMapper.defaultByType(723)).thenReturn(def("["
                + "{\"kind\":\"approver\",\"mode\":\"single\",\"source\":\"members\",\"userIds\":[1,2]},"
                + "{\"kind\":\"approver\",\"mode\":\"single\",\"source\":\"members\",\"userIds\":[1]},"
                + "{\"kind\":\"approver\",\"mode\":\"sequence\",\"source\":\"members\",\"userIds\":[1,2]},"
                + "{\"kind\":\"approver\",\"mode\":\"single\",\"source\":\"dept_subtree\",\"deptIds\":[5]},"
                + "{\"kind\":\"branch\",\"branches\":[{\"name\":\"条件1\",\"priority\":1,"
                + "\"conditions\":[{\"dim\":\"dept\",\"values\":[\"6\"]}],"
                + "\"nodes\":[{\"kind\":\"approver\",\"mode\":\"single\",\"source\":\"tag\",\"tagIds\":[3]}]}],"
                + "\"defaultNodes\":[{\"kind\":\"approver\",\"mode\":\"single\",\"source\":\"tag\",\"tagIds\":[4]}]}]"));
        when(orgRefMapper.userIdsByDeptSubtree("5")).thenReturn(List.of(7L, 8L));
        when(orgRefMapper.userIdsByLabelCsv("3,4")).thenReturn(List.of(9L, 10L));

        List<ApprovalSingleChoiceQueryService.SingleChoiceNode> nodes = service.nodesOf(723);

        assertThat(nodes).containsExactly(
                new ApprovalSingleChoiceQueryService.SingleChoiceNode("members", List.of(1L, 2L)),
                new ApprovalSingleChoiceQueryService.SingleChoiceNode("dept_subtree", List.of(7L, 8L)),
                new ApprovalSingleChoiceQueryService.SingleChoiceNode("tag", List.of(9L, 10L)),
                new ApprovalSingleChoiceQueryService.SingleChoiceNode("tag", List.of(9L, 10L)));
        verify(orgRefMapper).userIdsByDeptSubtree("5");
        verify(orgRefMapper).userIdsByLabelCsv("3,4");
    }

    @Test
    @DisplayName("无启用定义 / 停用定义: 空表")
    void disabledDefEmpty() {
        when(flowDefMapper.defaultByType(any())).thenReturn(null);
        assertThat(service.nodesOf(9)).isEmpty();
        ApprovalFlowDefEntity off = def("[]");
        off.setEnabled(false);
        when(flowDefMapper.defaultByType(9)).thenReturn(off);
        assertThat(service.nodesOf(9)).isEmpty();
    }

    @Test
    @DisplayName("choiceScope: kind 3 {1,2} ∩ kind 1 子树 {2,3} = {2} (带范围节点取交集)")
    void choiceScopeIntersection() {
        when(flowDefMapper.defaultByType(724)).thenReturn(def("""
                [{"kind":"approver","mode":"any","source":"applicant_choice",
                  "choiceScopeKind":3,"choiceScopeValues":["1","2"]},
                 {"kind":"approver","mode":"any","source":"applicant_choice",
                  "choiceScopeKind":1,"choiceScopeValues":["5"]}]
                """));
        when(orgRefMapper.userIdsByDeptSubtree("5")).thenReturn(List.of(2L, 3L));

        ApprovalSingleChoiceQueryService.ChoiceScope scope = service.choiceScopeOf(724);

        assertThat(scope.needsChoice()).isTrue();
        assertThat(scope.choiceUserIds()).containsExactly(2L);
    }

    @Test
    @DisplayName("choiceScope: kind 0 不参与交集 (有节点即出手选, 允许集只看带型节点)")
    void choiceScopeKindZeroIgnored() {
        when(flowDefMapper.defaultByType(725)).thenReturn(def("""
                [{"kind":"approver","mode":"any","source":"applicant_choice",
                  "choiceScopeKind":3,"choiceScopeValues":["1"]},
                 {"kind":"approver","mode":"any","source":"applicant_choice",
                  "choiceScopeKind":0},
                 {"kind":"approver","mode":"any","source":"applicant_choice"}]
                """));

        ApprovalSingleChoiceQueryService.ChoiceScope scope = service.choiceScopeOf(725);

        assertThat(scope.needsChoice()).isTrue();
        assertThat(scope.choiceUserIds()).containsExactly(1L);
    }

    @Test
    @DisplayName("choiceScope: 树内无申请人自选 = (false,null); 全 kind 0 = (true,null 不限)")
    void choiceScopeNeedsChoiceFlag() {
        when(flowDefMapper.defaultByType(726)).thenReturn(def("""
                [{"kind":"approver","mode":"any","source":"members","userIds":["1"]}]
                """));
        assertThat(service.choiceScopeOf(726))
                .isEqualTo(new ApprovalSingleChoiceQueryService.ChoiceScope(false, null));

        when(flowDefMapper.defaultByType(727)).thenReturn(def("""
                [{"kind":"approver","mode":"any","source":"applicant_choice","choiceScopeKind":0}]
                """));
        assertThat(service.choiceScopeOf(727))
                .isEqualTo(new ApprovalSingleChoiceQueryService.ChoiceScope(true, null));
    }
}