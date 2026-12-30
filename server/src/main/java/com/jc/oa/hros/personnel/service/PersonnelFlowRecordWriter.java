package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.entity.PersonnelEmpCareerEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpHistoryEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpCareerMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpHistoryMapper;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事流程留痕写手: 人事动态 (hros_emp_history) 与任职记录段 (hros_emp_career) 的唯一入口。
 * 只做插入/收口, 不单独开事务 —— 由调用方写服务的事务一并提交 (失败整体回滚)。
 * 任职段只增不删 (原站删除异动单不同步删段的口径)。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class PersonnelFlowRecordWriter {

    private final PersonnelEmpHistoryMapper historyMapper;
    private final PersonnelEmpCareerMapper careerMapper;

    /** 人事动态一条: 中文句 + ehr://employee/detail/<id> 深链 */
    public void history(Long employeeId, String content, String remark) {
        if (employeeId == null) {
            return;
        }
        PersonnelEmpHistoryEntity entity = new PersonnelEmpHistoryEntity();
        entity.setEmployeeId(employeeId);
        entity.setAddDt(OaTime.now());
        entity.setContent(content);
        entity.setEmpDetailUrl(String.format(PersonnelFlowTexts.HISTORY_URL_TEMPLATE, employeeId));
        entity.setRemark(OaTexts.blankToNull(remark));
        historyMapper.insert(entity);
    }

    /** 开一段任职记录 (入职段/异动段共用, 快照取员工当前主档) */
    public void openCareer(PersonnelEmployeeEntity employee, int recordType, LocalDate startDt,
            String remark) {
        PersonnelEmpCareerEntity entity = new PersonnelEmpCareerEntity();
        entity.setEmployeeId(employee.getId());
        entity.setRecordType(recordType);
        entity.setStartDt(startDt);
        entity.setDepId(employee.getDepartmentId());
        entity.setPositionId(employee.getPositionId());
        entity.setJobLevelId(employee.getJobLevelId());
        entity.setWorkType(employee.getWorkType());
        entity.setWorkPlaceId(employee.getWorkPlaceId());
        entity.setCareerRemark(OaTexts.blankToNull(remark));
        entity.setCareerDt(startDt);
        careerMapper.insert(entity);
    }

    /** 收口当前未结束的任职段 (end_dt 空), 异动确认时按旧任职结束日回填 */
    public void closeOpenCareer(Long employeeId, LocalDate endDt) {
        if (employeeId == null || endDt == null) {
            return;
        }
        careerMapper.update(null, Wrappers.<PersonnelEmpCareerEntity>lambdaUpdate()
                .eq(PersonnelEmpCareerEntity::getEmployeeId, employeeId)
                .isNull(PersonnelEmpCareerEntity::getEndDt)
                .set(PersonnelEmpCareerEntity::getEndDt, endDt));
    }
}
