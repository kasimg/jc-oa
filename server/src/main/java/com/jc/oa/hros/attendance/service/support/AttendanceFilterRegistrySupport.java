package com.jc.oa.hros.attendance.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.hros.attendance.entity.AttendanceCardPointEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceConfirmStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendancePunchTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper.UserRow;
import com.jc.oa.hros.attendance.mapper.AttendanceCardPointMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 考勤表头筛选注册表共用维表索引、枚举反查与基础谓词构造支撑。
 */
@Component
@RequiredArgsConstructor
public class AttendanceFilterRegistrySupport {

    public static final String COL_TRUE = "true";
    public static final String COL_FALSE = "false";
    public static final String LABEL_ENABLED = "启用";
    public static final String LABEL_DISABLED = "停用";
    public static final String LABEL_SEALED = "已封账";
    public static final String LABEL_UNSEALED = "未封账";
    public static final String LABEL_DEFAULT = "默认";
    public static final String LABEL_DASH = "—";

    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceGroupMapper groupMapper;
    private final AttendanceShiftMapper shiftMapper;
    private final AttendanceCardPointMapper cardPointMapper;
    private final AttendanceBaseRefMapper baseRefMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;

    /** 标签反查器与关键词匹配器组合 (避免 service 公开方法返回 Map)。 */
    public record LabelLookup(
            Function<String, String> labeler,
            Function<String, List<String>> matcher) {
        static LabelLookup of(Map<String, String> labels) {
            return new LabelLookup(labels::get, kw -> TableFilterLabelSupport.matchMapKeys(labels, kw));
        }
    }

    /** 构建员工 id → 姓名映射 (可选限制员工 id 集, 严防基地作用域越权)。 */
    public LabelLookup employeeLabels(Set<Long> allowedIds) {
        Map<String, String> labels = new LinkedHashMap<>();
        for (EmployeeRow row : employeeSource.activeEmployees()) {
            if (allowedIds == null || allowedIds.contains(row.employeeId())) {
                labels.put(String.valueOf(row.employeeId()), OaTexts.text(row.empName()));
            }
        }
        return LabelLookup.of(labels);
    }

    /** 构建考勤组 id → 名称映射。 */
    public LabelLookup groupLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (AttendanceGroupEntity g : groupMapper.selectList(Wrappers.<AttendanceGroupEntity>lambdaQuery())) {
            labels.put(String.valueOf(g.getId()), OaTexts.text(g.getName()));
        }
        return LabelLookup.of(labels);
    }

    /** 构建班次 id → 名称映射。 */
    public LabelLookup shiftLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (AttendanceShiftEntity s : shiftMapper.selectList(Wrappers.<AttendanceShiftEntity>lambdaQuery())) {
            labels.put(String.valueOf(s.getId()), OaTexts.text(s.getName()));
        }
        return LabelLookup.of(labels);
    }

    /** 构建打卡地点 id → 名称映射。 */
    public LabelLookup cardPointLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (AttendanceCardPointEntity cp : cardPointMapper.selectList(
                Wrappers.<AttendanceCardPointEntity>lambdaQuery())) {
            labels.put(String.valueOf(cp.getId()), OaTexts.text(cp.getName()));
        }
        return LabelLookup.of(labels);
    }

    /** 构建账号 id → 显示名映射。 */
    public LabelLookup userLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (UserRow u : baseRefMapper.allUsers()) {
            String name = OaTexts.hasText(u.nickname()) ? u.nickname() : OaTexts.text(u.username());
            labels.put(String.valueOf(u.id()), name);
        }
        return LabelLookup.of(labels);
    }

    /** 构建假种 code → 名称映射。 */
    public LabelLookup leaveTypeLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (AttendanceLeaveTypeEnum item : AttendanceLeaveTypeEnum.values()) {
            labels.put(String.valueOf(item.code()), item.text());
        }
        for (AttendanceLeaveTypeEntity entity : leaveTypeMapper.selectList(
                Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery())) {
            if (entity.getCode() != null && OaTexts.hasText(entity.getName())) {
                labels.put(String.valueOf(entity.getCode()), entity.getName());
            }
        }
        return LabelLookup.of(labels);
    }

    /** 通用两态布尔词面关键词匹配。 */
    public static List<String> matchBinary(String kw, String trueLabel, String falseLabel) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        if (trueLabel.toLowerCase(Locale.ROOT).contains(lower)) {
            matched.add(COL_TRUE);
        }
        if (falseLabel.toLowerCase(Locale.ROOT).contains(lower)) {
            matched.add(COL_FALSE);
        }
        return matched;
    }

    public static String punchTypeLabel(String raw) {
        return TableFilterLabelSupport.intLabel(raw, AttendancePunchTypeEnum::textOf);
    }

    public static List<String> matchPunchTypes(String kw) {
        return TableFilterLabelSupport.matchIntEnum(AttendancePunchTypeEnum.values(),
                AttendancePunchTypeEnum::code, AttendancePunchTypeEnum::text, kw);
    }

    public static String dailyStatusLabel(String raw) {
        return TableFilterLabelSupport.intLabel(raw, AttendanceDailyStatusEnum::textOf);
    }

    public static List<String> matchDailyStatuses(String kw) {
        return TableFilterLabelSupport.matchIntEnum(AttendanceDailyStatusEnum.values(),
                AttendanceDailyStatusEnum::code, AttendanceDailyStatusEnum::text, kw);
    }

    public static String groupTypeLabel(String raw) {
        return TableFilterLabelSupport.intLabel(raw, AttendanceGroupTypeEnum::textOf);
    }

    public static List<String> matchGroupTypes(String kw) {
        return TableFilterLabelSupport.matchIntEnum(AttendanceGroupTypeEnum.values(),
                AttendanceGroupTypeEnum::code, AttendanceGroupTypeEnum::text, kw);
    }

    public static String shiftTypeLabel(String raw) {
        return TableFilterLabelSupport.intLabel(raw, AttendanceShiftTypeEnum::textOf);
    }

    public static List<String> matchShiftTypes(String kw) {
        return TableFilterLabelSupport.matchIntEnum(AttendanceShiftTypeEnum.values(),
                AttendanceShiftTypeEnum::code, AttendanceShiftTypeEnum::text, kw);
    }

    public static String confirmStatusLabel(String raw) {
        return TableFilterLabelSupport.intLabel(raw, AttendanceConfirmStatusEnum::textOf);
    }

    public static List<String> matchConfirmStatuses(String kw) {
        return TableFilterLabelSupport.matchIntEnum(AttendanceConfirmStatusEnum.values(),
                AttendanceConfirmStatusEnum::code, AttendanceConfirmStatusEnum::text, kw);
    }

    public static String boolLabel(String raw, String trueLabel, String falseLabel) {
        return COL_TRUE.equals(raw) ? trueLabel : falseLabel;
    }

    /** 注入员工作用域白名单谓词 (null = 不限)。 */
    public static void appendScope(List<String> predicates, Map<String, Object> params,
            String colExpr, String paramName, Collection<Long> scopeIds) {
        if (scopeIds != null) {
            predicates.add(colExpr + " IN (:" + paramName + ")");
            params.put(paramName, scopeIds);
        }
    }

    /** 注入单值等值谓词 (null = 不限)。 */
    public static void appendEq(List<String> predicates, Map<String, Object> params,
            String colExpr, String paramName, Object value) {
        if (value != null) {
            predicates.add(colExpr + " = :" + paramName);
            params.put(paramName, value);
        }
    }

    /** 注入 LIKE 关键词谓词 (多列 OR)。 */
    public static void appendLikeOr(List<String> predicates, Map<String, Object> params,
            String paramName, String keyword, String... colExprs) {
        String trimmed = OaTexts.trim(keyword);
        if (!OaTexts.hasText(trimmed)) {
            return;
        }
        params.put(paramName, "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        List<String> ors = new ArrayList<>();
        for (String col : colExprs) {
            ors.add("LOWER(COALESCE(" + col + ", '')) LIKE :" + paramName + " ESCAPE '\\'");
        }
        predicates.add("(" + String.join(" OR ", ors) + ")");
    }
}
