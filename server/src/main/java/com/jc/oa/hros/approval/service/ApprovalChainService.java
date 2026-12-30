package com.jc.oa.hros.approval.service;

import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.ApprovalProps;
import com.jc.oa.hros.approval.consult.ApprovalAttendancePropsQuery;
import com.jc.oa.hros.approval.consult.ApprovalLeaveDurationQuery;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalActionEnum;
import com.jc.oa.hros.approval.enums.ApprovalEmptyNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalRouteKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.enums.ApprovalSignModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.factory.ApprovalFactory;
import com.jc.oa.hros.approval.mapper.ApprovalStepMapper;
import com.jc.oa.hros.approval.service.support.ApprovalChainSupport;
import com.jc.oa.hros.approval.util.ApprovalDurationUtils;
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.hros.approval.enums.ApprovalNodeModeEnum;
import java.math.BigDecimal;
import java.util.function.Function;
/**
 * 节点链物化服务 (V145): 路由节点链 → step 行列表 (new + set 收口 Factory 造行, 本类只管
 * 「谁在哪一 seq」的编排)。口径:
 * ① approver+sequence = 成员依次每人一行 seq 递增 (旧行为兼容);
 * ② approver+any/all = 同 seq 多行 sign_mode=2/3 (或签任一人过 / 会签全员过);
 * ③ cc 节点 = 物化为 kind=2 留痕行 (不参与动作, 推进时跨过并通知);
 * ④ applicant_choice 节点取请求自选链全队列 (空则拒), allowAppend 节点 = 配置成员 ∪ 自选队列;
 * ⑤ 派生类来源解析为空按路由 empty_node_mode 兜底 (V158): 1 拒发起 (走错人比发不出去更糟) / 2 跳过;
 * ⑥ 审批人去重 (V158 dedup_mode): 1 全部保留 / 2 自动通过重复 (置同意带随签留痕) / 3 自动跳过重复。
 * 全链至少一个审批节点 (纯抄送链拒); seq 上限 10 节点 (沿用链上限)。
 */
@Service
@RequiredArgsConstructor
public class ApprovalChainService {
    /** 节点链上限 (seq 1..10, 对齐 V104 CHECK; 建链与自选追加共用) */
    public static final int MAX_SEQ = 10;

    /** 物化上下文 (V158: 选人派生集 + 链级两配置; 均为 sys_user id 域, Resolver 产物直传;
     *  deptSubtreeUserIds = 部门含下级选人集; choiceTag/DeptUserIds = 申请人自选范围 (kind 2/1)
     *  选人集, 独立于同树 TAG/DEPT_SUBTREE 节点 —— 并入会让后者白捡自选范围的人; route 侧三集恒空表) */
    public record ChainContext(Long applicantUserId, Long deptLeaderUserId, List<Long> leaderUserChain,
            List<Long> tagUserIds, List<Long> deptTagUserIds, List<Long> deptSubtreeUserIds,
            List<Long> choiceTagUserIds, List<Long> choiceDeptUserIds, int dedupMode, int emptyNodeMode,
            List<Long> roleUserIds) {
    }

    private final ApprovalFactory factory;
    private final ApprovalStepMapper stepMapper;
    private final ApprovalQueryService queryService;
    private final ApprovalProps approvalProps;
    private final ApprovalAttendancePropsQuery attendancePropsQuery;
    private final ApprovalLeaveDurationQuery leaveDurationQuery;

    /**
     * 物化: 节点链 + 自选链 + 负责人 → step 行 (seq 递增; 返回空 = 无审批节点, 调用方拒)。
     * choiceIds = 请求 approverUserIds 队列 (applicant_choice 与审批侧 allowAppend 吃, 原语义不变);
     * ccIds = 抄送队列 (仅抄送节点 allowAppend 吃); singleUserIds = 单人节点发起选定 (见 singleChoice)。
     */
    public List<ApprovalStepEntity> materialize(List<RouteNode> nodes, List<Long> choiceIds,
            List<Long> ccIds, List<Long> singleUserIds, ChainContext ctx, Long formId) {
        ApprovalChainSupport.requireNoAppendChoiceConflict(nodes);
        List<Long> choiceQueue = new ArrayList<>(choiceIds);
        List<Long> ccQueue = new ArrayList<>(ccIds);
        List<Long> singleQueue = singleUserIds == null ? new ArrayList<>() : new ArrayList<>(singleUserIds);
        List<ApprovalStepEntity> steps = new ArrayList<>();
        int seq = 0;
        for (RouteNode node : nodes) {
            List<Long> queue = ApprovalChainSupport.queueFor(node, choiceQueue, ccQueue);
            List<Long> members = ApprovalChainSupport.singleChoice(node, membersOf(node, queue, ctx), singleQueue);
            seq = emitNode(steps, node, seq, members, ctx, formId);
        }
        return steps;
    }

    /** 单节点落行 (空成员按 kind 兜底/跳过; 抄送恒同档 sequence; 审批依次逐级, 或签/会签同档多行) */
    private int emitNode(List<ApprovalStepEntity> steps, RouteNode node, int seq,
            List<Long> members, ChainContext ctx, Long formId) {
        if (members.isEmpty()) {
            if (node.kindEnum() == ApprovalRouteKindEnum.APPROVER) {
                requireMembersOrSkip(node, ctx);
            }
            return seq;
        }
        boolean cc = node.kindEnum() == ApprovalRouteKindEnum.CC;
        if (cc || node.modeEnum() != ApprovalNodeModeEnum.SEQUENCE) {
            int at = advance(seq);
            int signMode = cc ? ApprovalSignModeEnum.SEQUENCE.code() : node.modeEnum().signModeCode();
            int kind = (cc ? ApprovalNodeKindEnum.CC : ApprovalNodeKindEnum.APPROVER).code();
            for (Long member : members) {
                steps.add(factory.step(formId, at, member, signMode, kind));
            }
            return at;
        }
        for (Long member : members) {
            seq = advance(seq);
            steps.add(factory.step(formId, seq, member,
                    ApprovalSignModeEnum.SEQUENCE.code(), ApprovalNodeKindEnum.APPROVER.code()));
        }
        return seq;
    }

    /** 节点成员解析 (六来源; applicant_choice 按 choiceScope 收窄, 空队列拒 APR-1072 / 越界拒 APR-1149; allowAppend 追加队列) */
    private List<Long> membersOf(RouteNode node, List<Long> queue, ChainContext ctx) {
        ApprovalNodeSourceEnum source = node.sourceEnum();
        List<Long> members = switch (source) {
            case MEMBERS -> node.userIds();
            case DEPT_LEADER -> ctx.deptLeaderUserId() == null
                    ? List.of()
                    : List.of(ctx.deptLeaderUserId());
            case DEPT_LEADER_CHAIN -> node.level() == null
                    ? List.of()
                    : ctx.leaderUserChain().stream()
                            .limit(node.level())
                            .toList();
            case TAG -> ctx.tagUserIds() == null ? List.of() : ctx.tagUserIds();
            case ROLE -> ctx.roleUserIds() == null ? List.of() : ctx.roleUserIds();
            case DEPT_TAG -> ctx.deptTagUserIds() == null ? List.of() : ctx.deptTagUserIds();
            case DEPT_SUBTREE -> ctx.deptSubtreeUserIds() == null ? List.of() : ctx.deptSubtreeUserIds();
            case APPLICANT_SELF -> ctx.applicantUserId() == null
                    ? List.of()
                    : List.of(ctx.applicantUserId());
            case APPLICANT_CHOICE -> {
                if (queue.isEmpty()) {
                    throw ApprovalErrorCode.CHOICE_CHAIN_REQUIRED.of();
                }
                yield ApprovalChainSupport.choiceScoped(node, queue, ctx, queryService::nicknameOf);
            }
        };
        return node.allowAppend() && source != ApprovalNodeSourceEnum.APPLICANT_CHOICE
                && node.modeEnum() != ApprovalNodeModeEnum.SINGLE
                ? ApprovalChainSupport.appendQueue(members, queue)
                : members;
    }

    /** 审批节点空集兜底 (empty_node_mode: 1 拒 APR-1079 带 %s / 2 跳过; 抄送行恒跳过) */
    private void requireMembersOrSkip(RouteNode node, ChainContext ctx) {
        if (ctx.emptyNodeMode() == ApprovalEmptyNodeModeEnum.SKIP_EMPTY.code()) {
            return;
        }
        throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(
                String.format(ApprovalConstants.TEXT_EMPTY_NODE_REJECT, node.source()));
    }

    /** seq 递进 (超上限 APR-1073 族语义: 链过长) */
    private int advance(int seq) {
        if (seq >= MAX_SEQ) {
            throw ApprovalErrorCode.CHOICE_CHAIN_TOO_LONG.of(MAX_SEQ);
        }
        return seq + 1;
    }

    /** 抄送成员归集 (链内 cc 节点并集, 保序去重; allowAppend 节点成员 = 配置 ∪ 自选抄送队列,
     *  其余 cc 节点沿原语义吃审批链队列) */
    public List<Long> ccUserIds(List<RouteNode> nodes, List<Long> choiceIds, List<Long> ccQueue,
            ChainContext ctx) {
        ApprovalChainSupport.requireNoAppendChoiceConflict(nodes);
        Set<Long> seen = new HashSet<>();
        List<Long> cc = new ArrayList<>();
        for (RouteNode node : nodes) {
            if (node.kindEnum() != ApprovalRouteKindEnum.CC) {
                continue;
            }
            List<Long> queue = ApprovalChainSupport.queueFor(node,
                    new ArrayList<>(choiceIds), new ArrayList<>(ccQueue));
            for (Long member : membersOf(node, queue, ctx)) {
                if (seen.add(member)) {
                    cc.add(member);
                }
            }
        }
        return cc;
    }

    // ==== 发起侧: 建链三分已收编 ApprovalChainBuildService (V163), 本类只留物化单源 ====

    /**
     * 时长折算 (补卡/调班 null; 折算失败 APR-1083 —— 值会进路由条件, 失败不能静默)。
     * 带 ext.hours (小时假 / 带时刻加班) 直取小时, 不走天数折算; 跨度上限外置
     * ApprovalAttendanceRuleValidator (红线 I24, 2026-11-05 小时制刀)。
     * 刀B B1 (2026-11-06): 请假统一考勤精算口径 —— 考勤日历逐出勤日 × 当日班次实际段
     * (半天档按上/下午实值), 休息日/节假日折 0; 折算 0 由规则闸 APR-1126 拦。
     * 其余折时长型 (出差/加班/销假) 仍走自然日 × 班次工时 (公差口径刀② 处理)。
     */
    public BigDecimal resolveDuration(ApprovalFormEntity form, Long applicant) {
        if (!ApprovalDurationUtils.durationApplies(form.getFormType())) {
            return null;
        }
        BigDecimal extHours = ApprovalDurationUtils.hoursFromExt(form.getExt());
        if (extHours != null) {
            return extHours;
        }
        BigDecimal hours = ApprovalTypeEnum.ofCode(form.getFormType()) == ApprovalTypeEnum.LEAVE
                ? leaveHoursOf(form, applicant)
                : ApprovalDurationUtils.hours(form.getFormType(),
                        form.getStartDate(), form.getEndDate(), form.getStartSlot(), form.getEndSlot(),
                        queryService.shiftHoursOf(applicant), attendancePropsQuery.hoursPerDay(),
                        approvalProps.maxDurationDays());
        if (hours == null) {
            throw ApprovalErrorCode.DURATION_INVALID.of(ApprovalConstants.TEXT_DURATION_RANGE);
        }
        return hours;
    }

    /** 请假精算小时 (跨度越上限 null, 调用方折 APR-1083; 先判跨度防超长区间逐日查库) */
    private BigDecimal leaveHoursOf(ApprovalFormEntity form, Long applicant) {
        BigDecimal span = ApprovalDurationUtils.spanDays(form.getStartDate(), form.getEndDate());
        if (span == null || span.signum() <= 0 || span.intValue() > approvalProps.maxDurationDays()) {
            return null;
        }
        return leaveDurationQuery.spanOf(applicant, form.getStartDate(), form.getEndDate(),
                form.getStartSlot(), form.getEndSlot()).hours();
    }

    /** 该单是否有任一审批节点已动作 (撤销闸; 抄送留痕行不算) */
    @Transactional(readOnly = true)
    public boolean hasAnyAction(Long formId) {
        return stepMapper.selectCount(Wrappers.<ApprovalStepEntity>lambdaQuery()
                .eq(ApprovalStepEntity::getFormId, formId)
                .eq(ApprovalStepEntity::getNodeKind, ApprovalNodeKindEnum.APPROVER.code())
                .isNotNull(ApprovalStepEntity::getAction)) > 0;
    }

    /** 或签随签: 同 seq 其余未处理审批行置 2 带随签留痕 (不吞痕迹 —— 已处理列表可见) */
    public void followSign(List<ApprovalStepEntity> chain, ApprovalStepEntity acted,
            Function<Long, String> nicknameOf) {
        String mark = String.format(ApprovalConstants.TEXT_FOLLOW_SIGN,
                nicknameOf.apply(acted.getApproverUserId()));
        for (ApprovalStepEntity s : chain) {
            if (s.getSeq().equals(acted.getSeq()) && s.getAction() == null
                    && !s.getId().equals(acted.getId())
                    && s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code()) {
                s.setAction(ApprovalActionEnum.AGREE.code());
                s.setComment(mark);
            }
        }
    }

    /** 节点完成判定: 依次/或签 = 有任一同意即过; 会签 = 同 seq 全员同意 */
    public boolean nodeComplete(List<ApprovalStepEntity> chain, Integer seq, int signMode) {
        List<ApprovalStepEntity> at = chain.stream()
                .filter(s -> s.getSeq().equals(seq)
                        && s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code())
                .toList();
        if (signMode == ApprovalSignModeEnum.ALL.code()) {
            return at.stream().allMatch(s -> s.getAction() != null
                    && s.getAction() == ApprovalActionEnum.AGREE.code());
        }
        return at.stream().anyMatch(s -> s.getAction() != null
                && s.getAction() == ApprovalActionEnum.AGREE.code());
    }

    /**
     * 下一待办审批节点 seq (跳过抄送行; 无 = null 终局)。只认还有未处理行的节点:
     * dedup=2 自动通过行物化即带 action, 不过滤会让指针停在自动通过行上,
     * 而 requireCurrentApprover 只认未处理行 —— 无人能批, 永久死单 (2026-10-30 实测)。
     */
    public Integer nextApproverSeq(List<ApprovalStepEntity> chain, Integer afterSeq) {
        return chain.stream()
                .filter(s -> s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code())
                .filter(s -> s.getAction() == null)
                .map(ApprovalStepEntity::getSeq)
                .filter(seq -> seq > afterSeq)
                .min(Integer::compareTo)
                .orElse(null);
    }

    /** 两审批节点之间的抄送成员 (cc 留痕行跨过时通知; 去重保序) */
    public List<Long> ccIdsBetween(List<ApprovalStepEntity> chain, Integer fromSeq,
            Integer toSeq) {
        int upper = toSeq == null ? Integer.MAX_VALUE : toSeq;
        return chain.stream()
                .filter(s -> s.getNodeKind() == ApprovalNodeKindEnum.CC.code())
                .filter(s -> s.getSeq() > fromSeq && s.getSeq() < upper)
                .map(ApprovalStepEntity::getApproverUserId)
                .distinct()
                .toList();
    }

    /** 指定 seq 的审批人 id 集 (去重保序; 通知/指针双写共用) */
    public List<Long> approverIdsAt(List<ApprovalStepEntity> chain, Integer seq) {
        return chain.stream()
                .filter(s -> s.getSeq().equals(seq)
                        && s.getNodeKind() == ApprovalNodeKindEnum.APPROVER.code())
                .map(ApprovalStepEntity::getApproverUserId)
                .distinct()
                .toList();
    }
}
