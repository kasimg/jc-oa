package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.service.OrgDepartmentEmployeeNotifier;
import com.jc.oa.hros.org.service.OrgDepartmentMergeNotifier;
import com.jc.oa.hros.org.service.OrgFactHandler;
import com.jc.oa.hros.org.service.OrgPositionMergeNotifier;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.ConfirmEntryRequest;
import com.jc.oa.hros.personnel.dto.EmployeeSaveRequest;
import com.jc.oa.hros.personnel.dto.EmployeeView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.system.sysadmin.service.SysAccountLinkWriteService;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工写服务: 主档新增/编辑 (状态列不随 save 变)、确认入职 (-1→1/2)、
 * 任职段与人事动态留痕。转正族归 {@link PersonnelFormalWriteService},
 * 删除/还原/30 天清理归 {@link PersonnelLifecycleWriteService}。
 * 状态机口径全部来自写侧探测台账 (recon/probe/personnel-probe.jsonl):
 * 试用期入职才产生「试用」, probation=0 确认入职直接转正式并回填转正日期。
 * 有意偏离原站: 未来入职日期确认原站静默 no-op → 本仓 PER-1006 显式报错。
 * 组织事实承接 (2026-11-06 事件统一刀): 实现 {@link OrgFactHandler} 登记进组织域分发器,
 * 替代原 @EventListener 广播监听 —— 同事务语义不变, 承接失败合并/调动整体回滚。
 */
@Service
@RequiredArgsConstructor
public class PersonnelEmployeeWriteService implements OrgFactHandler {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmployeeQueryService queryService;
    private final PersonnelFactory factory;
    private final PersonnelFlowRecordWriter flowWriter;
    private final PersonnelEmployeeValidator employeeValidator;
    private final SysAccountLinkWriteService accountLinkService;

    /** 新增/编辑合一: id 空 = 插入 (work_status=-1); 回读单行视图 */
    @Transactional
    public EmployeeView save(EmployeeSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        PersonnelEmployeeEntity current = id == null ? null
                : PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(queryService.findOrNull(id));
        employeeValidator.checkEmpNoUnique(req.empNo(), current);
        PersonnelEmployeeEntity entity = factory.employee(req,
                resolveDepartment(req.departmentId()), resolvePosition(req.positionId()));
        if (current == null) {
            entity.setWorkStatus(WorkStatusEnum.NOT_FILLED.code());
            employeeMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            // 状态/转正日期只随单据动作流转, save 原样带回 (禁经编辑接口偷改状态机)
            entity.setWorkStatus(current.getWorkStatus());
            entity.setFormalDt(current.getFormalDt());
            entity.setEntrySource(current.getEntrySource());
            // 用工性质未随本次 save 传 = 保持原值 (factory 的新建档默认全职只对新行生效)
            if (req.workType() == null) {
                entity.setWorkType(current.getWorkType());
            }
            employeeMapper.updateById(entity);
        }
        applyAgeOverride(entity.getId(), req);
        return queryService.toView(PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(entity.getId())));
    }

    /** 工龄/司龄手改列: 键 null = 不改; 空白 = 清覆写恢复自动; 非空 = 手改冻结 (显式 set 才能清 NULL) */
    private void applyAgeOverride(Long employeeId, EmployeeSaveRequest req) {
        if (req.workAge() == null && req.serviceAge() == null) {
            return;
        }
        LambdaUpdateWrapper<PersonnelEmployeeEntity> wrapper = Wrappers.lambdaUpdate();
        wrapper.eq(PersonnelEmployeeEntity::getId, employeeId);
        boolean hasAge = false;
        if (req.workAge() != null) {
            wrapper.set(PersonnelEmployeeEntity::getWorkAgeManual, OaTexts.blankToNull(req.workAge()));
            hasAge = true;
        }
        if (req.serviceAge() != null) {
            wrapper.set(PersonnelEmployeeEntity::getServiceAgeManual,
                    OaTexts.blankToNull(req.serviceAge()));
            hasAge = true;
        }
        if (hasAge) {
            employeeMapper.update(factory.auditRow(), wrapper);
        }
    }

    /**
     * 确认入职: 仅 -1 可确认; probation 必填 0~6。
     * probation>0 → 1 试用; probation=0 → 2 正式且 formal_dt=hire_date
     * (探测证实「试用期入职才产生试用」与 0 试用期直接转正式)。
     * hire_date 晚于当天 = PER-1006 显式拒 (原站此处返回成功却静默不生效, 有意偏离)。
     */
    @Transactional
    public EmployeeView confirmEntry(ConfirmEntryRequest req) {
        PersonnelEmployeeEntity e = requireEmployee(req.id());
        employeeValidator.checkStatusIs(e, WorkStatusEnum.NOT_FILLED);
        factory.assertProbation(req.probationMonths(), true);
        LocalDate hireDate = factory.requireDate(req.hireDate());
        employeeValidator.checkHireDateNotFuture(hireDate);
        Long oldPostId = e.getPositionId();
        applyEntryJobFields(e, req);
        e.setHireDate(hireDate);
        e.setProbationMonths(req.probationMonths());
        if (req.probationMonths() == 0) {
            e.setWorkStatus(WorkStatusEnum.FORMAL.code());
            e.setFormalDt(hireDate);
        } else {
            e.setWorkStatus(WorkStatusEnum.PROBATION.code());
        }
        employeeMapper.updateById(e);
        // 刀2 联动 (2026-11-01): 入职段直改岗位后按新岗位换绑角色 (待入职多无账号 → 只记日志行)
        Long entryPost = OaTexts.hasText(req.positionId())
                ? OrgIdUtils.parseOrNull(req.positionId()) : null;
        if (entryPost != null && !Objects.equals(entryPost, oldPostId)) {
            accountLinkService.syncPostChanged(e.getSysUserId(), e.getId(), entryPost,
                    PersonnelConstants.POST_ROLE_SOURCE_ENTRY);
        }
        flowWriter.openCareer(e, PersonnelConstants.CAREER_ENTRY, hireDate, null);
        flowWriter.history(e.getId(), String.format(PersonnelFlowTexts.HISTORY_ENTRY,
                OaTexts.text(e.getEmpName()), OaTime.DATE.format(hireDate)), null);
        return queryService.toView(e);
    }

    /**
     * 办理入职岗位信息段 (P2, 全部可空 = 保持建档值): 传了才写回主档, 引用存在性闸
     * 对齐编辑表单口径 (部门/岗位 PER-1010/1011 走 org mapper, 职级/工作地点 PER-1111/1112 走 RefMapper)。
     * 写回先于 openCareer —— 入职段快照落办理后的口径。
     */
    private void applyEntryJobFields(PersonnelEmployeeEntity e, ConfirmEntryRequest req) {
        if (OaTexts.hasText(req.departmentId())) {
            Long deptId = OrgIdUtils.parseOrNull(req.departmentId());
            employeeValidator.checkDepartmentRef(deptId);
            e.setDepartmentId(deptId);
        }
        if (OaTexts.hasText(req.positionId())) {
            Long posId = OrgIdUtils.parseOrNull(req.positionId());
            employeeValidator.checkPositionRef(posId);
            e.setPositionId(posId);
        }
        if (OaTexts.hasText(req.jobLevelId())) {
            Long levelId = OrgIdUtils.parseOrNull(req.jobLevelId());
            employeeValidator.checkJobLevelRef(levelId);
            e.setJobLevelId(levelId);
        }
        if (OaTexts.hasText(req.workPlaceId())) {
            Long placeId = OrgIdUtils.parseOrNull(req.workPlaceId());
            employeeValidator.checkWorkPlaceRef(placeId);
            e.setWorkPlaceId(placeId);
        }
        if (req.workType() != null) {
            factory.assertWorkType(req.workType());
            e.setWorkType(req.workType());
        }
    }

    /**
     * 部门合并事实: 只把源部门在职员工 (试用/正式/待离职) 改挂到目标部门。
     * 员工表归人事域写, 组织域只发事实 (分发器同事务直调) —— 跨域合并不反向依赖人事写服务。
     */
    @Override
    @Transactional
    public void onDepartmentMerged(OrgDepartmentMergeNotifier.DepartmentMerged fact) {
        employeeMapper.update(null, Wrappers.<PersonnelEmployeeEntity>lambdaUpdate()
                .eq(PersonnelEmployeeEntity::getDepartmentId, fact.srcId())
                .in(PersonnelEmployeeEntity::getWorkStatus,
                        WorkStatusEnum.PROBATION.code(), WorkStatusEnum.FORMAL.code(),
                        WorkStatusEnum.PRE_LEAVE.code())
                .set(PersonnelEmployeeEntity::getDepartmentId, fact.destId()));
    }

    /**
     * 部门员工批量调动事实: 只迁在职 (试用/正式/待离职) 员工到目标部门;
     * 与部门合并同事务, 改挂失败则调动端点整体回滚。
     */
    @Override
    @Transactional
    public void onDepartmentEmployeesMoved(
            OrgDepartmentEmployeeNotifier.DepartmentEmployeesMoved fact) {
        if (fact.empIds().isEmpty()) {
            return;
        }
        employeeMapper.update(null, Wrappers.<PersonnelEmployeeEntity>lambdaUpdate()
                .in(PersonnelEmployeeEntity::getId, fact.empIds())
                .in(PersonnelEmployeeEntity::getWorkStatus,
                        WorkStatusEnum.PROBATION.code(), WorkStatusEnum.FORMAL.code(),
                        WorkStatusEnum.PRE_LEAVE.code())
                .set(PersonnelEmployeeEntity::getDepartmentId, fact.destId()));
    }

    /**
     * 岗位合并事实: 源岗位对外消失, 其全部未删员工 (含待入职/已离职) 改挂目标岗位。
     * 与部门合并只迁在职不同 —— 源岗位随后逻辑删, 保留旧 position_id 会成为悬空引用。
     * 分发器同事务直调, 员工改挂失败则合并整体回滚。
     */
    @Override
    @Transactional
    public void onJobTitleMerged(OrgPositionMergeNotifier.JobTitleMerged fact) {
        // 改挂前抓受影响员工 (含 sys_user_id), 改挂后逐人联动 (刀2; 无映射保持现状不动)
        List<PersonnelEmployeeEntity> affected = employeeMapper.selectList(
                Wrappers.<PersonnelEmployeeEntity>lambdaQuery()
                        .eq(PersonnelEmployeeEntity::getPositionId, fact.srcId()));
        employeeMapper.update(null, Wrappers.<PersonnelEmployeeEntity>lambdaUpdate()
                .eq(PersonnelEmployeeEntity::getPositionId, fact.srcId())
                .set(PersonnelEmployeeEntity::getPositionId, fact.destId()));
        for (PersonnelEmployeeEntity e : affected) {
            accountLinkService.syncPostChanged(e.getSysUserId(), e.getId(), fact.destId(),
                    PersonnelConstants.POST_ROLE_SOURCE_MERGE);
        }
    }

    /** 取行 + 查无闸 (id 非数字与查无同码 PER-1001, 照 OrgDepartmentWriteService 手法) */
    private PersonnelEmployeeEntity requireEmployee(String rawId) {
        return PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                queryService.findOrNull(OrgIdUtils.parseOrNull(rawId)));
    }

    /** 部门引用解析: 未传 = 不挂; 传了 (含非数字/查无) 一律 PER-1010 —— 写侧引用必须真存在 */
    private Long resolveDepartment(String rawId) {
        if (!OaTexts.hasText(rawId)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        employeeValidator.checkDepartmentRef(id);
        return id;
    }

    /** 岗位引用解析 (同 PER-1011 口径) */
    private Long resolvePosition(String rawId) {
        if (!OaTexts.hasText(rawId)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(rawId);
        employeeValidator.checkPositionRef(id);
        return id;
    }
}
