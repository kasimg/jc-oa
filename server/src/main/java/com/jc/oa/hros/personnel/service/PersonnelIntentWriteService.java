package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelEntryTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.BatchIdsRequest;
import com.jc.oa.hros.personnel.dto.ConfirmEntryRequest;
import com.jc.oa.hros.personnel.dto.FlowBatchResultView;
import com.jc.oa.hros.personnel.dto.IntentSaveRequest;
import com.jc.oa.hros.personnel.dto.IntentRowView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelIntentMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 待入职池写服务: 建档/改资料 (恒 -1 待入职) + 放弃入职 (-1→-2) + 删除池记录 + 批量确认入职。
 * 与员工主档同一张表: 确认入职复用 {@link PersonnelEmployeeWriteService#confirmEntry}, 任职段与
 * 人事动态留痕走同一条写路径; 放弃只认 -1, 删除认 -1/-2, 已入册员工一律拒。
 */
@Service
@RequiredArgsConstructor
public class PersonnelIntentWriteService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelEmployeeWriteService employeeWriteService;
    private final PersonnelRefMapper refMapper;
    private final PersonnelFactory factory;

    /** 新建/编辑合一: id 空 = 建档 (-1); 编辑只认 -1, 工号原值保留 */
    @Transactional
    public IntentRowView save(IntentSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        PersonnelEmployeeEntity current = id == null ? null
                : PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(queryService.findOrNull(id));
        if (current != null && !isPending(current)) {
            throw PersonnelErrorCode.INTENT_STATUS_INVALID.of(OaTexts.text(current.getEmpName()));
        }
        assertWorkType(req.workType());
        PersonnelEmployeeEntity entity = build(req);
        if (current == null) {
            employeeMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            entity.setEmpNo(current.getEmpNo());
            entity.setWorkStatus(WorkStatusEnum.NOT_FILLED.code());
            employeeMapper.updateById(entity);
        }
        PersonnelEmployeeEntity saved = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(entity.getId()));
        return PersonnelIntentMapping.row(saved, departmentName(saved.getDepartmentId()),
                positionName(saved.getPositionId()));
    }

    /** 放弃入职: -1 → -2 (逐条容错; 已入册/已放弃行报错) */
    @Transactional
    public FlowBatchResultView giveUp(BatchIdsRequest req) {
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String rawId : req.ids()) {
            PersonnelEmployeeEntity e = queryService.findOrNull(OrgIdUtils.parseOrNull(rawId));
            if (e == null) {
                errors.add(rowError(OaTexts.text(rawId), PersonnelErrorCode.EMPLOYEE_NOT_FOUND.message()));
                continue;
            }
            if (!isPending(e)) {
                errors.add(rowError(e.getEmpName(),
                        PersonnelErrorCode.INTENT_STATUS_INVALID.of(e.getEmpName()).getMessage()));
                continue;
            }
            e.setWorkStatus(WorkStatusEnum.GIVE_UP.code());
            e.setGiveUpDt(OaTime.now());
            employeeMapper.updateById(e);
            success++;
        }
        return new FlowBatchResultView(success, errors.size(), errors,
                PersonnelEntryTexts.TIP_GIVE_UP);
    }

    /** 删除待入职记录: -1/-2 才可删; 逻辑删, 不进员工回收站 (从未入册) */
    @Transactional
    public FlowBatchResultView delete(BatchIdsRequest req) {
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String rawId : req.ids()) {
            PersonnelEmployeeEntity e = queryService.findOrNull(OrgIdUtils.parseOrNull(rawId));
            if (e == null) {
                errors.add(rowError(OaTexts.text(rawId), PersonnelErrorCode.EMPLOYEE_NOT_FOUND.message()));
                continue;
            }
            if (!isInPool(e)) {
                errors.add(rowError(e.getEmpName(),
                        PersonnelErrorCode.INTENT_STATUS_INVALID.of(e.getEmpName()).getMessage()));
                continue;
            }
            employeeMapper.deleteById(e.getId());
            success++;
        }
        return new FlowBatchResultView(success, errors.size(), errors,
                PersonnelEntryTexts.TIP_INTENT_DELETE);
    }

    /** 批量确认入职: 复用单人确认 (试用分支/任职段/人事动态同一路径), 逐条容错。
     *  不开外层事务: 每行经 confirmEntry 代理独立提交/回滚, 单行失败不毒化整批。 */
    public FlowBatchResultView bulkConfirm(BatchIdsRequest req) {
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String rawId : req.ids()) {
            PersonnelEmployeeEntity e = queryService.findOrNull(OrgIdUtils.parseOrNull(rawId));
            if (e == null) {
                errors.add(rowError(OaTexts.text(rawId), PersonnelErrorCode.EMPLOYEE_NOT_FOUND.message()));
                continue;
            }
            if (!isPending(e)) {
                errors.add(rowError(e.getEmpName(),
                        PersonnelErrorCode.INTENT_STATUS_INVALID.of(e.getEmpName()).getMessage()));
                continue;
            }
            if (e.getHireDate() == null) {
                errors.add(rowError(e.getEmpName(),
                        PersonnelErrorCode.INTENT_HIRE_DATE_MISSING.of(e.getEmpName()).getMessage()));
                continue;
            }
            try {
                employeeWriteService.confirmEntry(new ConfirmEntryRequest(
                        OaTexts.text(e.getId()), OaTime.DATE.format(e.getHireDate()),
                        probationOf(e), null, null, null, null, null));
                success++;
            } catch (BizException ex) {
                errors.add(rowError(e.getEmpName(), ex.getMessage()));
            }
        }
        String tips = success == 0 ? PersonnelEntryTexts.TIP_BULK_CONFIRM_EMPTY
                : PersonnelFlowTexts.TIP_CONFIRM_ENTRY;
        return new FlowBatchResultView(success, errors.size(), errors, tips);
    }

    private PersonnelEmployeeEntity build(IntentSaveRequest req) {
        factory.checkedName(req.empName());
        factory.assertSex(req.sex());
        factory.assertProbation(req.probationMonths(), false);
        LocalDate hireDate = factory.requireDate(req.hireDate());
        PersonnelEmployeeEntity e = new PersonnelEmployeeEntity();
        e.setEmpName(req.empName());
        e.setSex(req.sex());
        e.setMobile(OaTexts.blankToNull(req.mobile()));
        e.setHireDate(hireDate);
        e.setWorkType(req.workType());
        e.setProbationMonths(probationOf(req.probationMonths()));
        e.setDepartmentId(resolveDepartment(req.departmentId()));
        e.setPositionId(resolvePosition(req.positionId()));
        e.setRemark(OaTexts.blankToNull(req.remark()));
        e.setWorkStatus(WorkStatusEnum.NOT_FILLED.code());
        return e;
    }

    /** 待入职行判定 (-1 才能确认/放弃/改资料) */
    private static boolean isPending(PersonnelEmployeeEntity e) {
        return WorkStatusEnum.ofCode(e.getWorkStatus()) == WorkStatusEnum.NOT_FILLED;
    }

    /** 池内行判定 (待入职 / 放弃入职, 删除用) */
    private static boolean isInPool(PersonnelEmployeeEntity e) {
        WorkStatusEnum status = WorkStatusEnum.ofCode(e.getWorkStatus());
        return status == WorkStatusEnum.NOT_FILLED || status == WorkStatusEnum.GIVE_UP;
    }

    private static int probationOf(PersonnelEmployeeEntity e) {
        return e.getProbationMonths() == null ? 0 : e.getProbationMonths();
    }

    private static int probationOf(Integer probationMonths) {
        return probationMonths == null ? 0 : probationMonths;
    }

    private void assertWorkType(Integer workType) {
        if (WorkTypeEnum.ofCode(workType) == null) {
            throw PersonnelErrorCode.WORK_TYPE_INVALID.of(OaTexts.text(workType));
        }
    }

    private Long resolveDepartment(String rawId) {
        if (!OaTexts.hasText(rawId)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        if (id == null || !refMapper.existsDepartment(id)) {
            throw PersonnelErrorCode.DEPARTMENT_NOT_FOUND.of();
        }
        return id;
    }

    private Long resolvePosition(String rawId) {
        if (!OaTexts.hasText(rawId)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        if (id == null || !refMapper.existsPosition(id)) {
            throw PersonnelErrorCode.POSITION_NOT_FOUND.of();
        }
        return id;
    }

    private String departmentName(Long id) {
        return id == null ? OaConstants.EMPTY : queryService.departmentNames().get(id);
    }

    private String positionName(Long id) {
        return id == null ? OaConstants.EMPTY : queryService.positionNames().get(id);
    }

    private static String rowError(String name, String message) {
        return String.format(PersonnelFlowTexts.BATCH_ROW_FAILED, OaTexts.text(name), message);
    }
}
