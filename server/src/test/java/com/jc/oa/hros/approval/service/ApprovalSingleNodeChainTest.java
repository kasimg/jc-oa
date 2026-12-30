package com.jc.oa.hros.approval.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.approval.ApprovalProps;
import com.jc.oa.hros.approval.consult.ApprovalAttendancePropsQuery;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalDedupModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalEmptyNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.enums.ApprovalRouteKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalSignModeEnum;
import com.jc.oa.hros.approval.factory.ApprovalFactory;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import com.jc.oa.hros.approval.service.ApprovalChainService.ChainContext;
import com.jc.oa.hros.approval.service.support.ApprovalCtrlBindingGate;
import com.jc.oa.hros.approval.service.support.ApprovalCustomAttachGate;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser;
import com.jc.oa.hros.approval.util.ApprovalNodeParser;
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 单人节点物化测试 (任务计划-审批流程设计器 §3.1 P1~P6): 范围 1 人 = 固定他批 /
 * 范围多人 = 发起请求 singleUserIds 范围内贪心选定恰一人 (一人只配一节点) /
 * 未选 = APR-1138 / 单人节点不吃自选追加队列 / 存量三态 mode 行为不变。
 */
class ApprovalSingleNodeChainTest {

    private static final long FORM_ID = 900L;
    private static final String APPROVER = ApprovalRouteKindEnum.APPROVER.key();
    private static final String MEMBERS = ApprovalNodeSourceEnum.MEMBERS.key();
    private static final String SINGLE = ApprovalNodeModeEnum.SINGLE.key();
    private static final String SEQUENCE = ApprovalNodeModeEnum.SEQUENCE.key();

    private final ApprovalChainService service = new ApprovalChainService(
            new ApprovalFactory(mock(ApprovalCustomTypeWriteService.class),
                    mock(ApprovalCtrlBindingGate.class), mock(ApprovalCustomAttachGate.class),
                    new ApprovalProps(10, 10, 200)),
            mock(ApprovalStepMapper.class), mock(ApprovalQueryService.class),
            new ApprovalProps(10, 10, 200),
            mock(ApprovalAttendancePropsQuery.class),
            mock(ApprovalLeaveDurationQuery.class));

    private static ChainContext ctx() {
        return new ChainContext(9L, null, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(),
                ApprovalDedupModeEnum.KEEP_ALL.code(), ApprovalEmptyNodeModeEnum.REJECT.code(),
                List.of());
    }

    private static RouteNode node(String mode, List<Long> ids, boolean allowAppend) {
        return new RouteNode(APPROVER, mode, MEMBERS, ids, null, List.of(), List.of(), allowAppend);
    }

    private static List<Long> approvers(List<ApprovalStepEntity> steps) {
        return steps.stream().map(ApprovalStepEntity::getApproverUserId).toList();
    }

    @Test
    @DisplayName("P1 单人 + 范围 1 人: 固定由他批, 单行依次")
    void singleWithOneMemberFixed() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(SINGLE, List.of(1L), false)),
                List.of(), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L);
        assertThat(steps.get(0).getSignMode()).isEqualTo(ApprovalSignModeEnum.SEQUENCE.code());
        assertThat(steps.get(0).getNodeKind()).isEqualTo(ApprovalNodeKindEnum.APPROVER.code());
    }

    @Test
    @DisplayName("P2 单人 + 范围 3 人 + 选定范围内 1 人: 就他批")
    void singleWithChosenMember() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(SINGLE, List.of(1L, 2L, 3L), false)),
                List.of(), List.of(), List.of(2L), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(2L);
        assertThat(steps.get(0).getSeq()).isEqualTo(1);
    }

    @Test
    @DisplayName("P6 单人 + 范围多人 + 未选: APR-1138 拒")
    void singleWithoutChoiceRejected() {
        BizException e = assertThrows(BizException.class, () -> service.materialize(
                List.of(node(SINGLE, List.of(1L, 2L), false)),
                List.of(), List.of(), List.of(), ctx(), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1138");
        assertThat(e.getMessage()).contains(ApprovalNodeSourceEnum.MEMBERS.text());
    }

    @Test
    @DisplayName("单人 + 选定范围外的人: 忽略越界后按范围内剩余无效 → APR-1138")
    void singleChoiceOutOfScopeRejected() {
        BizException e = assertThrows(BizException.class, () -> service.materialize(
                List.of(node(SINGLE, List.of(1L, 2L), false)),
                List.of(), List.of(), List.of(99L), ctx(), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1138");
    }

    @Test
    @DisplayName("单人 + allowAppend 存量脏配置: 自选队列不入单人行 (单人恒一人)")
    void singleIgnoresAppendQueue() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(SINGLE, List.of(1L), true)),
                List.of(2L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L);
    }

    @Test
    @DisplayName("两个单人节点同一范围 + 选定 [2,3]: 按请求序一人一节点贪心配对")
    void twoSingleNodesDistinctAssignment() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(SINGLE, List.of(1L, 2L, 3L), false),
                        node(SINGLE, List.of(1L, 2L, 3L), false)),
                List.of(), List.of(), List.of(2L, 3L), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(2L, 3L);
        assertThat(steps.stream().map(ApprovalStepEntity::getSeq).toList())
                .containsExactly(1, 2);
    }

    @Test
    @DisplayName("存量 sequence 节点不受 singleUserIds 影响 (请求多带也照配置链)")
    void legacySequenceUnchanged() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(SEQUENCE, List.of(1L, 2L), false)),
                List.of(), List.of(), List.of(2L), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("解析: mode=single 合法; 抄送节点 mode=single 折依次 (无单人抄送)")
    void parserAcceptsSingle() {
        List<RouteNode> nodes = ApprovalNodeParser.parse(
                "[{\"kind\":\"approver\",\"mode\":\"single\",\"source\":\"members\",\"userIds\":[1]}]");
        assertThat(nodes.get(0).modeEnum()).isEqualTo(ApprovalNodeModeEnum.SINGLE);
        List<RouteNode> cc = ApprovalNodeParser.parse(
                "[{\"kind\":\"cc\",\"mode\":\"single\",\"source\":\"members\",\"userIds\":[1]}]");
        assertThat(cc.get(0).modeEnum()).isEqualTo(ApprovalNodeModeEnum.SEQUENCE);
    }

    @Test
    @DisplayName("流程图解析: 叶 mode=single 透传 (RouteNode 同形)")
    void flowTreeCarriesSingle() {
        var items = ApprovalFlowTreeParser.parse(
                "[{\"kind\":\"approver\",\"mode\":\"single\",\"source\":\"members\",\"userIds\":[1,2]}]");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).mode()).isEqualTo(SINGLE);
    }

    @Test
    @DisplayName("不变量: allowAppend 三态 mode 的既有追加语义不因单人枚举混入而变")
    void appendSemanticsUnchanged() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(ApprovalNodeModeEnum.ANY.key(), List.of(1L, 2L), true)),
                List.of(3L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L, 3L);
        assertThat(steps).allMatch(s -> s.getSignMode() == ApprovalSignModeEnum.ANY.code());
    }
}