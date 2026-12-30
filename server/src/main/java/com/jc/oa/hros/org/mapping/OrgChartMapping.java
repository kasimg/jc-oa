package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgChartNodeView;
import com.jc.oa.hros.org.dto.OrgChartPositionView;
import com.jc.oa.hros.org.dto.OrgChartStatInfoView;
import com.jc.oa.hros.org.entity.OrgAgencyEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 架构图读映射单源 (红线 E20: 纯函数 entity → view, 跨表数据参数化传入)。
 * 节点形状照 §7.10: 根 type=1 / 部门 type=2 / 管理机构 type=4;
 * 部门节点 isInUserManagement 恒 true (原站样例行恒真, 沙箱无字段级配置面, 不建列)。
 */
public final class OrgChartMapping {

    private OrgChartMapping() {
    }

    /** 公司根节点: count = 全部在职员工 (去重口径, 不按部门合计, 防负责人跨部门重复计数) */
    public static OrgChartNodeView root(String name, Long leaderId, String leaderName,
            String leaderJobTitle, Boolean showOrganization, int count,
            List<OrgChartNodeView> children) {
        return new OrgChartNodeView(OrgConstants.COMPANY_ROOT_ID, OaTexts.text(name),
                OrgConstants.CHART_TYPE_COMPANY, null, leaderId, OaTexts.text(leaderName),
                OaTexts.text(leaderJobTitle), count, null, null,
                Boolean.TRUE.equals(showOrganization), List.copyOf(children), null, null);
    }

    /**
     * 部门树递归: ownCounts 为直属在职 + 兼任负责人补计后的本节点人数;
     * fullCount = 本节点 + 全部下级 (原站 full_count 含子树, §7.10)。
     * positions 为部门 id → 岗位框集 (空集不省略, 前端画布靠它判断有无岗位框)。
     * visited 防脏环: 库里若已有环数据, 已进树节点不再展开。
     */
    public static List<OrgChartNodeView> departmentNodes(
            Map<Long, List<OrgDepartmentEntity>> byParent, Long parentId,
            Map<Long, String> leaderJobTitles, Map<Long, Integer> ownCounts,
            Map<Long, List<OrgChartPositionView>> positions, Set<Long> visited) {
        List<OrgDepartmentEntity> children = byParent.get(parentId);
        if (children == null) {
            return List.of();
        }
        List<OrgChartNodeView> nodes = new ArrayList<>(children.size());
        for (OrgDepartmentEntity department : children) {
            if (!visited.add(department.getId())) {
                continue;
            }
            List<OrgChartNodeView> sub = departmentNodes(byParent, department.getId(),
                    leaderJobTitles, ownCounts, positions, visited);
            int own = ownCounts.getOrDefault(department.getId(), 0);
            int full = own + sub.stream()
                    .mapToInt(node -> node.fullCount() == null ? 0 : node.fullCount()).sum();
            nodes.add(departmentNode(department, leaderJobTitles.get(department.getId()),
                    own, full, sub, positions.getOrDefault(department.getId(), List.of())));
        }
        return nodes;
    }

    /** 部门节点: 负责人姓名取部门快照列, 职务由员工当前岗位现拼 (参数传入) */
    public static OrgChartNodeView departmentNode(OrgDepartmentEntity department,
            String leaderJobTitle, int count, int fullCount, List<OrgChartNodeView> children,
            List<OrgChartPositionView> positions) {
        return new OrgChartNodeView(String.valueOf(department.getId()),
                OaTexts.text(department.getName()), OrgConstants.CHART_TYPE_DEPARTMENT,
                department.getParentId() == null ? null : String.valueOf(department.getParentId()),
                department.getLeaderEmpId(), OaTexts.text(department.getLeaderName()),
                OaTexts.text(leaderJobTitle), count, fullCount,
                Boolean.TRUE, null, children, null, positions);
    }

    /** 管理机构节点: list/deputy 恒空数组 (副职载荷本轮不可观测, 只保结构) */
    public static OrgChartNodeView agencyNode(OrgAgencyEntity agency) {
        return new OrgChartNodeView(String.valueOf(agency.getId()),
                OaTexts.text(agency.getName()), OrgConstants.CHART_TYPE_AGENCY, null,
                agency.getLeaderEmpId(), OaTexts.text(agency.getLeaderName()), null,
                null, null, null, null, List.of(), List.of(), null);
    }

    /** 统计卡视图 (三值口径由查询服务算好) */
    public static OrgChartStatInfoView statInfo(int count, int deptCount, int deptLevel) {
        return new OrgChartStatInfoView(count, deptCount, deptLevel);
    }
}
