package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.OrgScopeUpdateRequest;
import com.jc.oa.hros.org.entity.OrgDataScopeObjectEntity;
import com.jc.oa.hros.org.entity.OrgDataScopeSettingEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.enums.OrgScopeTypeEnum;
import com.jc.oa.hros.org.factory.OrgScopeFactory;
import com.jc.oa.hros.org.mapper.OrgDataScopeObjectMapper;
import com.jc.oa.hros.org.mapper.OrgDataScopeSettingMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * 数据范围写服务 (原站 object_permission 写口不可观测, 沙箱自定口径):
 * 请求 {scopeType, selectAll, objectIds}, 整类覆盖 —— 先物理清该类旧明细再插新行;
 * selectAll=true 时明细清空 (配置语义 = 全选, 无需逐行)。
 *
 * <p>校验: scopeType 四类枚举 (ORG-1089); selectAll=false 时 objectIds 去重后逐个校验
 * 为数字串且对象存在 (dept 须未删且启用, work_area 须未删), 不存在回 ORG-1090。
 * contract_company / business_line 无实体源, 除全选开关外不接受具体 id。
 * 写权限复用组织编辑点 org.department.edit。</p>
 */
@Service
@RequiredArgsConstructor
public class OrgSwitchScopeWriteService {

    private final OrgDataScopeSettingMapper settingMapper;
    private final OrgDataScopeObjectMapper objectMapper;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgWorkAreaQueryService workAreaQueryService;
    private final OrgScopeFactory factory;

    /** 整类覆盖保存: 开关行 upsert + 明细物理替换 */
    @Transactional
    public void updateScope(OrgScopeUpdateRequest req) {
        OrgScopeTypeEnum type = OrgErrorCode.SCOPE_TYPE_INVALID.require(
                OrgScopeTypeEnum.parseOrNull(req.scopeType()));
        boolean selectAll = Boolean.TRUE.equals(req.selectAll());
        List<Long> objectIds = selectAll ? List.of() : resolveObjectIds(type, req.objectIds());
        upsertSetting(type, selectAll);
        objectMapper.delete(Wrappers.<OrgDataScopeObjectEntity>lambdaQuery()
                .eq(OrgDataScopeObjectEntity::getScopeType, type.code()));
        for (Long objectId : objectIds) {
            objectMapper.insert(factory.scopeObject(type.code(), objectId));
        }
    }

    /** 明细 id 解析: 非数字/查无一律 ORG-1090; 重复 id 去重保序 */
    private List<Long> resolveObjectIds(OrgScopeTypeEnum type, List<String> rawIds) {
        if (CollectionUtils.isEmpty(rawIds)) {
            return List.of();
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (String rawId : rawIds) {
            Long objectId = OrgIdUtils.parseOrNull(rawId);
            if (objectId == null) {
                throw OrgErrorCode.SCOPE_OBJECT_INVALID.of();
            }
            if (distinct.add(objectId)) {
                requireExists(type, objectId);
            }
        }
        return List.copyOf(distinct);
    }

    /** 对象存在性: dept 须未删且启用 (与读树同口径); 另两类无实体源一律拒 */
    private void requireExists(OrgScopeTypeEnum type, Long objectId) {
        if (!type.hasEntitySource()) {
            throw OrgErrorCode.SCOPE_OBJECT_INVALID.of();
        }
        boolean exists = type == OrgScopeTypeEnum.DEPT
                ? enabledDepartmentExists(objectId) : workAreaQueryService.findOrNull(objectId) != null;
        if (!exists) {
            throw OrgErrorCode.SCOPE_OBJECT_INVALID.of();
        }
    }

    private boolean enabledDepartmentExists(Long departmentId) {
        OrgDepartmentEntity department = departmentQueryService.findOrNull(departmentId);
        return department != null && !Integer.valueOf(OrgDepartmentStatusEnum.CLOSED.code())
                .equals(department.getStatus());
    }

    /** 开关行 upsert (V135 已种四类, 缺行兜底补建) */
    private void upsertSetting(OrgScopeTypeEnum type, boolean selectAll) {
        OrgDataScopeSettingEntity existing = settingMapper.selectById(type.code());
        if (existing == null) {
            settingMapper.insert(factory.scopeSetting(type.code(), selectAll));
            return;
        }
        settingMapper.update(null, Wrappers.<OrgDataScopeSettingEntity>lambdaUpdate()
                .eq(OrgDataScopeSettingEntity::getScopeType, type.code())
                .set(OrgDataScopeSettingEntity::getSelectAll, selectAll));
    }
}
