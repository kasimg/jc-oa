package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.payroll.entity.PayrollOpLogEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.mapper.PayrollOpLogMapper;
import com.jc.oa.common.base.OaTexts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪酬操作记录写服务 (V150; 业务面留痕单源): 域内各写服务成功路径调用 {@link #record}。
 * 只插不改不删; 与业务同事务 (留痕随写成败一体, 不另起事务 —— 回滚时留痕一并回滚,
 * 「操作记录只记落地的变更」口径)。划界: sys_op_log = HTTP 写面 (OpLogAspect), 本表 = 模块页数据面。
 */
@Service
@RequiredArgsConstructor
public class PayrollOpLogWriteService {

    private final PayrollOpLogMapper opLogMapper;

    /** 落一条操作记录 (operator 会话取, 禁前端传; target 对象名快照由调用方给动作时点值) */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(PayrollOpModuleEnum module, PayrollOpActionEnum action,
            String target, String detail) {
        PayrollOpLogEntity log = new PayrollOpLogEntity();
        log.setZone(PayrollZoneHolder.current().code());
        log.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        log.setModule(module.code());
        log.setAction(action.code());
        log.setTarget(OaTexts.text(target));
        log.setDetail(OaTexts.text(detail));
        log.setOperatorId(ActorUtils.idOrNull());
        log.setOperatorName(ActorUtils.nicknameOrEmpty());
        opLogMapper.insert(log);
    }
}
