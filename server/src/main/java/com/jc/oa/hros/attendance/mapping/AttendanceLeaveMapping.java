package com.jc.oa.hros.attendance.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceLeaveSchemaConstants;
import com.jc.oa.hros.attendance.dto.AttendanceBalanceAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveAssignView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceLogView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.enums.AttendanceBalanceChangeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.util.AttendanceSchemaAssignParser;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 假期管理树读映射单源 (V146 拆分自 AttendanceMapping, 防单类超 300 行;
 * 红线 E20 纯函数单向 entity→view, 跨表反查参数化传入)。
 */
public final class AttendanceLeaveMapping {

    private AttendanceLeaveMapping() {
    }

    /** 假种字典行视图 (V146; 码位词面直出; V200 最小申请单位随行; V208 规则参数 JSON 直出) */
    public static AttendanceLeaveTypeView leaveTypeView(AttendanceLeaveTypeEntity t) {
        return new AttendanceLeaveTypeView(t.getCode(), OaTexts.text(t.getName()),
                Boolean.TRUE.equals(t.getHasSalary()), Boolean.TRUE.equals(t.getHasBalance()),
                t.getUnit(), OaTexts.text(t.getColor()), t.getSortOrder(),
                Boolean.TRUE.equals(t.getIsDefault()), Boolean.TRUE.equals(t.getEnabled()),
                t.getMinMinutes(), t.getExt());
    }

    /** 假期方案行视图 (V146; 年资档/非年假员工分配/年假适用范围三维, 脏项容错跳过) */
    public static AttendanceLeaveSchemaView leaveSchemaView(AttendanceLeaveSchemaEntity s,
            List<AttendanceLeaveSchemaView.SeniorityTier> tiers, Map<Long, String> employeeNames,
            String leaveTypeText) {
        Integer mode = s.getExpiryMode();
        String typeText = OaTexts.hasText(leaveTypeText) ? leaveTypeText
                : AttendanceLeaveTypeEnum.textOf(s.getLeaveType());
        List<Long> employeeIds = AttendanceSchemaAssignParser.parseEmployeeIds(s.getEmployeeIds());
        List<String> names = employeeIds.stream()
                .map(id -> employeeNames.getOrDefault(id, OaTexts.text(id))).toList();
        List<AttendanceLeaveSchemaView.YearDays> yearDays =
                AttendanceSchemaAssignParser.parseYearDays(s.getYearDays());
        BigDecimal daysTotal = yearDays.stream().map(AttendanceLeaveSchemaView.YearDays::days)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new AttendanceLeaveSchemaView(s.getId(), s.getLeaveType(), typeText,
                OaTexts.text(s.getName()), mode, expiryModeText(mode),
                Boolean.TRUE.equals(s.getAutoGrant()), tiers, employeeIds, names,
                dateText(s.getStartDate()), dateText(s.getEndDate()), yearDays, daysTotal,
                s.getPriority(), Boolean.TRUE.equals(s.getEnabled()), assign(s.getAssign()));
    }

    /** 假种词面: 表字典现值优先 (码位复用/改名后取当前名), 字典缺席回落枚举快照 */
    public static String leaveTypeTextOf(Integer code, Map<Integer, String> typeTexts) {
        String name = code == null ? null : typeTexts.get(code);
        return OaTexts.hasText(name) ? name : AttendanceLeaveTypeEnum.textOf(code);
    }

    /** 适用范围 JSONB → 具名视图 (null/空 → 全员适用; 坏值容错折空, 展示位不炸) */
    public static AttendanceLeaveAssignView assign(String raw) {
        AttendanceLeaveAssignView view = OaJsonb.readOrNull(raw, AttendanceLeaveAssignView.class);
        return view == null ? AttendanceLeaveAssignView.empty() : view.compact();
    }

    private static String expiryModeText(Integer mode) {
        if (Integer.valueOf(AttendanceConstants.EXPIRY_HIRE_ANNIVERSARY).equals(mode)) {
            return AttendanceConstants.TEXT_EXPIRY_ANNIVERSARY;
        }
        return Integer.valueOf(AttendanceLeaveSchemaConstants.EXPIRY_DATE_RANGE).equals(mode)
                ? AttendanceLeaveSchemaConstants.TEXT_EXPIRY_DATE_RANGE
                : AttendanceConstants.TEXT_EXPIRY_NATURAL;
    }

    private static String dateText(LocalDate date) {
        return date == null ? null : date.format(OaTime.DATE);
    }

    /** 余额流水行视图 (V146; 人名/假种词面由调用方带入; V201 minutes 调休分钟账随行) */
    public static AttendanceLeaveBalanceLogView balanceLogView(
            AttendanceLeaveBalanceLogEntity l, String employeeName, String leaveTypeText) {
        return new AttendanceLeaveBalanceLogView(l.getId(), l.getEmployeeId(),
                OaTexts.text(employeeName), l.getLeaveType(), leaveTypeText, l.getStatYear(),
                l.getChangeType(),
                AttendanceBalanceChangeEnum.textOf(l.getChangeType()), l.getDays(),
                l.getBalanceAfter(), l.getSourceFormId(), OaTexts.text(l.getRemark()),
                dateTime(l.getCreatedAt()), l.getMinutes(), attachmentsOf(l.getAttachments()));
    }

    /** 流水附件 JSONB → 引用列表 (空/脏 JSON 折 null, 展示位不炸) */
    private static List<AttendanceBalanceAdjustRequest.BalanceAttachment> attachmentsOf(String json) {
        if (!OaTexts.hasText(json)) {
            return null;
        }
        try {
            List<AttendanceBalanceAdjustRequest.BalanceAttachment> rows =
                    OaJsonb.readList(json, AttendanceBalanceAdjustRequest.BalanceAttachment.class);
            return rows.isEmpty() ? null : rows;
        } catch (RuntimeException e) {
            // swallow-ok: 附件 JSONB 反序列化容错, 脏 JSON 折 null 展示位不炸
            return null;
        }
    }

    /** JSONB 假种快照 → 数值列表 (假种条件回显) */
    public static List<Integer> leaveTypes(String json) {
        List<Integer> types = new ArrayList<>();
        for (String raw : OaJsonb.readStrList(OaTexts.text(json))) {
            Integer type = OaTexts.intOr(OaTexts.trim(raw), null);
            if (type != null) {
                types.add(type);
            }
        }
        return types;
    }

    /** 日期时间出 yyyy-MM-dd HH:mm:ss (空折空串) */
    private static String dateTime(LocalDateTime value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE_TIME);
    }
}