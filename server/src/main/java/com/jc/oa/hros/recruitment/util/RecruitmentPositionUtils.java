package com.jc.oa.hros.recruitment.util;

 import com.jc.oa.hros.datascope.OrgScopeResult;
 import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
 import java.util.LinkedHashSet;
 import java.util.List;
 import java.util.Map;
 import java.util.Set;
 import java.util.stream.Collectors;
import org.springframework.util.CollectionUtils;

/**
 * 招聘域跨表拼列工具 (红线 D19b 维表反查的「Java 拼」半边单源)。
 * 只干两件事: 把 org 岗位只读反查投影行折成 id→名称 Map —— 三个读服务
 * (候选人/职位/面试) 都要拼岗位名, 逻辑收这一份防分叉 (红线 H「第三份拷贝」裁决);
 * 组织数据域闸的岗位→部门两跳折算也收这份 (四个读服务同一判据, governance §12.2)。
 * 返回 Map 是 util 内部拼列源, 不外泄为 service 出参 (ArchUnit 零 Map 出参钉的是 controller/service)。
 */
public final class RecruitmentPositionUtils {

    private RecruitmentPositionUtils() {
    }

    /** 岗位投影行 → 岗位 id→名称 Map (同 id 脏重复取首行) */
    public static Map<Long, String> nameById(List<RecruitmentPositionRefMapper.PositionRow> rows) {
        return rows.stream().collect(Collectors.toMap(
                row -> Long.valueOf(row.positionId()),
                RecruitmentPositionRefMapper.PositionRow::name, (a, b) -> a));
    }

    /**
     * 组织数据域闸折算 (governance §12.2 招聘两跳链): 岗位行归属 = position.department_id,
     * 部门白名单 → 可见岗位 id 集。返回 null = 不受限 (调用方走原逻辑); 空集 = 全拒
     * (调用方短路空页/空列表); 非空 = 可见岗位白名单。受限档缺部门集 (仅个人档) 同折空集
     * —— 招聘行无员工归属, 招聘面全拒是 §12 预期语义; 岗位未挂部门 = 不可见 (白名单方向)。
     */
    public static Set<Long> visiblePositionIds(OrgScopeResult scope,
            List<RecruitmentPositionRefMapper.PositionRow> rows) {
        if (scope == null || !scope.restricted()) {
            return null;
        }
        Set<Long> deptIds = scope.deptIds();
        if (CollectionUtils.isEmpty(deptIds)) {
            return Set.of();
        }
        Set<Long> out = new LinkedHashSet<>();
        for (RecruitmentPositionRefMapper.PositionRow row : rows) {
            if (row.departmentId() != null && deptIds.contains(row.departmentId())) {
                out.add(row.positionId());
            }
        }
        return out;
    }
}
