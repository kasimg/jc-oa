package com.jc.oa.hros.personnel.service;

import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.system.sysadmin.service.SysAccountLinkWriteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 员工登录账号停启单源 (审批完结联动刀 2026-11-04): 离职终态 (confirm/日巡转出) 停账号,
 * 撤销离职/放弃离职恢复 —— 本类只做「员工 → 桥接账号」定位, sys_user 写与会话清理
 * 单源在 system 域 SysUserStatusWriteService, 经账号联动窄窗口 {@link SysAccountLinkWriteService} 调用
 * (总纲 19b/19d: 人事域不触碰 SysUserMapper, 不整类注入 system 服务; 2026-11-07 清欠期④)。未绑定账号 (sys_user_id 空) = 跳过; 桥接账号已删 = 抛 SYS-0106
 * 随调用方回滚 (强一致口径, 数据异常不该静默)。
 * 事务语义: 无自注解, 恒 join 调用方事务 (confirm/sweep/回写 handler 均同事务)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonnelAccountStatusService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final SysAccountLinkWriteService accountLinkService;

    /** 离职终态停账号 (status=1 + 清在途会话, 即时生效); 未绑定账号跳过 */
    public void disableOnLeave(Long employeeId) {
        Long sysUserId = sysUserIdOf(employeeId);
        if (sysUserId == null) {
            return;
        }
        accountLinkService.disableUser(sysUserId);
        log.info(PersonnelFlowTexts.LOG_ACCOUNT_DISABLE, employeeId);
    }

    /** 离职撤销/放弃恢复账号 (status=0, 幂等); 未绑定账号跳过 */
    public void enableOnRestore(Long employeeId) {
        Long sysUserId = sysUserIdOf(employeeId);
        if (sysUserId == null) {
            return;
        }
        accountLinkService.enableUser(sysUserId);
        log.info(PersonnelFlowTexts.LOG_ACCOUNT_ENABLE, employeeId);
    }

    /** 员工桥接账号 id (未绑定 = null) */
    private Long sysUserIdOf(Long employeeId) {
        PersonnelEmployeeEntity employee = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeMapper.selectById(employeeId));
        if (employee.getSysUserId() == null) {
            log.info(PersonnelFlowTexts.LOG_ACCOUNT_NO_BINDING, employeeId);
            return null;
        }
        return employee.getSysUserId();
    }
}
