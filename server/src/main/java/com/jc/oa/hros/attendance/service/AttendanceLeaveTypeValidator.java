package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceApprovalRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveSchemaMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 假种字典规则闸 (2026-12-23 假种人事维护刀; 红线 I-24 多行规则外置 Validator):
 * ① 名称未删行内全局唯一 (新增/改名/保存共用 ATT-1118);
 * ② 删除白名单仅 9/10/11/12/14 (ATT-1119);
 * ③ 删除保护: 未删业务/配置引用任一类命中即拒并列出类别 (ATT-1120) ——
 *    请假单 (顶层 leave_type + 自定义单 ext.ctrls leaveType)、余额/流水、日结、月报 leave_breakdown、
 *    假期方案、审批路由 leave_types、审批流程定义树 leaveType 条件; 软删行不算引用。
 */
@Component
@RequiredArgsConstructor
public class AttendanceLeaveTypeValidator {

    private static final String KEY_DIM = "dim";
    private static final String KEY_VALUES = "values";
    private static final String DIM_LEAVE_TYPE = "leaveType";
    private static final String TEXT_FORM = "请假单";
    private static final String TEXT_BALANCE = "假期余额";
    private static final String TEXT_BALANCE_LOG = "余额流水";
    private static final String TEXT_DAILY = "考勤日结";
    private static final String TEXT_MONTHLY = "考勤月报";
    private static final String TEXT_SCHEMA = "假期方案";
    private static final String TEXT_ROUTE = "审批路由";
    private static final String TEXT_FLOW = "审批流程";
    private static final String JOIN_SEP = "、";

    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceLeaveBalanceMapper balanceMapper;
    private final AttendanceLeaveBalanceLogMapper balanceLogMapper;
    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceLeaveSchemaMapper schemaMapper;
    private final AttendanceApprovalRefMapper approvalRefMapper;

    /** 假种名称未删行内唯一 (编辑排除自身码位) */
    public void requireUniqueName(String name, Integer excludeCode) {
        AttendanceLeaveTypeEntity hit = leaveTypeMapper.selectOne(
                Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                        .eq(AttendanceLeaveTypeEntity::getName, name)
                        .ne(excludeCode != null, AttendanceLeaveTypeEntity::getCode, excludeCode)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw AttendanceErrorCode.LEAVE_TYPE_NAME_DUPLICATE.of(name);
        }
    }

    /** 删除门禁: 白名单 → 全引用保护 (有引用列出类别拒) */
    public void requireDeletable(AttendanceLeaveTypeEntity row) {
        if (!AttendanceConstants.LEAVE_TYPE_DELETABLE_CODES.contains(row.getCode())) {
            throw AttendanceErrorCode.LEAVE_TYPE_NOT_DELETABLE.of(row.getName());
        }
        List<String> refs = referenceCategories(row.getCode());
        if (!refs.isEmpty()) {
            throw AttendanceErrorCode.LEAVE_TYPE_IN_USE.of(row.getName(), String.join(JOIN_SEP, refs));
        }
    }

    /** 引用类别并集 (考勤域自有表 + 审批域只读投影) */
    private List<String> referenceCategories(Integer code) {
        List<String> refs = new ArrayList<>();
        refs.addAll(attendanceReferences(code));
        refs.addAll(approvalReferences(code));
        return refs;
    }

    private List<String> attendanceReferences(Integer code) {
        List<String> refs = new ArrayList<>();
        if (balanceMapper.selectCount(Wrappers.<AttendanceLeaveBalanceEntity>lambdaQuery()
                .eq(AttendanceLeaveBalanceEntity::getLeaveType, code)) > 0) {
            refs.add(TEXT_BALANCE);
        }
        if (balanceLogMapper.selectCount(Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                .eq(AttendanceLeaveBalanceLogEntity::getLeaveType, code)) > 0) {
            refs.add(TEXT_BALANCE_LOG);
        }
        if (dailyMapper.selectCount(Wrappers.<AttendanceDailyEntity>lambdaQuery()
                .eq(AttendanceDailyEntity::getLeaveType, code)) > 0) {
            refs.add(TEXT_DAILY);
        }
        if (monthlyMapper.countByLeaveBreakdownType(code) > 0) {
            refs.add(TEXT_MONTHLY);
        }
        if (schemaMapper.selectCount(Wrappers.<AttendanceLeaveSchemaEntity>lambdaQuery()
                .eq(AttendanceLeaveSchemaEntity::getLeaveType, code)) > 0) {
            refs.add(TEXT_SCHEMA);
        }
        return refs;
    }

    private List<String> approvalReferences(Integer code) {
        List<String> refs = new ArrayList<>();
        if (!approvalRefMapper.formIdsByLeaveType(code).isEmpty()
                || !approvalRefMapper.customFormIdsByLeaveType(code).isEmpty()) {
            refs.add(TEXT_FORM);
        }
        if (!approvalRefMapper.routeIdsByLeaveType(code).isEmpty()) {
            refs.add(TEXT_ROUTE);
        }
        if (flowDefReferences(code)) {
            refs.add(TEXT_FLOW);
        }
        return refs;
    }

    /** 流程定义树中是否存在 dim=leaveType 且 values 含该假种码的条件 */
    private boolean flowDefReferences(Integer code) {
        String codeText = String.valueOf(code);
        for (AttendanceApprovalRefMapper.FlowDefTreeRow row : approvalRefMapper.flowDefTreesWithLeaveType()) {
            if (containsLeaveType(row.tree(), codeText)) {
                return true;
            }
        }
        return false;
    }

    private boolean containsLeaveType(String tree, String codeText) {
        for (Object item : OaJsonb.readAnyList(tree)) {
            if (nodeContainsLeaveType(item, codeText)) {
                return true;
            }
        }
        return false;
    }

    private boolean nodeContainsLeaveType(Object node, String codeText) {
        if (node instanceof Map<?, ?> map) {
            if (DIM_LEAVE_TYPE.equals(map.get(KEY_DIM))
                    && valuesContain(map.get(KEY_VALUES), codeText)) {
                return true;
            }
            for (Object value : map.values()) {
                if (nodeContainsLeaveType(value, codeText)) {
                    return true;
                }
            }
            return false;
        }
        if (node instanceof List<?> list) {
            for (Object value : list) {
                if (nodeContainsLeaveType(value, codeText)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean valuesContain(Object values, String codeText) {
        if (!(values instanceof List<?> list)) {
            return false;
        }
        for (Object value : list) {
            if (codeText.equals(String.valueOf(value))) {
                return true;
            }
        }
        return false;
    }
}