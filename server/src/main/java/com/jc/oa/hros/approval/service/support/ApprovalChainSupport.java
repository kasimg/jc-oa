package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalActionEnum;
import com.jc.oa.hros.approval.enums.ApprovalDedupModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalEmptyNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.enums.ApprovalRouteKindEnum;
import com.jc.oa.hros.approval.service.ApprovalChainService.ChainContext;
import com.jc.oa.hros.approval.service.ApprovalRouteResolveService;
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * 节点链审批人去重纯函数 (V158; 从 ApprovalChainService 拆出控文件长, 纯静态住 support/)。
 * 只对审批行消费, 抄送行原样保留。
 */
public final class ApprovalChainSupport {

    private ApprovalChainSupport() {
    }

    /**
     * 自选追加互斥闸 (审批节点 allowAppend vs 申请人自选): 审批侧两语义共吃审批选人队列,
     * 同树共存不可解释; 抄送 allowAppend 吃独立 cc 队列, 与申请人自选审批可共存 (公出默认分支)。
     * 同一节点自身 applicant_choice + allowAppend 仍按原判拒。
     */
    public static void requireNoAppendChoiceConflict(List<RouteNode> nodes) {
        boolean choice = nodes.stream()
                .anyMatch(n -> n.sourceEnum() == ApprovalNodeSourceEnum.APPLICANT_CHOICE);
        if (!choice) {
            return;
        }
        boolean approverAppend = nodes.stream().anyMatch(n -> n.allowAppend()
                && n.kindEnum() == ApprovalRouteKindEnum.APPROVER);
        boolean selfChoiceAppend = nodes.stream().anyMatch(n -> n.allowAppend()
                && n.sourceEnum() == ApprovalNodeSourceEnum.APPLICANT_CHOICE);
        if (!approverAppend && !selfChoiceAppend) {
            return;
        }
        throw ApprovalErrorCode.ROUTE_NODES_INVALID.of(ApprovalConstants.TEXT_APPEND_CHOICE_CONFLICT);
    }

    /** 自选追加合并: 配置成员在前, 队列成员按序其后, 保序去重 (追加是选填, 队列空即原成员) */
    public static List<Long> appendQueue(List<Long> members, List<Long> queue) {
        List<Long> merged = new ArrayList<>(members);
        Set<Long> seen = new HashSet<>(members);
        for (Long id : queue) {
            if (seen.add(id)) {
                merged.add(id);
            }
        }
        return merged;
    }

    /** 节点吃哪条队列: 只有「抄送 + allowAppend」吃自选抄送队列; 其余 (含抄送 applicant_choice)
     *  沿原语义吃审批链队列 */
    public static List<Long> queueFor(RouteNode node, List<Long> choiceQueue, List<Long> ccQueue) {
        return node.kindEnum() == ApprovalRouteKindEnum.CC && node.allowAppend()
                ? ccQueue : choiceQueue;
    }

    /**
     * 申请人自选范围收窄 (切片 D): kind null/0 = 不限 (原队列); 1 部门含下级 = 队列 ∩
     * choiceDeptUserIds; 2 标签 = 队列 ∩ choiceTagUserIds; 3 指定成员 = 队列 ⊆ 节点值集。
     * 越界显式拒 APR-1149 并按请求队列序点名 (空名折 id 串, 照自选追加范围闸形态)。
     */
    public static List<Long> choiceScoped(RouteNode node, List<Long> queue, ChainContext ctx,
            Function<Long, String> nicknameOf) {
        Integer kind = node.choiceScopeKind();
        if (kind == null || kind == 0) {
            return List.copyOf(queue);
        }
        requireInScope(queue, allowedOf(node, ctx, kind), nicknameOf);
        return List.copyOf(queue);
    }

    /** 允许集: 1 部门含下级 / 2 标签取上下文展开集, 3 指定成员取节点值集 */
    private static Set<Long> allowedOf(RouteNode node, ChainContext ctx, int kind) {
        return new HashSet<>(switch (kind) {
            case 1 -> ctx.choiceDeptUserIds() == null ? List.of() : ctx.choiceDeptUserIds();
            case 2 -> ctx.choiceTagUserIds() == null ? List.of() : ctx.choiceTagUserIds();
            default -> node.choiceScopeValues();
        });
    }

    /** 越界点名拒 APR-1149 (空名折 id 串) */
    private static void requireInScope(List<Long> queue, Set<Long> allowed,
            Function<Long, String> nicknameOf) {
        Set<String> outOfScope = new LinkedHashSet<>();
        for (Long id : queue) {
            if (!allowed.contains(id)) {
                String name = nicknameOf.apply(id);
                outOfScope.add(OaTexts.hasText(name) ? name : String.valueOf(id));
            }
        }
        if (!outOfScope.isEmpty()) {
            throw ApprovalErrorCode.CHOICE_OUT_OF_SCOPE.of(
                    String.join(ApprovalConstants.TEXT_NAME_LIST_SEP, outOfScope));
        }
    }

    /**
     * 单人节点收窄 (刀①): 范围解析 1 人 = 就是他批; 多人 = 从请求 singleUserIds 取第一个落在
     * 该节点范围内的 id 并从队列移除 (一人只配一个单人节点, 同人两节点视为未选), 无则
     * APR-1138。单人节点配置层不写 allowAppend, 队列成员不入本节点 (调用方已剔)。
     */
    public static List<Long> singleChoice(RouteNode node, List<Long> members,
            List<Long> remaining) {
        if (node.modeEnum() != ApprovalNodeModeEnum.SINGLE || members.size() <= 1) {
            return members;
        }
        for (int i = 0; i < remaining.size(); i++) {
            if (members.contains(remaining.get(i))) {
                return List.of(remaining.remove(i));
            }
        }
        throw ApprovalErrorCode.SINGLE_CHOICE_REQUIRED.of(node.sourceEnum().text());
    }

    /**
     * 审批人去重 (dedup_mode): 2 自动通过重复 = 同一审批人第二次起未处理行置同意带
     * 「审批人去重自动通过」留痕; 3 自动跳过重复 = 同一审批人第二次起的行直接剔除
     * (seq 断档由 nextApproverSeq 兜); 1 全部保留原链返回。
     */
    public static List<ApprovalStepEntity> dedupe(List<ApprovalStepEntity> chain, ChainContext ctx) {
        if (ctx.dedupMode() == ApprovalDedupModeEnum.KEEP_ALL.code()) {
            return chain;
        }
        Set<Long> seen = new HashSet<>();
        List<ApprovalStepEntity> kept = new ArrayList<>();
        for (ApprovalStepEntity step : chain) {
            if (step.getNodeKind() != ApprovalNodeKindEnum.APPROVER.code()) {
                kept.add(step);
                continue;
            }
            if (seen.add(step.getApproverUserId())) {
                kept.add(step);
                continue;
            }
            if (ctx.dedupMode() == ApprovalDedupModeEnum.AUTO_PASS.code()) {
                step.setAction(ApprovalActionEnum.AGREE.code());
                step.setComment(ApprovalConstants.TEXT_DEDUP_AUTO_PASS);
                step.setActedAt(OaTime.now());
                kept.add(step);
            }
        }
        return kept;
    }

    /** Resolver 产物 → 物化上下文 (链级两配置吃路由列, 缺列折默认码; dept_subtree 仅流程定义来源, route 侧恒空表) */
    public static ChainContext resolvedContext(ApprovalRouteResolveService.Resolved resolved) {
        if (resolved == null) {
            return new ChainContext(null, null, List.of(), List.of(), List.of(), List.of(),
                    List.of(), List.of(),
                    ApprovalDedupModeEnum.KEEP_ALL.code(),
                    ApprovalEmptyNodeModeEnum.REJECT.code(),
                    List.of());
        }
        return new ChainContext(resolved.applicantUserId(), resolved.deptLeaderUserId(),
                resolved.leaderUserChain(), resolved.tagUserIds(), resolved.deptTagUserIds(),
                List.of(), List.of(), List.of(),
                resolved.route().getDedupMode() == null
                        ? ApprovalDedupModeEnum.KEEP_ALL.code()
                        : resolved.route().getDedupMode(),
                resolved.route().getEmptyNodeMode() == null
                        ? ApprovalEmptyNodeModeEnum.REJECT.code()
                        : resolved.route().getEmptyNodeMode(),
                resolved.roleUserIds());
    }
}
