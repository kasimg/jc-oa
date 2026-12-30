package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.AttendanceLeaveSchemaConstants;
import com.jc.oa.hros.attendance.AttendanceLeaveSchemaErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveSchemaMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 假期方案规则闸 (红线 I-24 多行规则外置 Validator; V348 非年假员工分配):
 * ① 年假: 每假种一条 (ATT-1067), 有效期 1/2 (ATT-1062), 年资档升序正值 (ATT-1068);
 * ② 非年假: 有效期仅 3=起止日期 (ATT-1122), 目标假种须启用且已开计余额 (ATT-1125),
 *    分配明细 (日期/年度天数/员工/到期冲突/结束日期) 委托 {@link AttendanceLeaveSchemaAssignValidator}。
 */
@Component
@RequiredArgsConstructor
public class AttendanceLeaveSchemaValidator {

    private final AttendanceLeaveSchemaMapper schemaMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceLeaveSchemaAssignValidator assignValidator;

    /** 保存前查找编辑对象 / 年假唯一冲突 (非年假允许多条) */
    public AttendanceLeaveSchemaEntity findExistingForSave(AttendanceLeaveSchemaSaveRequest req) {
        AttendanceLeaveSchemaEntity existing = findById(req.id());
        if (isAnnual(req.leaveType())) {
            requireNoOtherAnnual(existing == null ? null : existing.getId());
        }
        return existing;
    }

    /** 保存校验 + 归一化输出 (年假清空员工/日期/天数; 非年假清空年资档且 autoGrant=false) */
    public Prepared prepareSave(AttendanceLeaveSchemaSaveRequest req, AttendanceLeaveSchemaEntity existing) {
        Integer leaveType = req.leaveType();
        if (AttendanceLeaveTypeEnum.ofCode(leaveType) == null) {
            throw AttendanceErrorCode.LEAVE_TYPE_NOT_FOUND.of(leaveType);
        }
        String name = OaTexts.trim(req.name());
        if (isAnnual(leaveType)) {
            return prepareAnnual(leaveType, name, req);
        }
        if (!Integer.valueOf(AttendanceLeaveSchemaConstants.EXPIRY_DATE_RANGE).equals(req.expiryMode())) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_ASSIGN_MODE_INVALID.of();
        }
        requireBalanceEnabled(leaveType);
        AttendanceLeaveSchemaAssignValidator.AssignSpec assign =
                assignValidator.validate(req, existing, leaveType);
        return new Prepared(false, leaveType, name, AttendanceLeaveSchemaConstants.EXPIRY_DATE_RANGE,
                false, List.of(), assign.startDate(), assign.endDate(), assign.employeeIds(),
                assign.yearDays());
    }

    private Prepared prepareAnnual(Integer leaveType, String name, AttendanceLeaveSchemaSaveRequest req) {
        Integer mode = req.expiryMode();
        if (!Integer.valueOf(AttendanceConstants.EXPIRY_NATURAL_YEAR).equals(mode)
                && !Integer.valueOf(AttendanceConstants.EXPIRY_HIRE_ANNIVERSARY).equals(mode)) {
            throw AttendanceErrorCode.DAY_TYPE_INVALID.of(mode);
        }
        List<AttendanceLeaveSchemaView.SeniorityTier> tiers = parseTiers(req.seniorityTiers());
        return new Prepared(true, leaveType, name, mode, Boolean.TRUE.equals(req.autoGrant()), tiers,
                null, null, List.of(), List.of());
    }

    private AttendanceLeaveSchemaEntity findById(String rawId) {
        if (!OaTexts.hasText(OaTexts.trim(OaTexts.text(rawId)))) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        if (id == null) {
            throw AttendanceErrorCode.SCHEMA_NOT_FOUND.of();
        }
        return AttendanceErrorCode.SCHEMA_NOT_FOUND.require(schemaMapper.selectById(id));
    }

    private void requireNoOtherAnnual(Long excludeId) {
        AttendanceLeaveSchemaEntity dupe = schemaMapper.selectOne(
                Wrappers.<AttendanceLeaveSchemaEntity>lambdaQuery()
                        .eq(AttendanceLeaveSchemaEntity::getLeaveType,
                                AttendanceLeaveTypeEnum.ANNUAL.code())
                        .ne(excludeId != null, AttendanceLeaveSchemaEntity::getId, excludeId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (dupe != null) {
            throw AttendanceErrorCode.SCHEMA_DUPLICATE.of(AttendanceLeaveTypeEnum.ANNUAL.code());
        }
    }

    private void requireBalanceEnabled(Integer leaveType) {
        AttendanceLeaveTypeEntity type = leaveTypeMapper.selectOne(
                Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                        .eq(AttendanceLeaveTypeEntity::getCode, leaveType)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (type == null || !Boolean.TRUE.equals(type.getEnabled())) {
            throw AttendanceErrorCode.LEAVE_TYPE_NOT_FOUND.of(leaveType);
        }
        if (!Boolean.TRUE.equals(type.getHasBalance())) {
            throw AttendanceLeaveSchemaErrorCode.SCHEMA_BALANCE_NOT_ENABLED.of(OaTexts.text(type.getName()));
        }
    }

    /**
     * 年资档解析闸 (ATT-1068): 空配置 = 无档; 有档则 minYears 严格升序且 days > 0。
     */
    private List<AttendanceLeaveSchemaView.SeniorityTier> parseTiers(String raw) {
        List<Map<String, Object>> items = OaTexts.hasText(raw) ? OaJsonb.readList(raw) : List.of();
        List<AttendanceLeaveSchemaView.SeniorityTier> tiers = new ArrayList<>();
        int lastYears = -1;
        for (Map<String, Object> item : items) {
            int minYears = intOf(item.get(AttendanceConstants.TIER_KEY_MIN_YEARS));
            BigDecimal days = OaTexts.num(item.get(AttendanceConstants.TIER_KEY_DAYS));
            if (minYears <= lastYears || days == null || days.signum() <= 0) {
                throw AttendanceErrorCode.SCHEMA_TIERS_INVALID.of();
            }
            lastYears = minYears;
            tiers.add(new AttendanceLeaveSchemaView.SeniorityTier(minYears, days));
        }
        return tiers;
    }

    private static int intOf(Object raw) {
        return raw == null ? -1 : OaTexts.intOr(String.valueOf(raw), -1);
    }

    private static boolean isAnnual(Integer leaveType) {
        return Integer.valueOf(AttendanceLeaveTypeEnum.ANNUAL.code()).equals(leaveType);
    }

    /** 保存归一化结果 */
    public record Prepared(
            boolean annual,
            Integer leaveType,
            String name,
            Integer expiryMode,
            boolean autoGrant,
            List<AttendanceLeaveSchemaView.SeniorityTier> tiers,
            LocalDate startDate,
            LocalDate endDate,
            List<Long> employeeIds,
            List<AttendanceLeaveSchemaView.YearDays> yearDays) {
    }
}