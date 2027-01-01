package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceGroupCardPointsSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤组写服务: 新增/编辑 (含成员物化差集) + 适用打卡点窄更新 (不触碰成员) + 删除守卫。
 * 目标成员 = 「指定员工 ∪ 圈定部门在册展开 (work_status≠离职)」去重;
 * 目标里任何已挂他组员工整次拒绝 (ATT-1011, 换组须先显式摘除, 见 AttendanceErrorCode 差异③);
 * 组名未删行内唯一 (ATT-1002, 编辑排除自身; DB partial unique 兜底)。
 * scope 快照列随 save 覆盖 (仅回显用), 成员真值单源 member 表 —— syncMembership 做差集增摘。
 */
@Service
@RequiredArgsConstructor
public class AttendanceGroupWriteService {

    private final AttendanceGroupMapper groupMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceMemberWriteService memberWriteService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceFactory factory;
    private final AttendancePayrollGuardValidator payrollGuard;
    private final AttendancePayrollDetachQuery payrollPort;
    private final AttendanceBaseValidator baseValidator;
    private final AttendanceGroupSelfShiftValidator selfShiftValidator;

    /** 新增/编辑合一: id 空 = 插入; 目标成员闸 → 纯净基地归属闸 → 组行落库 → 成员差集物化 → 回显组详情 */
    @Transactional
    public AttendanceGroupDetailView save(AttendanceGroupSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        AttendanceGroupEntity current = id == null ? null
                : AttendanceErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(id));
        Long shiftId = OrgIdUtils.parseOrNull(req.shiftId());
        if (shiftId == null) {
            throw AttendanceErrorCode.GROUP_SHIFT_REQUIRED.of();
        }
        AttendanceErrorCode.SHIFT_NOT_FOUND.require(calendarService.shiftById(shiftId));
        AttendanceGroupEntity entity = factory.group(req, shiftId);
        entity.setSelfShiftIds(selfShiftValidator.resolveConfig(req, current, entity));
        assertNameUnique(entity.getName(), current);
        Set<Long> target = resolveTarget(req);
        Long baseId = baseValidator.validateGroupSave(current, OrgIdUtils.parseOrNull(req.baseId()),
                factory.idSet(req.departmentIds()), target);
        entity.setBaseId(baseId);
        memberWriteService.assertBindable(target, current == null ? null : current.getId());
        if (current == null) {
            groupMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            groupMapper.updateById(entity);
        }
        memberWriteService.syncMembership(entity.getId(), target, Boolean.TRUE.equals(req.confirmDetach()));
        return queryService.groupDetail(entity.getId());
    }

    /**
     * 适用打卡点窄更新 (V298, 原 V277 让号): 只改 card_point_ids 一列, 不触碰成员/scope 快照 ——
     * 走 save 全量回传时快照不含 member/bind 挂入的人, 差集物化会误摘成员。空集 = 跟随全局。
     */
    @Transactional
    public void saveCardPoints(AttendanceGroupCardPointsSaveRequest req) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(OrgIdUtils.parseOrNull(req.id())));
        groupMapper.update(null, Wrappers.<AttendanceGroupEntity>lambdaUpdate()
                .set(AttendanceGroupEntity::getCardPointIds, factory.cardPointIdsJson(req.cardPointIds()))
                .eq(AttendanceGroupEntity::getId, group.getId()));
    }

    /** 删除守卫: 仍有在册成员不可删 (ATT-1013, 先清空成员); 出过工资单只能停用 (ATT-1107, 方案 D5); 查无 ATT-1001 */
    @Transactional
    public void delete(AttendanceIdRequest req) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (!queryService.membersOf(group.getId()).isEmpty()) {
            throw AttendanceErrorCode.GROUP_HAS_MEMBERS.of();
        }
        payrollGuard.assertNoSalaryOrders(group.getId());
        payrollPort.releaseSalaryConfig(group.getId());
        groupMapper.deleteById(group.getId());
    }

    /**
     * 目标成员集 (去重保序): 指定员工先入, 再并入圈定部门在职 (work_status 1~3, 与挂组闸
     * 同口径; 原 !=4 连 -1 待入职都收, 联动闸收口) 展开。
     * id 数字闸在 factory.idSet (ATT-1007); 存在性/在职/他组冲突由 assertBindable 统一跑。
     */
    private Set<Long> resolveTarget(AttendanceGroupSaveRequest req) {
        Set<Long> target = new LinkedHashSet<>(factory.idSet(req.employeeIds()));
        Set<Long> departments = factory.idSet(req.departmentIds());
        if (!departments.isEmpty()) {
            for (AttendanceEmployeeRefMapper.EmployeeRow row : queryService.allEmployeeRows()) {
                if (row.departmentId() != null && departments.contains(row.departmentId())
                        && row.workStatus() >= AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                        && row.workStatus() <= AttendanceConstants.EMPLOYEE_ON_DUTY_MAX) {
                    target.add(row.employeeId());
                }
            }
        }
        return target;
    }

    /** 组名未删行内唯一, 编辑排除自身 (ATT-1002) */
    private void assertNameUnique(String name, AttendanceGroupEntity self) {
        if (!OaTexts.hasText(name)) {
            return;
        }
        AttendanceGroupEntity hit = groupMapper.selectOne(Wrappers.<AttendanceGroupEntity>lambdaQuery()
                .eq(AttendanceGroupEntity::getName, name)
                .ne(self != null, AttendanceGroupEntity::getId, self == null ? null : self.getId())
                .last(OaConstants.SQL_LIMIT_ONE));
        if (hit != null) {
            throw AttendanceErrorCode.GROUP_NAME_DUPLICATE.of(name);
        }
    }
}
