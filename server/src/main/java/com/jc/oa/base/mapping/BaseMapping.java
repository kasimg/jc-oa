package com.jc.oa.base.mapping;

import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.entity.BaseTaskSettleEntity;
import com.jc.oa.base.entity.BaseTaskSettleLogEntity;
import com.jc.oa.base.entity.BaseTaskSettleRowEntity;
import com.jc.oa.base.enums.BaseStatusEnum;
import com.jc.oa.base.enums.BaseTaskStatusEnum;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseInfoMapper;
import com.jc.oa.base.mapper.BaseTaskRefMapper;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 基地域读侧视图装配 (final static 纯函数; entity→view 单向, 跨表名由 QueryService 查好传入)。
 */
public final class BaseMapping {

    private BaseMapping() {
    }

    // ---------- 基地 ----------

    /** 基地行视图 (V221: deptId 可空 = 未挂接; V451: operatingEnabled 基地经营核算开关) */
    public record BaseInfoView(long id, Long deptId, String code, String baseName,
            int status, String statusText, String remark, boolean operatingEnabled, long runningTasks) {
    }

    public static BaseInfoView baseInfo(BaseInfoMapper.BaseListRow row) {
        return new BaseInfoView(row.id(), row.deptId(), row.code(), row.baseName(),
                row.status(), BaseStatusEnum.textOf(row.status()), row.remark(),
                row.operatingEnabled(), row.runningTasks());
    }

    // ---------- 任务 ----------

    public record BaseTaskRowView(long id, String projectCode, String projectName, long baseId,
            String baseName, String title, int status, String statusText,
            String comboText, BigDecimal floorQty, BigDecimal estQty, String leaderName,
            long memberCount, long settledMonths, String remark) {
    }

    public static BaseTaskRowView taskRow(BaseTaskRefMapper.TaskListRow row, long memberCount,
            long settledMonths) {
        String title = BaseTaskFactory.taskTitle(row.title(), row.projectName(), row.baseName());
        return new BaseTaskRowView(row.id(), row.projectCode(), row.projectName(), row.baseId(),
                row.baseName(), title, row.status(), BaseTaskStatusEnum.textOf(row.status()),
                BaseTaskFactory.comboText(row.dataType(), row.unit(), row.stage()),
                row.floorQty(), row.estQty(), row.leaderName(), memberCount, settledMonths,
                row.remark());
    }

    public record BaseMemberView(long id, long empId, String empName, String joinDate,
            String quitDate, boolean active) {
    }

    public static BaseMemberView member(BaseTaskMemberEntity entity) {
        return new BaseMemberView(entity.getId(), entity.getEmpId(), entity.getEmpName(),
                OaTime.DATE.format(entity.getJoinDate()),
                entity.getQuitDate() == null ? null : OaTime.DATE.format(entity.getQuitDate()),
                entity.getQuitDate() == null);
    }

    // ---------- 日报 ----------

    public record BaseDailyRowView(long id, long empId, String empName, String reportDate,
            BigDecimal qty) {
    }

    public static BaseDailyRowView dailyRow(BaseTaskDailyEntity entity) {
        return new BaseDailyRowView(entity.getId(), entity.getEmpId(), entity.getEmpName(),
                OaTime.DATE.format(entity.getReportDate()), entity.getQty());
    }

    // ---------- 月度量结 ----------

    public record BaseSettleRowView(long id, long empId, String empName, BigDecimal overQty) {
    }

    /** 各月量结: 合计超量值 = Σ overQty (去金额化, 不再有固定/超额金额列) */
    public record BaseSettleView(long id, String ym, String settledAt, String settledName,
            BigDecimal overTotal, List<BaseSettleRowView> rows) {
    }

    public static BaseSettleView settle(BaseTaskSettleEntity settle,
            List<BaseTaskSettleRowEntity> rows) {
        List<BaseSettleRowView> rowViews = rows.stream().map(BaseMapping::settleRow).toList();
        BigDecimal total = rowViews.stream().map(BaseSettleRowView::overQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new BaseSettleView(settle.getId(), settle.getYm(),
                OaTime.DATE_TIME.format(settle.getSettledAt()), settle.getSettledName(),
                total, rowViews);
    }

    private static BaseSettleRowView settleRow(BaseTaskSettleRowEntity row) {
        return new BaseSettleRowView(row.getId(), row.getEmpId(), row.getEmpName(), row.getOverQty());
    }

    // ---------- 填报总览 + 点结对账 (V238 定案 8/9) ----------

    /** 人×日格 (展开行迷你矩阵 / 对账矩阵数据源; locked = 该日报日所在月已点结) */
    public record BaseDayCellView(String date, BigDecimal qty, boolean locked) {
    }

    /** 人×任务汇总行 (填报天数/缺填天数/合计量/修改次数 + 人×日明细) */
    public record BaseOverviewMemberView(long empId, String empName, int filledDays,
            int missingDays, BigDecimal totalQty, long editCount,
            List<BaseDayCellView> dailies) {
    }

    /** 总览组头 = 任务 (态/floorQty/estQty 随行) + 区间全员合计 + 人×任务行集 */
    public record BaseOverviewGroupView(BaseTaskRowView task, BigDecimal totalQty,
            List<BaseOverviewMemberView> members) {
    }

    /** 对账行 = 人 (全员×日矩阵 + Σ量/超量现算 + 考勤出勤 vs 填报天数对照) */
    public record BaseReconMemberView(long empId, String empName, int filledDays,
            BigDecimal totalQty, BigDecimal overQty, BigDecimal attendDays,
            List<BaseDayCellView> dailies) {
    }

    /** 单格修改历史行 (▲浮层; 旧量可空 = 首报, selfFlag = 操作人即当事人) */
    public record BaseDailyLogView(BigDecimal oldQty, BigDecimal newQty, boolean selfFlag,
            String operatorName, String createdAt) {
    }

    // ---------- 量结留痕 ----------

    /** 留痕快照单人行 (content JSONB 元素) */
    public record BaseSettleLogRowView(long empId, String empName, BigDecimal overQty) {
    }

    public record BaseSettleLogView(long id, String settledAt, String operatorName,
            List<BaseSettleLogRowView> rows) {
    }

    public static BaseSettleLogView settleLog(BaseTaskSettleLogEntity entity) {
        List<Map<String, Object>> raws = OaJsonb.readList(entity.getContent());
        List<Map<String, Object>> safe = raws == null ? List.of() : raws;
        List<BaseSettleLogRowView> rows = safe.stream()
                .map(BaseMapping::settleLogRow).toList();
        return new BaseSettleLogView(entity.getId(), OaTime.DATE_TIME.format(entity.getCreatedAt()),
                entity.getOperatorName(), rows);
    }

    private static BaseSettleLogRowView settleLogRow(Map<String, Object> node) {
        return new BaseSettleLogRowView(
                Long.parseLong(String.valueOf(node.get(BaseConstants.KEY_EMP_ID))),
                OaTexts.text(node.get(BaseConstants.KEY_EMP_NAME) == null
                        ? null : String.valueOf(node.get(BaseConstants.KEY_EMP_NAME))),
                new BigDecimal(String.valueOf(node.get(BaseConstants.KEY_OVER_QTY))));
    }

    // ---------- 任务详情壳 ----------

    public record BaseTaskDetailView(BaseTaskRowView task, List<BaseMemberView> members,
            List<BaseSettleLogView> settleLogs, List<BaseSettleView> settles) {
    }
}
