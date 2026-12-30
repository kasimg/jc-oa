package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEditLogEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyEditSourceEnum;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyEditLogMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪资行级编辑留痕写服务 (C-2 贴片刀 V240; 业务面留痕单源): 值变即落痕不抵消 ——
 * 改回原值也是两条记录, 来回痕迹即审计价值 (定案 15)。只插不改不删; 与业务同事务
 * (Propagation.MANDATORY, 照 {@link PayrollOpLogWriteService} 口径: 回滚时留痕一并回滚,
 * 「留痕只记落地的变更」)。划界: 本表 = 行级结构化痕 (格级 ▲ 历史浮层消费),
 * hros_sal_op_log = 模块操作记录页词面层。
 */
@Service
@RequiredArgsConstructor
public class PayrollMonthlyEditLogWriteService {

    private final PayrollMonthlyEditLogMapper mapper;

    /** 落一条行级编辑留痕 (操作人快照会话取; reason 只 revert 语义有值) */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(PayrollMonthlyEntity monthly, Column column, BigDecimal oldAmount,
            BigDecimal newAmount, PayrollMonthlyEditSourceEnum source, String reason) {
        PayrollMonthlyEditLogEntity log = new PayrollMonthlyEditLogEntity();
        log.setZone(PayrollZoneHolder.current().code());
        log.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        log.setMonthlyId(monthly.getId());
        log.setEmployeeId(monthly.getEmployeeId());
        log.setItemId(column.itemId());
        log.setItemName(column.itemName());
        log.setValueKind(column.valueKind());
        log.setOldAmount(oldAmount);
        log.setNewAmount(newAmount);
        log.setSource(source.code());
        log.setReason(OaTexts.blankToNull(reason));
        log.setOperatorName(ActorUtils.nicknameOrEmpty());
        mapper.insert(log);
    }

    /**
     * 重算冲销 (定案 14 事实源变化自动冲销): 引擎重写前捕获的贴片列逐一落 revert 痕 ——
     * 旧 = 贴片生效值, 新 = 重算后的列值, 原因 = 触发源 (重算冲销)。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordRecalcReverts(PayrollMonthlyEntity monthly, Map<Long, BigDecimal> patched,
            List<Column> columns) {
        for (Column column : columns) {
            BigDecimal oldAmount = patched.get(column.itemId());
            if (oldAmount != null) {
                record(monthly, column, oldAmount, PayrollCalcSupport.money(column.amount()),
                        PayrollMonthlyEditSourceEnum.REVERT, PayrollConstants.EDIT_REVERT_REASON_RECALC);
            }
        }
    }
}
