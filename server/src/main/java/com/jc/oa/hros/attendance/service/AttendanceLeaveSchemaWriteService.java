package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveAssignView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveSchemaMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceLeaveMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.util.AttendanceSchemaTierParser;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 假期方案写服务 (V146; V373 非年假员工分配; V372 年假方案适用范围):
 * 年假 upsert = 每假种一版 + 年资档规则 + 适用范围三维 (部门/角色/人员);
 * 非年假 upsert = 同假种可多条, 起止日期 + 员工多选 + 年度天数, 落库后按「员工 × 年度」
 * 同步假期余额/流水; 删除冲回未使用余额。校验外置 Validator。
 */
@Service
@RequiredArgsConstructor
public class AttendanceLeaveSchemaWriteService {

    private final AttendanceLeaveSchemaMapper schemaMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceLeaveSchemaValidator validator;
    private final AttendanceLeaveSchemaBalanceSyncWriteService balanceSync;
    private final AttendanceEmployeeSource employeeSource;

    /** upsert: 查旧/唯一闸 → 校验归一 → 落库 → 余额同步 → 回显 */
    @Transactional
    public AttendanceLeaveSchemaView save(AttendanceLeaveSchemaSaveRequest req) {
        AttendanceLeaveSchemaEntity existing = validator.findExistingForSave(req);
        AttendanceLeaveSchemaBalanceSyncWriteService.Snapshot before = balanceSync.snapshotOf(existing);
        AttendanceLeaveSchemaValidator.Prepared prepared = validator.prepareSave(req, existing);
        boolean isNew = existing == null;
        AttendanceLeaveSchemaEntity entity = isNew ? new AttendanceLeaveSchemaEntity() : existing;
        apply(entity, req, prepared, isNew);
        if (isNew) {
            schemaMapper.insert(entity);
        } else {
            schemaMapper.updateById(entity);
        }
        balanceSync.sync(before, balanceSync.snapshotOf(entity));
        return viewOf(entity.getId());
    }

    private void apply(AttendanceLeaveSchemaEntity entity, AttendanceLeaveSchemaSaveRequest req,
            AttendanceLeaveSchemaValidator.Prepared prepared, boolean isNew) {
        entity.setLeaveType(prepared.leaveType());
        entity.setName(prepared.name());
        entity.setExpiryMode(prepared.expiryMode());
        entity.setAutoGrant(prepared.autoGrant());
        entity.setSeniorityTiers(OaJsonb.write(prepared.tiers()));
        entity.setStartDate(prepared.startDate());
        entity.setEndDate(prepared.endDate());
        entity.setEmployeeIds(OaJsonb.write(prepared.employeeIds()));
        entity.setYearDays(OaJsonb.write(prepared.yearDays()));
        entity.setPriority(req.priority() == null ? 100 : req.priority());
        entity.setEnabled(req.enabled() == null || req.enabled());
        applyAssign(entity, req, isNew);
    }

    /**
     * 适用范围落库 (V372): 仅年假方案 (leaveType=5) 生效; 其余假种强制置空并忽略传入分配。
     * 年假: 三维任一字段非 null = 本次显式保存 (空数组 = 全员); 三维全未传 (旧客户端) 时
     * 编辑保留库内原值, 新增落全员空三维。
     */
    private static void applyAssign(AttendanceLeaveSchemaEntity entity,
            AttendanceLeaveSchemaSaveRequest req, boolean isNew) {
        if (!Integer.valueOf(AttendanceLeaveTypeEnum.ANNUAL.code()).equals(entity.getLeaveType())) {
            entity.setAssign(OaJsonb.write(AttendanceLeaveAssignView.empty()));
            return;
        }
        if (!isScopeProvided(req)) {
            if (isNew) {
                entity.setAssign(OaJsonb.write(AttendanceLeaveAssignView.empty()));
            }
            return;
        }
        entity.setAssign(OaJsonb.write(new AttendanceLeaveAssignView(
                idsOf(req.deptIds()), idsOf(req.userIds()), idsOf(req.roleIds()))));
    }

    private static boolean isScopeProvided(AttendanceLeaveSchemaSaveRequest req) {
        return req.deptIds() != null || req.userIds() != null || req.roleIds() != null;
    }

    /** id 列表规整: null → 空, 去 null 去重保序 (不存在 id 容忍, 匹配侧永不命中) */
    private static List<Long> idsOf(List<Long> raw) {
        return raw == null ? List.of()
                : raw.stream().filter(Objects::nonNull).distinct().toList();
    }

    /** 删除 (软删; 非年假方案先冲回未使用余额并写流水) */
    @Transactional
    public void delete(String rawId) {
        AttendanceLeaveSchemaEntity schema = AttendanceErrorCode.SCHEMA_NOT_FOUND
                .require(schemaMapper.selectById(OrgIdUtils.parseOrNull(rawId)));
        balanceSync.revokeAll(schema);
        schemaMapper.deleteById(schema.getId());
    }

    private AttendanceLeaveSchemaView viewOf(Long id) {
        AttendanceLeaveSchemaEntity saved = schemaMapper.selectById(id);
        return AttendanceLeaveMapping.leaveSchemaView(saved,
                AttendanceSchemaTierParser.parse(saved.getSeniorityTiers()),
                employeeNamesById(), leaveTypeTextOf(saved.getLeaveType()));
    }

    /** 假种词面: 现字典未删行名优先 (码位复用/改名不残留旧名), 字典缺席回落枚举快照 */
    private String leaveTypeTextOf(Integer code) {
        AttendanceLeaveTypeEntity type = leaveTypeMapper.selectOne(
                Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                        .eq(AttendanceLeaveTypeEntity::getCode, code)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return type == null ? AttendanceLeaveTypeEnum.textOf(code)
                : OaTexts.text(type.getName());
    }

    private Map<Long, String> employeeNamesById() {
        return employeeSource.activeEmployees().stream().collect(
                Collectors.toMap(r -> r.employeeId(), r -> r.empName(), (a, b) -> a));
    }
}