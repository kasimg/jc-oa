package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalRouteEntity;
import com.jc.oa.hros.approval.mapper.ApprovalOrgRefMapper;
import com.jc.oa.hros.approval.util.ApprovalDurationUtils;
import com.jc.oa.hros.approval.enums.ApprovalNodeSourceEnum;
import com.jc.oa.hros.approval.util.ApprovalNodeParser;
import com.jc.oa.hros.approval.util.ApprovalNodeParser.RouteNode;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 路由解析器 (V145): apply 时按 (部门 ∩ 时长算子 ∩ 假种) 依优先级匹配启用规则,
 * 未命中走默认分支; 返回命中规则与解析好的节点链 + 申请人部门/负责人派生值。
 * 无任何规则 (含默认) = null, 调用方回退「申请人自选链」旧行为。
 */
@Service
@RequiredArgsConstructor
public class ApprovalRouteResolveService {

    /** 解析产物: 命中规则 + 节点链 + 选人派生上下文 (均为 sys_user id 域; 各来源消费) */
    public record Resolved(ApprovalRouteEntity route, List<RouteNode> nodes, Long deptLeaderUserId,
            List<Long> leaderUserChain, List<Long> tagUserIds, List<Long> deptTagUserIds,
            Long applicantUserId, List<Long> roleUserIds) {
    }

    private final ApprovalRouteQueryService routeQueryService;
    private final ApprovalOrgRefMapper orgRefMapper;

    /**
     * 匹配路由: enabled 规则 priority 升序逐条试条件 (AND 组合, 空条件 = 不限);
     * 全未命中 → is_default 规则; 无默认 = null。申请人部门/负责人在此一并派生
     * (单查两次维表, 缺失折 null —— 负责人缺失由 ChainService 决定报错或跳过)。
     */
    @Transactional(readOnly = true)
    public Resolved resolve(Integer formType, Long applicantUserId, BigDecimal durationHours,
            Integer leaveType, BigDecimal amount) {
        ApprovalOrgRefMapper.EmployeeDeptRow dept = orgRefMapper.deptOfApplicant(applicantUserId);
        List<ApprovalRouteEntity> routes = routeQueryService.enabledRoutes(formType);
        ApprovalRouteEntity hit = null;
        for (ApprovalRouteEntity route : routes) {
            if (Boolean.TRUE.equals(route.getIsDefault())) {
                continue;
            }
            if (matches(route, dept == null ? null : dept.departmentId(), durationHours,
                    leaveType, amount)) {
                hit = route;
                break;
            }
        }
        if (hit == null) {
            hit = routes.stream()
                    .filter(r -> Boolean.TRUE.equals(r.getIsDefault()))
                    .findFirst().orElse(null);
        }
        if (hit == null) {
            return null;
        }
        Long departmentId = dept == null ? null : dept.departmentId();
        Long leader = leaderOf(departmentId);
        return new Resolved(hit, ApprovalNodeParser.parse(hit.getNodes()), leader,
                leaderUserChainOf(hit, departmentId), tagUserIdsOf(hit),
                deptTagUserIdsOf(hit), applicantUserId, roleUserIdsOf(hit));
    }

    /** 连续多级负责人链 (仅链上有 dept_leader_chain 节点才查; 级数取节点最大 level) */
    private List<Long> leaderUserChainOf(ApprovalRouteEntity route, Long departmentId) {
        if (departmentId == null) {
            return List.of();
        }
        int maxLevel = ApprovalNodeParser.parse(route.getNodes()).stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.DEPT_LEADER_CHAIN)
                .mapToInt(n -> n.level() == null ? 1 : n.level())
                .max().orElse(0);
        return maxLevel == 0 ? List.of() : orgRefMapper.leaderChain(departmentId, maxLevel);
    }

    /** 标签选人集 (仅链上有 tag 节点才查; 全链节点标签并集一次投影, 空折空列表) */
    private List<Long> tagUserIdsOf(ApprovalRouteEntity route) {
        List<Long> tagIds = ApprovalNodeParser.parse(route.getNodes()).stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.TAG)
                .flatMap(n -> n.tagIds().stream())
                .distinct()
                .toList();
        if (tagIds.isEmpty()) {
            return List.of();
        }
        return orgRefMapper.userIdsByLabelCsv(tagIds.stream()
                .map(String::valueOf)
                .collect(Collectors.joining(
                        ApprovalConstants.NUM_CSV_SEP)));
    }

    /** 部门 × 标签交集选人集 (V163 source=dept_tag; 仅链上有该来源节点才查, 空折空列表) */
    private List<Long> deptTagUserIdsOf(ApprovalRouteEntity route) {
        List<RouteNode> nodes = ApprovalNodeParser.parse(route.getNodes());
        if (nodes.stream().noneMatch(n -> n.sourceEnum() == ApprovalNodeSourceEnum.DEPT_TAG)) {
            return List.of();
        }
        String deptCsv = nodes.stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.DEPT_TAG)
                .flatMap(n -> n.deptIds().stream())
                .distinct()
                .map(String::valueOf)
                .collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP));
        String tagCsv = nodes.stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.DEPT_TAG)
                .flatMap(n -> n.tagIds().stream())
                .distinct()
                .map(String::valueOf)
                .collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP));
        return orgRefMapper.userIdsByDeptsAndTags(deptCsv, tagCsv);
    }

    /** 指定角色选人集 (V327 source=role: 仅链上有该来源节点才查, 空折空列表) */
    private List<Long> roleUserIdsOf(ApprovalRouteEntity route) {
        List<String> keys = ApprovalNodeParser.parse(route.getNodes()).stream()
                .filter(n -> n.sourceEnum() == ApprovalNodeSourceEnum.ROLE)
                .flatMap(n -> n.roleKeys().stream())
                .distinct()
                .toList();
        return keys.isEmpty() ? List.of() : orgRefMapper.userIdsByRoleKeysCsv(
                keys.stream().collect(Collectors.joining(ApprovalConstants.NUM_CSV_SEP)));
    }

    /** 申请人部门负责人 (RefMapper 已翻成 sys_user id; 未配置/桥缺失折 null) */
    private Long leaderOf(Long departmentId) {
        if (departmentId == null) {
            return null;
        }
        ApprovalOrgRefMapper.DepartmentRow row = orgRefMapper.leaderOf(departmentId);
        return row == null ? null : row.leaderUserId();
    }

    /** 条件 AND 匹配: 部门 (空 = 不限) ∩ 时长算子 ∩ 假种 (空 = 不限) ∩ 金额算子 (空 = 不限) */
    private boolean matches(ApprovalRouteEntity route, Long departmentId,
            BigDecimal durationHours, Integer leaveType, BigDecimal amount) {
        List<Long> deptIds = OaJsonb.readStrList(route.getDeptIds()).stream()
                .map(s -> OaTexts.longOr(s, null))
                .filter(Objects::nonNull)
                .toList();
        if (!deptIds.isEmpty() && (departmentId == null || !deptIds.contains(departmentId))) {
            return false;
        }
        if (!ApprovalDurationUtils.matches(route.getDurationOp(), route.getDurationHours(),
                route.getDurationHours2(), durationHours)) {
            return false;
        }
        List<Integer> leaveTypes = OaJsonb.readStrList(route.getLeaveTypes()).stream()
                .map(s -> OaTexts.intOr(s, null))
                .filter(Objects::nonNull)
                .toList();
        if (!leaveTypes.isEmpty() && (leaveType == null || !leaveTypes.contains(leaveType))) {
            return false;
        }
        if (!ApprovalDurationUtils.matches(route.getAmountOp(), route.getAmount(),
                route.getAmount2(), amount)) {
            return false;
        }
        return true;
    }
}
