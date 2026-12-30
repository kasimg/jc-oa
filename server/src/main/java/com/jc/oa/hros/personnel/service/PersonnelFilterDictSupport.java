package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import com.jc.oa.common.web.tablefilter.TableColumnKindEnum;
import com.jc.oa.hros.personnel.enums.LeaveReasonEnum;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.JobLevelRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.PositionRow;
import com.jc.oa.hros.personnel.mapper.PersonnelUserRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelUserRefMapper.UserRow;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 人事流程与台账白名单共享字典/列定义构建辅助。
 */
@Component
@RequiredArgsConstructor
class PersonnelFilterDictSupport {

    private static final Map<Integer, String> APPROVAL_LABELS = Map.of(
            1, "审批中",
            2, "已通过",
            3, "已驳回",
            4, "已撤销");

    private final PersonnelRefMapper refMapper;
    private final PersonnelUserRefMapper userRefMapper;

    Map<String, String> deptLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (DepartmentRow row : refMapper.departments()) {
            out.put(String.valueOf(row.id()), OaTexts.text(row.name()));
        }
        return out;
    }

    Map<String, String> posLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (PositionRow row : refMapper.positions()) {
            out.put(String.valueOf(row.id()), OaTexts.text(row.name()));
        }
        return out;
    }

    Map<String, String> jobLevelLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (JobLevelRow row : refMapper.jobLevels()) {
            out.put(String.valueOf(row.id()), OaTexts.text(row.name()));
        }
        return out;
    }

    Map<String, String> operatorLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (UserRow row : userRefMapper.activeUsers()) {
            out.put(String.valueOf(row.userId()), OaTexts.text(row.nickname()));
        }
        return out;
    }

    static ColumnDef workTypeCol(String key, String expr, Set<String> aclFields) {
        return new ColumnDef(key, TableColumnKindEnum.INT_DICT, expr, expr, null, aclFields,
                raw -> TableFilterLabelSupport.intLabel(raw, WorkTypeEnum::textOf),
                kw -> TableFilterLabelSupport.matchIntEnum(WorkTypeEnum.values(),
                        WorkTypeEnum::code, WorkTypeEnum::text, kw));
    }

    static ColumnDef workStatusCol(String key, String expr, Set<String> aclFields) {
        return new ColumnDef(key, TableColumnKindEnum.INT_DICT, expr, expr, null, aclFields,
                raw -> TableFilterLabelSupport.intLabel(raw, WorkStatusEnum::textOf),
                kw -> TableFilterLabelSupport.matchIntEnum(WorkStatusEnum.values(),
                        WorkStatusEnum::code, WorkStatusEnum::text, kw));
    }

    static ColumnDef leaveTypeCol(String key, String expr, Set<String> aclFields) {
        return new ColumnDef(key, TableColumnKindEnum.INT_DICT, expr, expr, null, aclFields,
                raw -> TableFilterLabelSupport.intLabel(raw, LeaveTypeEnum::textOf),
                kw -> TableFilterLabelSupport.matchIntEnum(LeaveTypeEnum.values(),
                        LeaveTypeEnum::code, LeaveTypeEnum::text, kw));
    }

    static ColumnDef leaveReasonCol(String key, String expr, Set<String> aclFields) {
        return new ColumnDef(key, TableColumnKindEnum.INT_DICT, expr, expr, null, aclFields,
                raw -> TableFilterLabelSupport.intLabel(raw, LeaveReasonEnum::textOf),
                kw -> TableFilterLabelSupport.matchIntEnum(LeaveReasonEnum.values(),
                        LeaveReasonEnum::code, LeaveReasonEnum::text, kw));
    }

    static ColumnDef approvalCol(String key, String expr, Set<String> aclFields) {
        return new ColumnDef(key, TableColumnKindEnum.INT_DICT, expr, expr, null, aclFields,
                PersonnelFilterDictSupport::approvalLabel,
                PersonnelFilterDictSupport::matchApprovals);
    }

    private static String approvalLabel(String raw) {
        Integer code = OaTexts.intOr(raw, null);
        return code == null ? raw : APPROVAL_LABELS.getOrDefault(code, raw);
    }

    private static List<String> matchApprovals(String kw) {
        String lower = OaTexts.trim(kw).toLowerCase(java.util.Locale.ROOT);
        return APPROVAL_LABELS.entrySet().stream()
                .filter(e -> e.getValue().toLowerCase(java.util.Locale.ROOT).contains(lower))
                .map(e -> String.valueOf(e.getKey()))
                .toList();
    }
}
