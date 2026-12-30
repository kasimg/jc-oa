package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.dto.OrgScopeInfoReadResult;
import com.jc.oa.hros.org.dto.OrgSwitchReadResult;
import com.jc.oa.hros.org.entity.OrgDataScopeObjectEntity;
import com.jc.oa.hros.org.entity.OrgDataScopeSettingEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgSwitchEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.enums.OrgScopeTypeEnum;
import com.jc.oa.hros.org.mapper.OrgDataScopeObjectMapper;
import com.jc.oa.hros.org.mapper.OrgDataScopeSettingMapper;
import com.jc.oa.hros.org.mapper.OrgSwitchMapper;
import com.jc.oa.hros.org.mapping.OrgScopeMapping;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户开关 + 数据范围读服务 (§7.9 / §7.8)。
 *
 * <p>开关: hros_org_switch 7 键扁平行, 缺行按 false 兜底。
 * 数据范围: 四类对象各配「全选开关 + 勾选明细」; dept 树取未删且启用行, work_area 取未删行,
 * 空类回空对象 {}; contract_company / business_line 沙箱无实体源, 恒回空对象。
 * 本服务只做配置读取, 不按范围过滤员工列表 (范围执行属人事域后续任务)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgSwitchScopeQueryService {

    private final OrgSwitchMapper switchMapper;
    private final OrgDataScopeSettingMapper settingMapper;
    private final OrgDataScopeObjectMapper objectMapper;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgWorkAreaQueryService workAreaQueryService;

    /** GET /api/org/switchs: 7 键扁平对象 (缺行 false) */
    public OrgSwitchReadResult switchs() {
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (OrgSwitchEntity row : switchMapper.selectList(
                Wrappers.<OrgSwitchEntity>lambdaQuery())) {
            values.put(row.getSwitchKey(), Boolean.TRUE.equals(row.getSwitchValue()));
        }
        return OrgScopeMapping.switchView(values);
    }

    /** GET /api/org/scope/info: 四类对象勾选树 */
    public OrgScopeInfoReadResult scopeInfo() {
        Map<String, Boolean> selectAllByType = selectAllByType();
        Map<String, Set<Long>> selectedByType = selectedObjectIds();
        List<OrgDepartmentEntity> departments = departmentQueryService.allSorted().stream()
                .filter(d -> !Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code())
                        .equals(d.getStatus()))
                .toList();
        return OrgScopeMapping.scopeInfo(
                OrgScopeMapping.workAreaCategory(workAreaQueryService.allSorted(),
                        selectAll(selectAllByType, OrgScopeTypeEnum.WORK_AREA),
                        selectedIds(selectedByType, OrgScopeTypeEnum.WORK_AREA)),
                OrgScopeMapping.deptCategory(departments,
                        selectAll(selectAllByType, OrgScopeTypeEnum.DEPT),
                        selectedIds(selectedByType, OrgScopeTypeEnum.DEPT)),
                OrgScopeMapping.emptyCategory(), OrgScopeMapping.emptyCategory());
    }

    /** 全选开关行 → 类型映射; 缺行在 selectAll() 按 true 兜底 */
    private Map<String, Boolean> selectAllByType() {
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (OrgDataScopeSettingEntity row : settingMapper.selectList(
                Wrappers.<OrgDataScopeSettingEntity>lambdaQuery())) {
            out.put(row.getScopeType(), Boolean.TRUE.equals(row.getSelectAll()));
        }
        return out;
    }

    /** 勾选明细 → 类型 → 对象 id 集合 */
    private Map<String, Set<Long>> selectedObjectIds() {
        Map<String, Set<Long>> out = new LinkedHashMap<>();
        for (OrgDataScopeObjectEntity row : objectMapper.selectList(
                Wrappers.<OrgDataScopeObjectEntity>lambdaQuery())) {
            out.computeIfAbsent(row.getScopeType(), key -> new LinkedHashSet<>())
                    .add(row.getObjectId());
        }
        return out;
    }

    /** 缺行 = 全选 (V135 种子四类均 true, 缺省语义同) */
    private static boolean selectAll(Map<String, Boolean> selectAllByType,
            OrgScopeTypeEnum type) {
        return !Boolean.FALSE.equals(selectAllByType.get(type.code()));
    }

    private static Set<Long> selectedIds(Map<String, Set<Long>> selectedByType,
            OrgScopeTypeEnum type) {
        return selectedByType.getOrDefault(type.code(), Set.of());
    }
}
