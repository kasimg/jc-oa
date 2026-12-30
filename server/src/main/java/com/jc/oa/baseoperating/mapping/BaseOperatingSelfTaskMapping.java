package com.jc.oa.baseoperating.mapping;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleDailyEntity;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 员工自助：本人基地经营任务读侧视图装配 (final static 纯函数；严格不含他人产量或全员合计)。
 */
public final class BaseOperatingSelfTaskMapping {

    private BaseOperatingSelfTaskMapping() {
    }

    /** 本人单日日报行 */
    public record SelfDailyRowView(String reportDate, BigDecimal qty, long editCount) {
    }

    /** 本人量结快照逐日行 */
    public record SelfSettleDailyView(String reportDate, BigDecimal qty) {
    }

    /** 本人历次量结版本摘要 (严格不含全任务 totalQty 或他人快照) */
    public record SelfSettleVersionView(long id, String ym, int versionNo,
            String status, String statusText, BigDecimal myTotalQty,
            String settledName, String settledAt,
            String unlockedName, String unlockedAt, String unlockReason,
            List<SelfSettleDailyView> myDailies) {
    }

    /** 员工自助基地经营任务行 */
    public record SelfTaskRowView(long taskId, String projectCode, String projectName,
            long baseId, String baseName, String title, int status, String statusText,
            String comboText, BigDecimal estQty, boolean calcPerf, String calcPerfText,
            String leaderName, String remark,
            boolean activeInTask, String joinDate, String quitDate, boolean canReport,
            String ym, boolean monthSettled, Integer activeVersionNo,
            String monthSettledAt, String monthSettledName,
            BigDecimal monthMyTotalQty, BigDecimal monthSettledMyTotalQty,
            String today,
            List<SelfDailyRowView> myDailies,
            List<SelfSettleVersionView> settles) {
    }

    public static SelfSettleVersionView settleVersion(BaseOpTaskSettleEntity entity,
            List<BaseOpTaskSettleDailyEntity> mySnapshots) {
        String status = OaTexts.text(entity.getStatus());
        String statusText = BaseOperatingTaskMapping.settleStatusText(status);
        BigDecimal myTotal = mySnapshots.stream()
                .map(d -> OaTexts.nvl(d.getQty()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        List<SelfSettleDailyView> dailyViews = mySnapshots.stream()
                .map(d -> new SelfSettleDailyView(
                        d.getReportDate() == null ? "" : OaTime.DATE.format(d.getReportDate()),
                        OaTexts.nvl(d.getQty())))
                .toList();
        return new SelfSettleVersionView(
                entity.getId(), entity.getYm(),
                entity.getVersionNo() == null ? 1 : entity.getVersionNo(),
                status, statusText, myTotal,
                OaTexts.text(entity.getSettledName()),
                entity.getSettledAt() == null ? "" : OaTime.DATE_TIME.format(entity.getSettledAt()),
                OaTexts.text(entity.getUnlockedName()),
                entity.getUnlockedAt() == null ? "" : OaTime.DATE_TIME.format(entity.getUnlockedAt()),
                OaTexts.text(entity.getUnlockReason()),
                dailyViews);
    }

    public static SelfTaskRowView selfTaskRow(OperatingTaskRow task, TaskMemberRow membership,
            String ym, String today, List<SelfDailyRowView> myDailies,
            BigDecimal monthMyTotalQty, SelfSettleVersionView activeMonthSettle,
            List<SelfSettleVersionView> allMySettles) {
        boolean activeInTask = membership != null && membership.quitDate() == null;
        boolean canReport = task.status() == BaseOperatingConstants.TASK_STATUS_RUNNING && activeInTask;
        boolean monthSettled = activeMonthSettle != null;
        Integer activeVer = monthSettled ? activeMonthSettle.versionNo() : null;
        String settledAt = monthSettled ? activeMonthSettle.settledAt() : "";
        String settledName = monthSettled ? activeMonthSettle.settledName() : "";
        BigDecimal settledQty = monthSettled ? activeMonthSettle.myTotalQty() : null;
        return new SelfTaskRowView(
                task.id(), OaTexts.text(task.projectCode()), OaTexts.text(task.projectName()),
                task.baseId(), OaTexts.text(task.baseName()), BaseOperatingTaskMapping.taskTitleOf(task),
                task.status(), BaseOperatingTaskMapping.statusText(task.status()),
                BaseOperatingTaskMapping.comboText(task.dataType(), task.unit(), task.stage()),
                task.estQty(), task.calcPerf(), BaseOperatingTaskMapping.calcPerfText(task.calcPerf()),
                OaTexts.text(task.leaderName()), OaTexts.text(task.remark()),
                activeInTask, formatMemberDate(membership == null ? null : membership.joinDate()),
                formatMemberDate(membership == null ? null : membership.quitDate()), canReport,
                ym, monthSettled, activeVer, settledAt, settledName,
                monthMyTotalQty, settledQty, today, myDailies, allMySettles);
    }

    private static String formatMemberDate(LocalDate date) {
        return date == null ? "" : OaTime.DATE.format(date);
    }
}
