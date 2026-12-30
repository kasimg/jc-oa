package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.PersonnelProfileTexts;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldValueEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.dto.PersonnelProfileBlockView;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldValueMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.CompanyRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.EmployeeNameRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.JobCategoryRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.JobLevelRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.JobPositionRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.PositionRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.WorkPlaceRow;
import com.jc.oa.hros.personnel.mapping.PersonnelProfileMapping;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工详情六块读服务: 按 emp_id 取主档 + 最近离职单 + 组织维表名, 交给
 * {@link PersonnelProfileMapping} 按原站键序装配; 自定义字段值按编辑组回挂对应块
 * (原站只写不读, 本仓补值表闭环)。查无员工 = PER-1001 (对齐原站 12002)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelProfileQueryService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelRefMapper refMapper;
    private final PersonnelEmpFieldMapper fieldMapper;
    private final PersonnelEmpFieldValueMapper valueMapper;
    private final OrgDataScopeService dataScope;

    /** 详情块跨表引用名 (部门/岗位/职务/职级/类别/地点/汇报上级/公司) */
    public record ProfileRefs(String depName, String positionName, String jobPositionName,
            String jobLevelName, String jobCategoryName, String workPlaceName, String leaderName,
            Long companyId, String companyName) {
    }

    public PersonnelProfileBlockView base(Long id) {
        PersonnelEmployeeEntity employee = require(id);
        Map<String, Object> fields = PersonnelProfileMapping.base(employee, refs(employee),
                latestLeave(id));
        appendCustom(fields, id, PersonnelFieldConstants.GROUP_BASIC);
        return new PersonnelProfileBlockView(PersonnelProfileTexts.BLOCK_BASE, fields);
    }

    public PersonnelProfileBlockView work(Long id) {
        PersonnelEmployeeEntity employee = require(id);
        Map<String, Object> fields = PersonnelProfileMapping.work(employee, refs(employee),
                latestLeave(id));
        appendCustom(fields, id, PersonnelFieldConstants.GROUP_WORK);
        return new PersonnelProfileBlockView(PersonnelProfileTexts.BLOCK_WORK, fields);
    }

    public PersonnelProfileBlockView personal(Long id) {
        return new PersonnelProfileBlockView(PersonnelProfileTexts.BLOCK_PERSONAL,
                PersonnelProfileMapping.personal(require(id)));
    }

    public PersonnelProfileBlockView contact(Long id) {
        Map<String, Object> fields = PersonnelProfileMapping.contact(require(id));
        appendCustom(fields, id, PersonnelFieldConstants.GROUP_CONTACT);
        return new PersonnelProfileBlockView(PersonnelProfileTexts.BLOCK_CONTACT, fields);
    }

    public PersonnelProfileBlockView other(Long id) {
        return new PersonnelProfileBlockView(PersonnelProfileTexts.BLOCK_OTHER,
                PersonnelProfileMapping.other(require(id)));
    }

    public PersonnelProfileBlockView tax(Long id) {
        return new PersonnelProfileBlockView(PersonnelProfileTexts.BLOCK_TAX,
                PersonnelProfileMapping.tax(require(id)));
    }

    /** 详情整页复用: 员工行跨表引用名一次归并 (维表单表投影, 红线 D19b) */
    public ProfileRefs refsOf(Long id) {
        return refs(require(id));
    }

    /** 详情块员工入口闸: 查无或组织域不可见同折 PER-1001 (governance §12 防探测, 六块与 refsOf 单源) */
    private PersonnelEmployeeEntity require(Long id) {
        PersonnelEmployeeEntity employee = id == null ? null : employeeMapper.selectById(id);
        employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(employee);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !visible.contains(employee.getId())) {
            throw PersonnelErrorCode.EMPLOYEE_NOT_FOUND.of();
        }
        return employee;
    }

    /** 自定义字段值按编辑组回挂 (10 在职 / 20 基本 / 30 联系; 空值不占键, 无值时键数不变) */
    private void appendCustom(Map<String, Object> fields, Long employeeId, int group) {
        Map<String, String> values = valueMapper.selectList(
                Wrappers.<PersonnelEmpFieldValueEntity>lambdaQuery()
                        .eq(PersonnelEmpFieldValueEntity::getEmployeeId, employeeId))
                .stream().collect(Collectors.toMap(PersonnelEmpFieldValueEntity::getFieldKey,
                        v -> OaTexts.text(v.getFieldValue()), (a, b) -> a));
        for (PersonnelEmpFieldEntity def : fieldMapper.selectList(
                Wrappers.<PersonnelEmpFieldEntity>lambdaQuery()
                        .eq(PersonnelEmpFieldEntity::getFieldGroup, group)
                        .eq(PersonnelEmpFieldEntity::getIsUsed, true))) {
            String value = values.get(def.getFieldKey());
            if (OaTexts.hasText(value)) {
                fields.put(def.getFieldKey(), value);
            }
        }
    }

    /** 最近一张离职单 (含待确认; id 倒序第一张) */
    private PersonnelLeaveEntity latestLeave(Long employeeId) {
        List<PersonnelLeaveEntity> rows = leaveMapper.selectList(
                Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                        .eq(PersonnelLeaveEntity::getEmployeeId, employeeId)
                        .orderByDesc(PersonnelLeaveEntity::getId));
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 维表全量投影内存归并 (红线 D19b: 跨域只读走 RefMapper 单表投影) */
    private ProfileRefs refs(PersonnelEmployeeEntity e) {
        PositionRow position = position(e.getPositionId());
        String categoryName = categoryName(position == null ? null : position.jobTitleGroupId());
        CompanyRow company = refMapper.company();
        return new ProfileRefs(depName(e.getDepartmentId()),
                position == null ? PersonnelProfileTexts.EMPTY : OaTexts.text(position.name()),
                jobPositionName(e.getJobPositionId()),
                jobLevelName(e.getJobLevelId()),
                categoryName,
                workPlaceName(e.getWorkPlaceId()),
                leaderName(e.getMajorReportLeaderId()),
                company == null ? null : company.id(),
                company == null ? PersonnelProfileTexts.EMPTY : OaTexts.text(company.name()));
    }

    private String depName(Long id) {
        for (DepartmentRow row : refMapper.departments()) {
            if (id != null && row.id() == id) {
                return OaTexts.text(row.name());
            }
        }
        return PersonnelProfileTexts.EMPTY;
    }

    private PositionRow position(Long id) {
        for (PositionRow row : refMapper.positions()) {
            if (id != null && row.id() == id) {
                return row;
            }
        }
        return null;
    }

    private String categoryName(Long id) {
        for (JobCategoryRow row : refMapper.jobCategories()) {
            if (id != null && row.id() == id) {
                return OaTexts.text(row.name());
            }
        }
        return PersonnelProfileTexts.EMPTY;
    }

    private String jobPositionName(Long id) {
        for (JobPositionRow row : refMapper.jobPositions()) {
            if (id != null && row.id() == id) {
                return OaTexts.text(row.name());
            }
        }
        return null;
    }

    private String jobLevelName(Long id) {
        for (JobLevelRow row : refMapper.jobLevels()) {
            if (id != null && row.id() == id) {
                return OaTexts.text(row.name());
            }
        }
        return PersonnelProfileTexts.EMPTY;
    }

    private String workPlaceName(Long id) {
        for (WorkPlaceRow row : refMapper.workPlaces()) {
            if (id != null && row.id() == id) {
                return OaTexts.text(row.name());
            }
        }
        return PersonnelProfileTexts.EMPTY;
    }

    private String leaderName(Long id) {
        for (EmployeeNameRow row : refMapper.employees()) {
            if (id != null && row.id() == id) {
                return OaTexts.text(row.empName());
            }
        }
        return null;
    }
}
