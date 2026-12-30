package com.jc.oa.baseoperating.factory;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleDailyEntity;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 基地经营任务量结版本与逐人逐日快照造行 Factory。
 */
public final class BaseOperatingTaskFactory {

    private BaseOperatingTaskFactory() {
    }

    public static BaseOpTaskSettleEntity settleVersion(long taskId, String ym, int versionNo,
            BigDecimal totalQty, Long settledBy, String settledName, LocalDateTime settledAt) {
        BaseOpTaskSettleEntity entity = new BaseOpTaskSettleEntity();
        entity.setTaskId(taskId);
        entity.setYm(ym);
        entity.setVersionNo(versionNo);
        entity.setStatus(BaseOperatingConstants.SETTLE_STATUS_ACTIVE);
        entity.setTotalQty(OaTexts.nvl(totalQty));
        entity.setSettledBy(settledBy);
        entity.setSettledName(OaTexts.text(settledName));
        entity.setSettledAt(settledAt);
        return entity;
    }

    public static BaseOpTaskSettleDailyEntity settleDailySnapshot(long settleId, long taskId, String ym,
            long empId, String empName, LocalDate reportDate, BigDecimal qty) {
        BaseOpTaskSettleDailyEntity entity = new BaseOpTaskSettleDailyEntity();
        entity.setSettleId(settleId);
        entity.setTaskId(taskId);
        entity.setYm(ym);
        entity.setEmpId(empId);
        entity.setEmpName(OaTexts.text(empName));
        entity.setReportDate(reportDate);
        entity.setQty(OaTexts.nvl(qty));
        return entity;
    }
}
