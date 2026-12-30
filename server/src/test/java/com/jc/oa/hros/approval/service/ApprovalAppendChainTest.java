package com.jc.oa.hros.approval.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 自选追加物化纯函数测试 (任务计划-设计器选人与附件 §3.1 表 6~13 行 + §3.2 不变量):
 * sequence 链尾逐级 / any·all 同 seq 并入 / cc 并入抄送集合 / 纯自选节点 / 未选自选 = 配置成员 /
 * 同树审批 applicant_choice 与 allowAppend 互斥 (抄送侧分队列可共存) / applicant_choice 既有语义逐字节不变。
 * factory 用真实件 (step 只 new 行不含依赖); 其余依赖 mock, 不启容器。
 */
class ApprovalAppendChainTest {

    private static final long FORM_ID = 900L;
    private static final String APPROVER = ApprovalRouteKindEnum.APPROVER.key();
    private static final String CC = ApprovalRouteKindEnum.CC.key();
    private static final String MEMBERS = ApprovalNodeSourceEnum.MEMBERS.key();
    private static final String CHOICE = ApprovalNodeSourceEnum.APPLICANT_CHOICE.key();
    private static final String SEQUENCE = ApprovalNodeModeEnum.SEQUENCE.key();

    private final ApprovalQueryService queryService = mock(ApprovalQueryService.class);
    private final ApprovalChainService service = new ApprovalChainService(
            new ApprovalFactory(mock(ApprovalCustomTypeWriteService.class),
                    mock(ApprovalCtrlBindingGate.class), mock(ApprovalCustomAttachGate.class),
                    new ApprovalProps(10, 10, 200)),
            mock(ApprovalStepMapper.class), queryService,
            new ApprovalProps(10, 10, 200),
            mock(ApprovalAttendancePropsQuery.class),
            mock(ApprovalLeaveDurationQuery.class));

    private static ChainContext ctx() {
        return ctxWithChoice(List.of(), List.of());
    }

    /** 申请人自选范围派生集 (kind 2 标签 / kind 1 部门子树; 其余场景传空表) */
    private static ChainContext ctxWithChoice(List<Long> choiceTagUserIds, List<Long> choiceDeptUserIds) {
        return new ChainContext(9L, null, List.of(), List.of(), List.of(), List.of(),
                choiceTagUserIds, choiceDeptUserIds,
                ApprovalDedupModeEnum.KEEP_ALL.code(), ApprovalEmptyNodeModeEnum.REJECT.code(),
                List.of());
    }

    private static RouteNode node(String kind, String mode, String source, List<Long> ids,
            boolean allowAppend) {
        return new RouteNode(kind, mode, source, ids, null, List.of(), List.of(), allowAppend);
    }

    /** 申请人自选节点 + choiceScope 载荷 (kind = 0 不限 / 1 部门 / 2 标签 / 3 成员) */
    private static RouteNode choiceNode(Integer scopeKind, List<Long> scopeValues) {
        return new RouteNode(APPROVER, SEQUENCE, CHOICE, List.of(), null, List.of(), List.of(),
                false, null, List.of(), scopeKind, scopeValues);
    }

    private static List<Long> approvers(List<ApprovalStepEntity> steps) {
        return steps.stream().map(ApprovalStepEntity::getApproverUserId).toList();
    }

    private static List<Integer> seqs(List<ApprovalStepEntity> steps) {
        return steps.stream().map(ApprovalStepEntity::getSeq).toList();
    }

    @Test
    @DisplayName("#6 members=[1,2] + allowAppend, 自选 [3]: seq 1/2/3 依次链尾追加")
    void sequenceAppendsAtChainTail() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(APPROVER, SEQUENCE, MEMBERS, List.of(1L, 2L), true)),
                List.of(3L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L, 3L);
        assertThat(seqs(steps)).containsExactly(1, 2, 3);
        assertThat(steps).allMatch(s -> s.getSignMode() == ApprovalSignModeEnum.SEQUENCE.code()
                && s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code());
    }

    @Test
    @DisplayName("#7 mode=any + allowAppend, 自选 [3]: 同 seq 3 行 sign_mode=2")
    void anyMergesIntoOrSignSet() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(APPROVER, ApprovalNodeModeEnum.ANY.key(), MEMBERS,
                        List.of(1L, 2L), true)),
                List.of(3L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L, 3L);
        assertThat(seqs(steps)).containsExactly(1, 1, 1);
        assertThat(steps).allMatch(s -> s.getSignMode() == ApprovalSignModeEnum.ANY.code());
    }

    @Test
    @DisplayName("#8 mode=all + allowAppend, 自选 [3]: 同 seq 3 行 sign_mode=3")
    void allMergesIntoCounterSignSet() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(APPROVER, ApprovalNodeModeEnum.ALL.key(), MEMBERS,
                        List.of(1L, 2L), true)),
                List.of(3L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L, 3L);
        assertThat(seqs(steps)).containsExactly(1, 1, 1);
        assertThat(steps).allMatch(s -> s.getSignMode() == ApprovalSignModeEnum.ALL.code());
    }

    @Test
    @DisplayName("#9 抄送节点 members=[1] + allowAppend, 自选抄送 [2]: cc 集合 = {1,2}")
    void ccAppendsApplicantCcQueue() {
        List<RouteNode> nodes = List.of(node(CC, SEQUENCE, MEMBERS, List.of(1L), true));
        assertThat(service.ccUserIds(nodes, List.of(), List.of(2L), ctx())).containsExactly(1L, 2L);
        List<ApprovalStepEntity> steps = service.materialize(nodes, List.of(), List.of(2L),
                List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L);
        assertThat(steps).allMatch(s -> s.getNodeKind() == ApprovalNodeKindEnum.CC.code());
    }

    @Test
    @DisplayName("#14 applicant_choice 审批 + 抄送 allowAppend: 分队列可共存")
    void choiceApproverWithCcAppendAllowed() {
        List<RouteNode> nodes = List.of(
                node(APPROVER, SEQUENCE, CHOICE, List.of(), false),
                node(CC, SEQUENCE, MEMBERS, List.of(1L), true));
        List<ApprovalStepEntity> steps = service.materialize(nodes, List.of(2L), List.of(3L),
                List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(2L, 1L, 3L);
        assertThat(seqs(steps)).containsExactly(1, 2, 2);
        assertThat(service.ccUserIds(nodes, List.of(), List.of(3L), ctx()))
                .containsExactly(1L, 3L);
    }

    @Test
    @DisplayName("#10 members=[] + allowAppend, 自选 [5]: 纯自选节点合法, 成员 = {5}")
    void pureChoiceNodeAllowed() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(APPROVER, SEQUENCE, MEMBERS, List.of(), true)),
                List.of(5L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(5L);
        assertThat(seqs(steps)).containsExactly(1);
    }

    @Test
    @DisplayName("#11 members=[] + allowAppend, 自选空: 空节点兜底 APR-1079 (emptyNodeMode 默认拒)")
    void emptyPureChoiceNodeRejected() {
        BizException e = assertThrows(BizException.class, () -> service.materialize(
                List.of(node(APPROVER, SEQUENCE, MEMBERS, List.of(), true)),
                List.of(), List.of(), List.of(), ctx(), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1079");
    }

    @Test
    @DisplayName("#12 allowAppend 但未选自选人: 成员 = 配置成员 (追加是选填)")
    void appendIsOptional() {
        List<ApprovalStepEntity> steps = service.materialize(
                List.of(node(APPROVER, SEQUENCE, MEMBERS, List.of(1L, 2L), true)),
                List.of(), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L);
        assertThat(seqs(steps)).containsExactly(1, 2);
    }

    @Test
    @DisplayName("#13 同树 applicant_choice 与审批 allowAppend 共存: 物化前拒 (专句), ccUserIds 同规")
    void appendChoiceConflictRejected() {
        List<RouteNode> nodes = List.of(
                node(APPROVER, SEQUENCE, CHOICE, List.of(), false),
                node(APPROVER, SEQUENCE, MEMBERS, List.of(1L), true));
        BizException e = assertThrows(BizException.class,
                () -> service.materialize(nodes, List.of(2L), List.of(), List.of(), ctx(), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1079");
        assertThat(e.getMessage()).contains("不能共存");
        assertThrows(BizException.class, () -> service.ccUserIds(nodes, List.of(), List.of(), ctx()));
    }

    @Test
    @DisplayName("#15 同一节点 applicant_choice + allowAppend: 仍拒 (自身语义冲突)")
    void selfChoiceAppendRejected() {
        List<RouteNode> nodes = List.of(node(APPROVER, SEQUENCE, CHOICE, List.of(), true));
        BizException e = assertThrows(BizException.class,
                () -> service.materialize(nodes, List.of(2L), List.of(), List.of(), ctx(), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1079");
        assertThat(e.getMessage()).contains("不能共存");
    }

    @Test
    @DisplayName("不变量: 范围载荷不参与合并 —— 配置成员在前, 自选按序其后去重")
    void appendScopeDoesNotChangeMerge() {
        RouteNode scoped = new RouteNode(APPROVER, SEQUENCE, MEMBERS, List.of(1L), null,
                List.of(), List.of(), true, 3, List.of(99L), null, List.of());
        List<ApprovalStepEntity> steps = service.materialize(List.of(scoped),
                List.of(2L, 3L, 2L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(1L, 2L, 3L);
        assertThat(seqs(steps)).containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("不变量: applicant_choice 取全队列不变 (空队列 APR-1072); 审批节点不吃 cc 队列")
    void applicantChoiceAndQueuesUnchanged() {
        RouteNode choice = node(APPROVER, SEQUENCE, CHOICE, List.of(), false);
        List<ApprovalStepEntity> steps = service.materialize(List.of(choice),
                List.of(7L, 8L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(7L, 8L);
        assertThat(seqs(steps)).containsExactly(1, 2);

        BizException e = assertThrows(BizException.class,
                () -> service.materialize(List.of(choice), List.of(), List.of(), List.of(), ctx(), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1072");

        List<ApprovalStepEntity> appendOnly = service.materialize(
                List.of(node(APPROVER, SEQUENCE, MEMBERS, List.of(1L), true)),
                List.of(), List.of(2L), List.of(), ctx(), FORM_ID);
        assertThat(approvers(appendOnly)).containsExactly(1L);
    }

    @Test
    @DisplayName("D1 kind=3 成员范围: 队列 ⊆ 值集通过; 越界 APR-1149 按请求序点名")
    void choiceScopeMembersWithinAndOutOfScope() {
        RouteNode choice = choiceNode(3, List.of(7L, 8L));
        List<ApprovalStepEntity> steps = service.materialize(List.of(choice),
                List.of(8L, 7L), List.of(), List.of(), ctx(), FORM_ID);
        assertThat(approvers(steps)).containsExactly(8L, 7L);

        when(queryService.nicknameOf(3L)).thenReturn("审批王五");
        BizException e = assertThrows(BizException.class, () -> service.materialize(
                List.of(choice), List.of(8L, 3L), List.of(), List.of(), ctx(), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1149");
        assertThat(e.getMessage()).contains("审批王五").contains("不在「申请人自选」允许范围内");
    }

    @Test
    @DisplayName("D1 kind=1 部门范围: 队列 ∩ ctx.choiceDeptUserIds; 越界拒 APR-1149 (缺名折 id 串)")
    void choiceScopeDeptFilter() {
        RouteNode choice = choiceNode(1, List.of(5L));
        List<ApprovalStepEntity> steps = service.materialize(List.of(choice),
                List.of(7L, 7L), List.of(), List.of(),
                ctxWithChoice(List.of(), List.of(7L)), FORM_ID);
        assertThat(approvers(steps)).containsExactly(7L, 7L);

        BizException e = assertThrows(BizException.class, () -> service.materialize(
                List.of(choice), List.of(7L, 9L), List.of(), List.of(),
                ctxWithChoice(List.of(), List.of(7L)), FORM_ID));
        assertThat(e.getErrorCode().code()).isEqualTo("APR-1149");
        assertThat(e.getMessage()).contains("9").contains("不在「申请人自选」允许范围内");
    }

    @Test
    @DisplayName("D2 kind=0 显式不限: 全队列通过, 不改改前行为 (缺键同验)")
    void choiceScopeUnlimited() {
        List<ApprovalStepEntity> explicit = service.materialize(
                List.of(choiceNode(0, List.of())), List.of(7L, 8L), List.of(), List.of(),
                ctxWithChoice(List.of(), List.of()), FORM_ID);
        assertThat(approvers(explicit)).containsExactly(7L, 8L);
    }
}
