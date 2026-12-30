package com.jc.oa.hros.personnel.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import com.jc.oa.hros.personnel.dto.PersonnelDictView;
import com.jc.oa.hros.personnel.dto.PersonnelProbationValueView;
import com.jc.oa.hros.personnel.dto.PersonnelProbationView;
import com.jc.oa.hros.personnel.dto.PersonnelRosterRowView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.enums.CredentialsTypeEnum;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.PositionRow;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 花名册实体行 → 27 键视图 (部门链/岗位/最近离职单由查询服务一次投影后传入)。 */
public final class PersonnelRosterMapping {

    private static final String[] EMPTY_LEVELS = {
        PersonnelFieldTexts.EMPTY_TEXT, PersonnelFieldTexts.EMPTY_TEXT,
        PersonnelFieldTexts.EMPTY_TEXT,
    };

    private PersonnelRosterMapping() {
    }

    public static List<PersonnelRosterRowView> rows(List<PersonnelEmployeeEntity> rows,
            Map<Long, DepartmentRow> departments, Map<Long, PositionRow> positions,
            Map<Long, PersonnelLeaveEntity> leaves) {
        List<PersonnelRosterRowView> out = new ArrayList<>();
        for (PersonnelEmployeeEntity row : rows) {
            out.add(toRow(row, departments, positions, leaves.get(row.getId())));
        }
        return out;
    }

    private static PersonnelRosterRowView toRow(PersonnelEmployeeEntity e,
            Map<Long, DepartmentRow> departments, Map<Long, PositionRow> positions,
            PersonnelLeaveEntity leave) {
        DepartmentRow department = e.getDepartmentId() == null ? null : departments.get(e.getDepartmentId());
        PositionRow position = e.getPositionId() == null ? null : positions.get(e.getPositionId());
        String[] levels = departmentLevels(department, departments);
        return new PersonnelRosterRowView(
                String.valueOf(e.getId()), String.valueOf(e.getId()),
                OaTexts.text(e.getEmpName()), OaTexts.text(e.getEmpNo()),
                OaTexts.text(e.getMobile()), OaTexts.text(e.getHeadImgUrl()),
                e.getDepartmentId(), dict(e.getDepartmentId(), department == null ? null : department.name()),
                levels[0], levels[1], levels[2],
                dict(e.getPositionId(), position == null ? null : position.name()),
                dict(e.getWorkStatus(), WorkStatusEnum.textOf(e.getWorkStatus())),
                dict(e.getWorkType(), WorkTypeEnum.textOf(e.getWorkType())),
                probation(e.getProbationMonths()), date(e.getHireDate()),
                leave == null ? null : date(leave.getLeaveDate()),
                leaveText(leave, true), leaveText(leave, false),
                dict(e.getCredentialsType(), CredentialsTypeEnum.textOf(e.getCredentialsType())),
                OaTexts.text(e.getCredentialsNo()),
                Boolean.TRUE.equals(e.getIsBoundArchive()), Boolean.TRUE.equals(e.getIsBoundWechat()),
                Boolean.TRUE.equals(e.getIsIncorrect()), Boolean.TRUE.equals(e.getIsSecrecy()),
                e.getUpdatedBy() == null ? PersonnelFieldTexts.EMPTY_TEXT
                        : String.valueOf(e.getUpdatedBy()),
                e.getUpdatedAt() == null ? PersonnelFieldTexts.EMPTY_TEXT
                        : OaTime.DATE_TIME.format(e.getUpdatedAt()));
    }

    /** 一级/二级/三级部门名 (最近部门在末位, 缺位补空串) */
    private static String[] departmentLevels(DepartmentRow department,
            Map<Long, DepartmentRow> all) {
        String[] levels = EMPTY_LEVELS.clone();
        DepartmentRow cursor = department;
        int depth = 0;
        while (cursor != null && depth < levels.length) {
            levels[levels.length - 1 - depth] = OaTexts.text(cursor.name());
            cursor = cursor.parentId() == null ? null : all.get(cursor.parentId());
            depth++;
        }
        return levels;
    }

    private static PersonnelDictView dict(Long id, String name) {
        return id == null ? null : new PersonnelDictView(id, OaTexts.text(name));
    }

    private static PersonnelDictView dict(Integer id, String name) {
        return id == null ? null : new PersonnelDictView(id.longValue(), OaTexts.text(name));
    }

    private static PersonnelProbationView probation(Integer months) {
        int value = months == null ? 0 : months;
        String text = value > 0 ? String.format(PersonnelFieldTexts.PROBATION_MONTHS, value)
                : PersonnelFieldTexts.PROBATION_NONE;
        return new PersonnelProbationView(new PersonnelProbationValueView(text, 2, value), text);
    }

    private static String leaveText(PersonnelLeaveEntity leave, boolean type) {
        if (leave == null) {
            return null;
        }
        if (type) {
            return LeaveTypeEnum.textOf(leave.getLeaveType());
        }
        return PersonnelMapping.leaveReasonText(leave);
    }

    private static String date(LocalDate value) {
        return value == null ? null : OaTime.DATE.format(value);
    }
}
