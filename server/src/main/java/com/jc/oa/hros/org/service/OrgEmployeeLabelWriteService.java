package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.EmployeeLabelCreateRequest;
import com.jc.oa.hros.org.dto.EmployeeLabelMergeRequest;
import com.jc.oa.hros.org.dto.EmployeeLabelView;
import com.jc.oa.hros.org.dto.OrgIdRequest;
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

/**
 * 员工标签写服务: 新建 (重名拦)、删除 (DELETE 动词带 body, 原站原样)、合并 (旧标签消失 +
 * 挂人迁移/计数重算/流程引用改指)。删除不做级联 —— 行为照原站不动; 合并四件事单事务, 承接方
 * (审批) 抛错整体回滚。
 */
@Service
@RequiredArgsConstructor
public class OrgEmployeeLabelWriteService {

    private final OrgEmployeeLabelMapper employeeLabelMapper;
    private final OrgEmployeeLabelRelMapper relMapper;
    private final OrgEmployeeRefMapper employeeRefMapper;
    private final OrgEmployeeLabelQueryService queryService;
    private final OrgEmployeeLabelFactory factory;
    private final OrgEmployeeLabelMergeNotifier mergeNotifier;

    /** 新建: 名称 trim 后判重 (原站 132222 语义), 撞名即 ORG-1071 */
    @Transactional
    public EmployeeLabelView add(EmployeeLabelCreateRequest req) {
        String labelName = OaTexts.text(OaTexts.trim(req.labelName()));
        if (queryService.findByNameOrNull(labelName) != null) {
            throw OrgErrorCode.EMPLOYEE_LABEL_NAME_EXISTS.of();
        }
        OrgEmployeeLabelEntity entity = factory.employeeLabel(req);
        employeeLabelMapper.insert(entity);
        return queryService.toView(employeeLabelMapper.selectById(entity.getId()));
    }

    /** 删除 (逻辑删): id 非数字与查无同折 ORG-1070 */
    @Transactional
    public void delete(OrgIdRequest req) {
        Long id = requireId(req.id(), OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND);
        OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND.require(queryService.findOrNull(id));
        employeeLabelMapper.deleteById(id);
    }

    /**
     * 合并 (一次事务四件事): ①源标签挂的人转目标 (去重) ②流程定义/旧路由里源标签引用改指目标
     * (合并事实分发器, 承接方审批同一事务) ③两标签挂人数按绑定表重数回写 ④删源标签。
     * 改名 = 新建 + 合并; 不加启用/停用闸 (D43); 任一步失败整单回滚。
     */
    @Transactional
    public void merge(EmployeeLabelMergeRequest req) {
        Long oldId = requireId(req.oldLabel(), OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND);
        Long newId = requireId(req.newLabel(), OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND);
        if (oldId.equals(newId)) {
            throw OrgErrorCode.EMPLOYEE_LABEL_MERGE_SELF.of();
        }
        OrgEmployeeLabelEntity source = OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND.require(
                queryService.findOrNull(oldId));
        OrgEmployeeLabelEntity target = OrgErrorCode.EMPLOYEE_LABEL_NOT_FOUND.require(
                queryService.findOrNull(newId));
        migrateBindings(source.getId(), target.getId());
        recount(source);
        recount(target);
        mergeNotifier.publish(source.getId(), target.getId());
        employeeLabelMapper.deleteById(source.getId());
    }

    /** 挂人迁移: 目标已有同员工跳过, 其余补插; 源绑定行逻辑删 (部分唯一索引仅管未删行) */
    private void migrateBindings(Long srcId, Long destId) {
        Set<Long> destEmployeeIds = relMapper.selectList(
                        Wrappers.<OrgEmployeeLabelRelEntity>lambdaQuery()
                                .eq(OrgEmployeeLabelRelEntity::getLabelId, destId)).stream()
                .map(OrgEmployeeLabelRelEntity::getEmployeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<Long> srcEmployeeIds = relMapper.selectList(
                        Wrappers.<OrgEmployeeLabelRelEntity>lambdaQuery()
                                .eq(OrgEmployeeLabelRelEntity::getLabelId, srcId)).stream()
                .map(OrgEmployeeLabelRelEntity::getEmployeeId)
                .distinct()
                .toList();
        relMapper.delete(Wrappers.<OrgEmployeeLabelRelEntity>lambdaQuery()
                .eq(OrgEmployeeLabelRelEntity::getLabelId, srcId));
        for (Long employeeId : srcEmployeeIds) {
            if (destEmployeeIds.add(employeeId)) {
                relMapper.insert(factory.rel(destId, employeeId));
            }
        }
    }

    /** 挂人数重数 (不做加减): 绑定表 ∩ 在册员工, 口径同列「在职员工数」 */
    private void recount(OrgEmployeeLabelEntity label) {
        Set<Long> active = employeeRefMapper.activeEmployees().stream()
                .map(OrgEmployeeRefMapper.ActiveEmployeeRow::employeeId)
                .collect(Collectors.toSet());
        int count = (int) queryService.employeeIdsOf(label.getId()).stream()
                .filter(active::contains)
                .count();
        label.setEmployeeNumber(count);
        employeeLabelMapper.updateById(label);
    }

    /** id 归一: 空/非数字同折 NOT_FOUND (带码的统一小入口, 避免两处判空样板) */
    private static Long requireId(String raw, OrgErrorCode errorCode) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw errorCode.of();
        }
        return id;
    }
}
