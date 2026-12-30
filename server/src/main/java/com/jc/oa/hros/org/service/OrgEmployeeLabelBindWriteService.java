package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.EmployeeLabelBindRequest;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelEntity;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelRelEntity;
import com.jc.oa.hros.org.factory.OrgEmployeeLabelFactory;
import com.jc.oa.hros.org.mapper.OrgEmployeeLabelMapper;
import com.jc.oa.hros.org.mapper.OrgEmployeeLabelRelMapper;
import com.jc.oa.hros.org.mapper.OrgEmployeeRefMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.hros.org.OrgConstants;

/**
 * 员工标签绑定写服务 (V158): 一标签一份全量名单整批覆盖写 (空名单 = 清空) +
 * 标签 employee_number 现算回写。名单内不存在的员工整批拒 (ORG-1099 同词面);
 * 绑定表消费方 = 审批路由 tag 选人源 + 标签页挂员工数。
 */
@Service
@RequiredArgsConstructor
public class OrgEmployeeLabelBindWriteService {

    private final OrgEmployeeLabelRelMapper relMapper;
    private final OrgEmployeeLabelMapper labelMapper;
    private final OrgEmployeeRefMapper employeeRefMapper;
    private final OrgEmployeeLabelQueryService queryService;
    private final OrgEmployeeLabelFactory factory;

    /** 绑定 (整批覆盖): 回落库行数 */
    @Transactional
    public int bind(EmployeeLabelBindRequest req) {
        Long labelId = OrgIdUtils.parseOrNull(req.labelId());
        OrgEmployeeLabelEntity label = OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND.require(
                labelId == null ? null : queryService.findOrNull(labelId));
        Set<Long> employeeIds = req.employeeIds() == null ? Set.of()
                : req.employeeIds().stream()
                        .map(OrgIdUtils::parseOrNull)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        employeeIds.remove(null);
        assertEmployeesExist(employeeIds);
        relMapper.delete(Wrappers.<OrgEmployeeLabelRelEntity>lambdaQuery()
                .eq(OrgEmployeeLabelRelEntity::getLabelId, label.getId()));
        for (Long employeeId : employeeIds) {
            relMapper.insert(factory.rel(label.getId(), employeeId));
        }
        label.setEmployeeNumber(employeeIds.size());
        labelMapper.updateById(label);
        return employeeIds.size();
    }

    /** 名单内员工存在闸 (不存在的 id 带回显整批拒, ORG-1099) */
    private void assertEmployeesExist(Set<Long> employeeIds) {
        if (employeeIds.isEmpty()) {
            return;
        }
        Set<Long> known = employeeRefMapper.activeEmployees().stream()
                .map(OrgEmployeeRefMapper.ActiveEmployeeRow::employeeId)
                .collect(Collectors.toSet());
        List<Long> missing = employeeIds.stream()
                .filter(id -> !known.contains(id))
                .toList();
        if (!missing.isEmpty()) {
            throw OrgErrorCode.EMPLOYEE_BATCH_INVALID.of(OaTexts.text(
                    missing.stream().map(String::valueOf)
                            .collect(Collectors.joining(
                                    OrgConstants.RELATION_NAME_SEPARATOR))));
        }
    }
}
