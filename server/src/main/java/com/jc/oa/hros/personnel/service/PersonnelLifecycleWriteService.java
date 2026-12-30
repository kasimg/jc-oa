package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.PersonnelProps;
import com.jc.oa.hros.personnel.dto.BatchIdsRequest;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.dto.RecycleRestoreView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpRecycleEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpCareerMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldValueMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpHistoryMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpRecycleMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelTransferMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工生命周期写服务: 删除入回收站 (原站员工回收站口径, 在职也可删 —— 站在原站没有
 * 「在职禁删」闸, 一期 PER-1030 守卫经行为复核后撤除)、还原、30 天到期物理清、
 * 离职日到点自动 3→4 (原站日期驱动跑批的语义复刻)。
 * 删除快照 15 键照原站回收站行; 物理清只发生在沙箱自加的 30 天保留期到点。
 */
@Service
@RequiredArgsConstructor
public class PersonnelLifecycleWriteService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelTransferMapper transferMapper;
    private final PersonnelEmpFieldValueMapper fieldValueMapper;
    private final PersonnelEmpRecycleMapper recycleMapper;
    private final PersonnelEmpHistoryMapper historyMapper;
    private final PersonnelEmpCareerMapper careerMapper;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelFlowRecordWriter flowWriter;
    private final PersonnelAccountStatusService accountStatusService;
    private final PersonnelProps props;

    /** 删除员工: 落回收站快照 + 人事动态 + 逻辑删主档 (不再区分在职状态) */
    @Transactional
    public void delete(PersonnelIdRequest req) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(req.id())));
        recycleMapper.insert(snapshotOf(employee));
        flowWriter.history(employee.getId(), String.format(PersonnelFlowTexts.HISTORY_DELETE,
                OaTexts.text(employee.getEmpName())), null);
        employeeMapper.deleteById(employee.getId());
    }

    /** 回收站还原 (入参 = 员工 id 集; 逐条容错, 原站 error_count/error_list 口径) */
    @Transactional
    public RecycleRestoreView restore(BatchIdsRequest req) {
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String rawId : req.ids()) {
            Long employeeId = OrgIdUtils.parseOrNull(rawId);
            PersonnelEmpRecycleEntity row = employeeId == null ? null : activeRecycleOf(employeeId);
            if (row == null) {
                errors.add(String.format(PersonnelFlowTexts.RESTORE_MISSING, OaTexts.text(rawId)));
                continue;
            }
            employeeMapper.restoreById(employeeId);
            if (employeeMapper.selectById(employeeId) == null) {
                errors.add(String.format(PersonnelFlowTexts.RESTORE_MISSING, row.getEmpName()));
                continue;
            }
            recycleMapper.deleteById(row.getId());
            flowWriter.history(employeeId, String.format(PersonnelFlowTexts.HISTORY_RESTORE,
                    OaTexts.text(row.getEmpName())), null);
            success++;
        }
        String errorMsg = errors.isEmpty() ? OaConstants.EMPTY
                : String.join(PersonnelFlowTexts.RESTORE_ERROR_JOINER, errors);
        return new RecycleRestoreView(success, errors.size(), errors, errorMsg,
                PersonnelFlowTexts.TIP_RESTORE);
    }

    /** 30 天到期清理: 回收站快照超期 → 员工行与人事域关联行物理删 (返回清理人数) */
    @Transactional
    public int purgeExpired() {
        LocalDateTime cutoff = OaTime.now().minusDays(props.recycleKeepDays());
        List<PersonnelEmpRecycleEntity> expired = recycleMapper.selectList(
                Wrappers.<PersonnelEmpRecycleEntity>lambdaQuery()
                        .lt(PersonnelEmpRecycleEntity::getDeleteDt, cutoff)
                        .orderByAsc(PersonnelEmpRecycleEntity::getId));
        expired.forEach(row -> purgeEmployee(row.getEmployeeId()));
        return expired.size();
    }

    /** 离职日到点自动转出: 待离职 + 已到离职日的待确认单 → 员工 4 + 单据已确认 + 人事动态 */
    @Transactional
    public int sweepLeaveDates() {
        List<PersonnelLeaveEntity> due = leaveMapper.selectList(
                Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                        .eq(PersonnelLeaveEntity::getConfirmStatus, PersonnelConstants.LEAVE_PENDING)
                        .le(PersonnelLeaveEntity::getLeaveDate, OaTime.today())
                        .orderByAsc(PersonnelLeaveEntity::getId));
        int moved = 0;
        for (PersonnelLeaveEntity slip : due) {
            PersonnelEmployeeEntity employee = employeeMapper.selectById(slip.getEmployeeId());
            if (employee == null
                    || WorkStatusEnum.ofCode(employee.getWorkStatus()) != WorkStatusEnum.PRE_LEAVE) {
                continue;
            }
            employee.setWorkStatus(WorkStatusEnum.LEFT.code());
            employeeMapper.updateById(employee);
            slip.setConfirmStatus(PersonnelConstants.LEAVE_CONFIRMED);
            slip.setConfirmedAt(OaTime.now());
            leaveMapper.updateById(slip);
            // 离职日到点终态联动 (2026-11-04): 停登录账号 + 清在途会话 (即时生效)
            accountStatusService.disableOnLeave(employee.getId());
            flowWriter.history(employee.getId(), String.format(PersonnelFlowTexts.HISTORY_LEAVE_CONFIRM,
                    OaTexts.text(employee.getEmpName()),
                    OaTime.DATE.format(slip.getLeaveDate())), null);
            moved++;
        }
        return moved;
    }

    /** 回收站快照 (部门/岗位名取删除时点快照) */
    private PersonnelEmpRecycleEntity snapshotOf(PersonnelEmployeeEntity employee) {
        PersonnelEmpRecycleEntity row = new PersonnelEmpRecycleEntity();
        row.setEmployeeId(employee.getId());
        row.setEmpName(OaTexts.text(employee.getEmpName()));
        row.setMobile(OaTexts.blankToNull(employee.getMobile()));
        row.setEmail(OaTexts.blankToNull(employee.getEmail()));
        row.setDepId(employee.getDepartmentId());
        row.setDepName(OaTexts.blankToNull(queryService.departmentNames().get(employee.getDepartmentId())));
        row.setJobTitleName(OaTexts.blankToNull(queryService.positionNames().get(employee.getPositionId())));
        row.setHireDate(employee.getHireDate());
        row.setWorkStatus(employee.getWorkStatus());
        row.setWorkType(employee.getWorkType());
        row.setDeleteDt(OaTime.now());
        row.setOpenid(OaTexts.blankToNull(employee.getOpenid()));
        row.setWeworkUserId(OaTexts.blankToNull(employee.getWeworkUserId()));
        return row;
    }

    /** 员工当前回收站快照 (逻辑删位过滤由 @TableLogic 承担; 唯一索引保证至多一行) */
    private PersonnelEmpRecycleEntity activeRecycleOf(Long employeeId) {
        return recycleMapper.selectOne(Wrappers.<PersonnelEmpRecycleEntity>lambdaQuery()
                .eq(PersonnelEmpRecycleEntity::getEmployeeId, employeeId));
    }

    /** 物理清一个人的全部人事域关联行 (先子后主) */
    private void purgeEmployee(Long employeeId) {
        historyMapper.purgeByEmployeeId(employeeId);
        careerMapper.purgeByEmployeeId(employeeId);
        fieldValueMapper.purgeByEmployeeId(employeeId);
        leaveMapper.purgeByEmployeeId(employeeId);
        transferMapper.purgeByEmployeeId(employeeId);
        recycleMapper.purgeByEmployeeId(employeeId);
        employeeMapper.purgeById(employeeId);
    }
}
