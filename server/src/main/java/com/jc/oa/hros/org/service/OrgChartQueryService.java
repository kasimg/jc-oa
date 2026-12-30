package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgChartNodeView;
import com.jc.oa.hros.org.dto.OrgChartPositionView;
import com.jc.oa.hros.org.dto.OrgChartStatInfoView;
import com.jc.oa.hros.org.entity.OrgAgencyEntity;
import com.jc.oa.hros.org.entity.OrgCompanyEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.entity.OrgPositionRelationEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.enums.OrgPositionStatusEnum;
import com.jc.oa.hros.org.mapper.OrgAgencyMapper;
import com.jc.oa.hros.org.mapper.OrgCompanyMapper;
import com.jc.oa.hros.org.mapper.OrgEmployeeRefMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.mapper.OrgPositionRelationMapper;
import com.jc.oa.hros.org.mapping.OrgChartMapping;
import com.jc.oa.hros.org.mapping.OrgMapping;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 架构图读服务: detail (公司根 + 部门递归 + 管理机构) 与 stat-info 统计卡。
 *
 * <p>人数口径照 §7.10: 部门 count = 直属在职员工 (work_status 1/2/3) 再补计「负责人即使
 * 归属在其它部门」的 1 人 (负责人已在该部门直属在职集合内则不重复加); fullCount = 本节点
 * 含全部下级。根 count = 全部在职员工去重数 (不按部门合计, 防负责人跨部门重复)。</p>
 *
 * <p>stat-info: deptCount 含公司根节点 (原站「2 部门时 = 3」), 仅在存在部门行时计根
 * (空树回 0, 照 §7.10 还原后样本); 根下组织类型非「部门」的节点 (如公司类型) 不占部门数。
 * deptLevel = 部门最大层级, 公司根不占层。</p>
 *
 * <p>岗位内嵌: 部门节点带 positions (启用岗位, 建档序), 同部门汇报关系折成 parentId 供
 * 画布串联上下级; 跨部门汇报边与未挂部门岗位不上图。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgChartQueryService {

    private final OrgCompanyMapper companyMapper;
    private final OrgAgencyMapper agencyMapper;
    private final OrgPositionMapper positionMapper;
    private final OrgPositionRelationMapper relationMapper;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgEmployeeRefMapper employeeRefMapper;

    /** GET /api/org/chart/detail: 根节点 + 部门树 + 管理机构节点 */
    public OrgChartNodeView detail() {
        List<OrgDepartmentEntity> departments = enabledDepartments();
        List<OrgEmployeeRefMapper.ChartEmployeeRow> employees = employeeRefMapper.chartEmployeeRows();
        Map<Long, Long> positionIdByEmployee = new LinkedHashMap<>();
        Set<Long> activeEmployeeIds = new LinkedHashSet<>();
        Map<Long, Integer> ownCounts = new LinkedHashMap<>();
        Map<Long, Set<Long>> memberIds = new LinkedHashMap<>();
        countEmployees(employees, positionIdByEmployee, activeEmployeeIds, ownCounts, memberIds);
        addLeaderHeadcount(departments, activeEmployeeIds, memberIds, ownCounts);
        Map<Long, String> leaderJobTitles = leaderJobTitles(departments, positionIdByEmployee,
                positionNames());
        List<OrgChartNodeView> children = new ArrayList<>(OrgChartMapping.departmentNodes(
                groupByParent(departments), null, leaderJobTitles, ownCounts,
                positionsByDepartment(), new HashSet<>()));
        children.addAll(agencyNodes());
        OrgCompanyEntity company = findCompanyOrNull();
        return OrgChartMapping.root(companyName(company), leaderId(company),
                leaderName(company), leaderJobTitle(company), showOrganization(company),
                activeEmployeeIds.size(), children);
    }

    /** GET /api/org/chart/stat-info: 在职总数 / 部门数 (含根) / 部门最大层级 */
    public OrgChartStatInfoView statInfo() {
        List<OrgDepartmentEntity> departments = enabledDepartments();
        int activeCount = (int) employeeRefMapper.chartEmployeeRows().stream()
                .filter(row -> OrgConstants.ACTIVE_WORK_STATUSES.contains(row.workStatus()))
                .count();
        int realDeptCount = (int) departments.stream()
                .filter(d -> Integer.valueOf(OrgConstants.ORG_TYPE_DEPARTMENT)
                        .equals(d.getCategory()))
                .count();
        int deptCount = departments.isEmpty() ? 0 : 1 + realDeptCount;
        Map<Long, OrgDepartmentEntity> byId = new LinkedHashMap<>();
        departments.forEach(d -> byId.put(d.getId(), d));
        int deptLevel = departments.stream()
                .mapToInt(d -> OrgMapping.departmentLevel(byId, d)).max().orElse(0);
        return OrgChartMapping.statInfo(activeCount, deptCount, deptLevel);
    }

    /** 公司根单例行 (可空语义方法: null = 尚未建档, 读口按缺省兜底) */
    public OrgCompanyEntity findCompanyOrNull() {
        return companyMapper.selectById(OrgConstants.COMPANY_SINGLETON_ID);
    }

    /** 启用态部门 (排序与部门树同源: allSorted 的 sort + id 升序) */
    public List<OrgDepartmentEntity> enabledDepartments() {
        return departmentQueryService.allSorted().stream()
                .filter(d -> !Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code())
                        .equals(d.getStatus()))
                .toList();
    }

    /** 员工投影一次遍历: 岗位快照、在职去重集、部门直属人数与成员集 (禁逐部门查询) */
    private static void countEmployees(List<OrgEmployeeRefMapper.ChartEmployeeRow> employees,
            Map<Long, Long> positionIdByEmployee, Set<Long> activeEmployeeIds,
            Map<Long, Integer> ownCounts, Map<Long, Set<Long>> memberIds) {
        for (OrgEmployeeRefMapper.ChartEmployeeRow row : employees) {
            positionIdByEmployee.put(row.employeeId(), row.positionId());
            if (!OrgConstants.ACTIVE_WORK_STATUSES.contains(row.workStatus())) {
                continue;
            }
            activeEmployeeIds.add(row.employeeId());
            if (row.departmentId() != null) {
                ownCounts.merge(row.departmentId(), 1, Integer::sum);
                memberIds.computeIfAbsent(row.departmentId(), key -> new LinkedHashSet<>())
                        .add(row.employeeId());
            }
        }
    }

    /** 负责人兼任补计: 在职负责人不在本部门直属在职集合时, 本部门 count 加 1 (§7.10) */
    private static void addLeaderHeadcount(List<OrgDepartmentEntity> departments,
            Set<Long> activeEmployeeIds, Map<Long, Set<Long>> memberIds,
            Map<Long, Integer> ownCounts) {
        for (OrgDepartmentEntity department : departments) {
            Long leaderId = department.getLeaderEmpId();
            if (leaderId == null || !activeEmployeeIds.contains(leaderId)) {
                continue;
            }
            if (!memberIds.getOrDefault(department.getId(), Set.of()).contains(leaderId)) {
                ownCounts.merge(department.getId(), 1, Integer::sum);
            }
        }
    }

    /** 部门负责人职务: 负责人当前岗位名 (负责人查无/未挂岗位折空串) */
    private static Map<Long, String> leaderJobTitles(List<OrgDepartmentEntity> departments,
            Map<Long, Long> positionIdByEmployee, Map<Long, String> positionNames) {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgDepartmentEntity department : departments) {
            Long employeeId = department.getLeaderEmpId();
            Long positionId = employeeId == null ? null : positionIdByEmployee.get(employeeId);
            out.put(department.getId(), positionId == null ? OaConstants.EMPTY
                    : OaTexts.text(positionNames.get(positionId)));
        }
        return out;
    }

    /** 按上级 id 分组 (null 键 = 根层; LinkedHashMap 保持排序后的出现序) */
    private static Map<Long, List<OrgDepartmentEntity>> groupByParent(
            List<OrgDepartmentEntity> departments) {
        Map<Long, List<OrgDepartmentEntity>> byParent = new LinkedHashMap<>();
        for (OrgDepartmentEntity department : departments) {
            byParent.computeIfAbsent(department.getParentId(), key -> new ArrayList<>())
                    .add(department);
        }
        return byParent;
    }

    /** 管理机构节点 (sort + id 升序, 挂在公司根 list 末尾) */
    private List<OrgChartNodeView> agencyNodes() {
        return agencyMapper.selectList(Wrappers.<OrgAgencyEntity>lambdaQuery()
                        .orderByAsc(OrgAgencyEntity::getSort)
                        .orderByAsc(OrgAgencyEntity::getId))
                .stream().map(OrgChartMapping::agencyNode).toList();
    }

    /** 岗位 id → 名称 (私有内存映射; 架构建制只拦 public Map 出参, 读出参不落接口) */
    private Map<Long, String> positionNames() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgPositionEntity position : positionMapper.selectList(
                Wrappers.<OrgPositionEntity>lambdaQuery())) {
            out.putIfAbsent(position.getId(), OaTexts.text(position.getName()));
        }
        return out;
    }

    /**
     * 部门 id → 岗位框集 (画布数据源): 只取启用岗位且已挂部门, 建档顺序 (id 升序);
     * 未挂部门岗位不上图。parentId 只回同部门父岗 (多父取 id 最小), 跨部门边不画。
     */
    private Map<Long, List<OrgChartPositionView>> positionsByDepartment() {
        List<OrgPositionEntity> positions = positionMapper.selectList(
                Wrappers.<OrgPositionEntity>lambdaQuery()
                        .eq(OrgPositionEntity::getStatus, OrgPositionStatusEnum.OPEN.code())
                        .orderByAsc(OrgPositionEntity::getId));
        Map<Long, OrgPositionEntity> byId = new LinkedHashMap<>();
        for (OrgPositionEntity position : positions) {
            if (position.getDepartmentId() != null) {
                byId.put(position.getId(), position);
            }
        }
        Map<Long, Long> parentByChild = sameDepartmentParents(byId);
        Map<Long, List<OrgChartPositionView>> out = new LinkedHashMap<>();
        for (OrgPositionEntity position : byId.values()) {
            out.computeIfAbsent(position.getDepartmentId(), key -> new ArrayList<>())
                    .add(new OrgChartPositionView(position.getId(),
                            OaTexts.text(position.getName()), parentByChild.get(position.getId())));
        }
        return out;
    }

    /** 同部门父岗索引: 父岗须同在本部门图内 (启用且已挂同部门), 多父取 id 最小 */
    private Map<Long, Long> sameDepartmentParents(Map<Long, OrgPositionEntity> byId) {
        Map<Long, Long> out = new LinkedHashMap<>();
        if (byId.isEmpty()) {
            return out;
        }
        for (OrgPositionRelationEntity edge : relationMapper.selectList(
                Wrappers.<OrgPositionRelationEntity>lambdaQuery()
                        .in(OrgPositionRelationEntity::getJobTitleId, byId.keySet()))) {
            OrgPositionEntity child = byId.get(edge.getJobTitleId());
            OrgPositionEntity parent = byId.get(edge.getParentJobTitleId());
            if (child == null || parent == null
                    || !child.getDepartmentId().equals(parent.getDepartmentId())) {
                continue;
            }
            out.merge(child.getId(), parent.getId(), Math::min);
        }
        return out;
    }

    private static String companyName(OrgCompanyEntity company) {
        return company == null ? OrgConstants.COMPANY_DEFAULT_NAME
                : OaTexts.firstNonBlank(company.getName(), OrgConstants.COMPANY_DEFAULT_NAME);
    }

    private static Long leaderId(OrgCompanyEntity company) {
        return company == null ? null : company.getLeaderEmpId();
    }

    private static String leaderName(OrgCompanyEntity company) {
        return company == null ? OaConstants.EMPTY : OaTexts.text(company.getLeaderName());
    }

    private static String leaderJobTitle(OrgCompanyEntity company) {
        return company == null ? OaConstants.EMPTY : OaTexts.text(company.getLeaderJobTitle());
    }

    private static Boolean showOrganization(OrgCompanyEntity company) {
        return company != null && Boolean.TRUE.equals(company.getShowOrganization());
    }
}
