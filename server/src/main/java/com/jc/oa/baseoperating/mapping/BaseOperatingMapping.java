package com.jc.oa.baseoperating.mapping;

import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.util.List;

/**
 * 基地经营域读侧纯映射函数（严禁包含任何逐人工资字段）。
 */
public final class BaseOperatingMapping {

    private BaseOperatingMapping() {
    }

    /** 基地切换器选项视图 */
    public record BaseOptionView(long id, Long deptId, String code, String baseName,
            int status, boolean operatingEnabled) {
    }

    /** 实时基地人员花名册行视图（无逐人工资字段） */
    public record BaseRosterRowView(long empId, String empNo, String empName,
            Long deptId, String deptName, String positionName,
            int workStatus, String workStatusText, String hireDate, boolean hasAccount) {
    }

    /** 账号基地访问范围配置视图 */
    public record BaseUserScopeView(long userId, String username, String nickname,
            Long ownBaseId, String ownBaseName, String scopeMode,
            List<Long> baseIds, List<BaseOptionView> allBases) {
    }

    public static BaseOptionView baseOption(BaseOperatingBaseRefMapper.BaseRow row) {
        return new BaseOptionView(row.id(), row.deptId(), row.code(), row.name(),
                row.status(), row.operatingEnabled());
    }

    public static BaseRosterRowView rosterRow(BaseOperatingEmpRefMapper.EmpRow emp,
            String deptName, String positionName) {
        return new BaseRosterRowView(
                emp.employeeId(),
                OaTexts.text(emp.empNo()),
                OaTexts.text(emp.empName()),
                emp.departmentId(),
                OaTexts.text(deptName),
                OaTexts.text(positionName),
                emp.workStatus(),
                workStatusText(emp.workStatus()),
                emp.hireDate() == null ? "" : OaTime.DATE.format(emp.hireDate()),
                emp.sysUserId() != null);
    }

    public static String workStatusText(int workStatus) {
        return switch (workStatus) {
            case 1 -> "试用";
            case 2 -> "正式";
            case 3 -> "待离职";
            case 4 -> "已离职";
            default -> "未填写";
        };
    }
}
