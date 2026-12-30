package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelDetailTexts;
import com.jc.oa.hros.personnel.dto.AccountBindRequest;
import com.jc.oa.hros.personnel.dto.AccountCandidatesView;
import com.jc.oa.hros.personnel.dto.AccountCandidatesView.AccountOptionView;
import com.jc.oa.hros.personnel.dto.AccountUnbindRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelAccountRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.system.sysadmin.service.SysAccountLinkWriteService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 登录账号绑定写服务 (2026-11-01 缺陷 F8): 员工档案 ↔ 系统账号 关联列
 * hros_employee.sys_user_id 的唯一写入口 (此前只能改库)。
 * 绑定 = 校验 (在册员工 + 启用内部账号 + 未被他人关联) → 落 sys_user_id (一人一账号,
 * 部分唯一索引 uk_hros_employee_sys_user 兜底); 解绑 = 清列 (幂等);
 * 候选 = 未被任何在册员工关联的内部启用账号。
 */
@Service
@RequiredArgsConstructor
public class PersonnelAccountBindWriteService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelAccountRefMapper accountRefMapper;
    private final PersonnelAccountBindValidator validator;
    private final SysAccountLinkWriteService accountLinkService;

    /** 绑定: 目标账号回落显名 (回显用), 校验闸在 validator */
    @Transactional
    public String bind(AccountBindRequest req) {
        PersonnelEmployeeEntity employee = validator.checkEmployeeBindable(req.employeeId());
        String username = validator.checkBindTarget(employee, req.userId());
        PersonnelEmployeeEntity patch = new PersonnelEmployeeEntity();
        patch.setId(employee.getId());
        patch.setSysUserId(req.userId());
        employeeMapper.updateById(patch);
        // 刀2 联动 (2026-11-01): 绑号按岗位带上角色 (设计点 5「建号时带上角色」的补位钩子) ——
        // 有映射且账号当前角色不同即换绑, 无映射保持现状
        accountLinkService.syncPostChanged(req.userId(), employee.getId(),
                employee.getPositionId(), PersonnelConstants.POST_ROLE_SOURCE_BIND);
        return OaTexts.text(username);
    }

    /** 解绑: 清 sys_user_id (updateById 忽略 null 列, 显式 set null; 幂等 —— 未关联再解绑无副作用) */
    @Transactional
    public void unbind(AccountUnbindRequest req) {
        validator.checkEmployeeBindable(req.employeeId());
        employeeMapper.update(null, Wrappers.<PersonnelEmployeeEntity>lambdaUpdate()
                .eq(PersonnelEmployeeEntity::getId, req.employeeId())
                .set(PersonnelEmployeeEntity::getSysUserId, null));
    }

    /** 候选账号: 未被任何在册员工关联的内部启用账号 (登录名升序, 上限常量) */
    @Transactional(readOnly = true)
    public AccountCandidatesView candidates() {
        List<AccountOptionView> rows = accountRefMapper
                .unbindCandidates(PersonnelDetailTexts.ACCOUNT_CANDIDATE_LIMIT).stream()
                .map(r -> new AccountOptionView(r.id(), r.username(), r.nickname()))
                .toList();
        return new AccountCandidatesView(rows);
    }
}
