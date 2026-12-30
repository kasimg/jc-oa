package com.jc.oa.hros.payroll.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyColumnView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyEditLogRowView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyGridRowView;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEditLogEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyEditSourceEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import java.util.List;

/**
 * 月度计薪单网格/留痕视图装配 (C-2 贴片刀; Checkstyle 拆件 —— 网格行与留痕行两装配从
 * {@link PayrollMapping} 分出, 纯函数单向 entity→view 同族)。词面/时间格式枚举与 OaTime 单源。
 */
public final class PayrollGridMapping {

    private PayrollGridMapping() {
    }

    /** 整表网格行视图 (C-2; employeeName 由调用方维表带入, 列 = 快照全列) */
    public static PayrollMonthlyGridRowView monthlyGridRow(PayrollMonthlyEntity m,
            String employeeName, List<PayrollMonthlyColumnView> columns) {
        return new PayrollMonthlyGridRowView(m.getId(), m.getEmployeeId(), OaTexts.text(employeeName),
                m.getStatus(), PayrollMonthlyStatusEnum.textOf(m.getStatus()),
                m.getGrossAmount(), m.getTaxAmount(), m.getNetAmount(), columns);
    }

    /** 行级编辑留痕视图 (C-2; time 由 OaTime 单源格式, source 词面枚举单源) */
    public static PayrollMonthlyEditLogRowView editLogRow(PayrollMonthlyEditLogEntity log) {
        return new PayrollMonthlyEditLogRowView(
                log.getCreatedAt() == null ? OaConstants.EMPTY : log.getCreatedAt().format(OaTime.DATE_TIME),
                log.getOldAmount(), log.getNewAmount(), log.getSource(),
                PayrollMonthlyEditSourceEnum.textOf(log.getSource()), OaTexts.text(log.getReason()),
                OaTexts.text(log.getOperatorName()));
    }
}
