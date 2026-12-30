package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.EmployeeLabelView;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelEntity;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelRelEntity;
import com.jc.oa.hros.org.mapper.OrgEmployeeLabelMapper;
import com.jc.oa.hros.org.mapper.OrgEmployeeLabelRelMapper;
import com.jc.oa.hros.org.mapping.OrgEmployeeLabelMapping;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工标签读服务: 扁平列表按 sort/id 升序; 挂人名单按 rel 表现查。
 * employeeNumber 由 bind 写链回写 (V158), 本类不跨表聚合。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgEmployeeLabelQueryService {

    private final OrgEmployeeLabelMapper employeeLabelMapper;
    private final OrgEmployeeLabelRelMapper relMapper;

    /** GET /api/org/employee-labels 行集 */
    public List<EmployeeLabelView> list() {
        return allSorted().stream().map(OrgEmployeeLabelMapping::employeeLabelView).toList();
    }

    /** 全量未删行 (sort + id 升序) */
    public List<OrgEmployeeLabelEntity> allSorted() {
        return employeeLabelMapper.selectList(Wrappers.<OrgEmployeeLabelEntity>lambdaQuery()
                .orderByAsc(OrgEmployeeLabelEntity::getSort)
                .orderByAsc(OrgEmployeeLabelEntity::getId));
    }

    /** 单行 (可空语义方法: null = 不存在/已删) */
    public OrgEmployeeLabelEntity findOrNull(Long id) {
        return id == null ? null : employeeLabelMapper.selectById(id);
    }

    /** 同名单行 (可空; 名称已 trim) */
    public OrgEmployeeLabelEntity findByNameOrNull(String labelName) {
        return employeeLabelMapper.selectOne(Wrappers.<OrgEmployeeLabelEntity>lambdaQuery()
                .eq(OrgEmployeeLabelEntity::getLabelName, labelName));
    }

    /** 单行视图 (写端点回读) */
    public EmployeeLabelView toView(OrgEmployeeLabelEntity entity) {
        return OrgEmployeeLabelMapping.employeeLabelView(
                OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND.require(entity));
    }

    /** 某标签已挂员工 id 集 (挂人抽屉打开预勾选; 查无/非数字 id 折空集, 不抛) */
    public List<Long> employeeIdsOf(Long labelId) {
        if (labelId == null) {
            return List.of();
        }
        return relMapper.selectList(Wrappers.<OrgEmployeeLabelRelEntity>lambdaQuery()
                        .eq(OrgEmployeeLabelRelEntity::getLabelId, labelId))
                .stream()
                .map(OrgEmployeeLabelRelEntity::getEmployeeId)
                .toList();
    }
}
