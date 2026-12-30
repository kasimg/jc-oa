package com.jc.oa.report.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.dto.AttachItemView;
import com.jc.oa.report.dto.ReceiverRefView;
import com.jc.oa.report.dto.WorkReportContextView;
import com.jc.oa.report.dto.WorkReportRowView;
import com.jc.oa.report.dto.WorkReportWhitelistCandidateView;
import com.jc.oa.report.dto.WorkReportWhitelistRowView;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.entity.WorkReportWhitelistEntity;
import com.jc.oa.report.mapper.ReportEmployeeRefMapper;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 工作汇报视图装配 (读路径 record 构造): final 类 + static 纯函数, 跨表反查由 QueryService
 * 查好当参传入, 装配保持可裸测。JSONB 拆包 (content 三键/receivers/attachments) 收在此处。
 */
public final class ReportMapping {

    private ReportMapping() {
    }

    /** 行视图 (mine/received/today 三视图共用; JSONB 拆包在此; 部门名为空) */
    public static WorkReportRowView row(WorkReportEntity entity) {
        return row(entity, OaConstants.EMPTY);
    }

    /** 行视图带提交人部门名 (部门/全员视图用) */
    public static WorkReportRowView row(WorkReportEntity entity, String departmentName) {
        Map<String, Object> content = OaJsonb.readMap(entity.getContent());
        return new WorkReportRowView(entity.getId(), dateText(entity.getPeriodDate()),
                entity.getReporterName(),
                OaTexts.text((String) content.get(ReportConstants.KEY_TODAY)),
                OaTexts.text((String) content.get(ReportConstants.KEY_PLAN)),
                OaTexts.text((String) content.get(ReportConstants.KEY_OTHERS)),
                receiverViews(entity.getReceivers()), attachViews(entity.getAttachments()),
                entity.getUpdatedAt(), OaTexts.text(departmentName));
    }

    /** 行视图列表 */
    public static List<WorkReportRowView> rows(List<WorkReportEntity> entities) {
        return entities.stream().map(ReportMapping::row).toList();
    }

    /** 行视图列表 (带提交人账号 → 部门名映射; 缺映射为空串) */
    public static List<WorkReportRowView> rows(List<WorkReportEntity> entities,
            Map<Long, String> deptByUser) {
        return entities.stream().map(e -> row(e,
                deptByUser == null ? OaConstants.EMPTY
                        : deptByUser.getOrDefault(e.getReporterUserId(), OaConstants.EMPTY)))
                .toList();
    }

    /** 白名单管理行视图 */
    public static WorkReportWhitelistRowView whitelistRow(WorkReportWhitelistEntity entity) {
        return new WorkReportWhitelistRowView(entity.getEmployeeId(), entity.getEmployeeName(),
                OaTexts.text(entity.getReason()), OaTexts.text(entity.getOperatorName()),
                entity.getCreatedAt());
    }

    /** 白名单候选行视图 */
    public static WorkReportWhitelistCandidateView whitelistCandidate(
            ReportEmployeeRefMapper.WhitelistCandidateRow row) {
        return new WorkReportWhitelistCandidateView(row.employeeId(), OaTexts.text(row.empNo()),
                row.empName(), OaTexts.text(row.deptName()));
    }

    /** 填报上下文卡 (tab=today): 周期文案 + 窗口文案 + 是否已交 + 默认汇报对象 + 日报窗口状态行 */
    public static WorkReportContextView context(LocalDate periodDate, LocalTime start,
            boolean submitted, String receiverCfgJson, boolean receiverCfgStale,
            String dueDateText, String deadlineText, String windowState) {
        String range = String.format(ReportConstants.FMT_RANGE,
                periodStartText(periodDate, start), periodEnd(periodDate, start));
        return new WorkReportContextView(dateText(periodDate), range, submitted, dueDateText,
                deadlineText, windowState, receiverViews(receiverCfgJson), receiverCfgStale);
    }

    /** 周期归属日文案 (yyyy-MM-dd) */
    public static String dateText(LocalDate periodDate) {
        return OaTime.DATE.format(periodDate);
    }

    /** 周期窗口段文案 (「MM-dd HH:mm」形) */
    public static String periodStartText(LocalDate periodDate, LocalTime start) {
        return OaTime.MINUTE.format(periodDate.atTime(start));
    }

    private static String periodEnd(LocalDate periodDate, LocalTime start) {
        return OaTime.MINUTE.format(periodDate.plusDays(1).atTime(start));
    }

    /** receivers JSONB → 具名列表 */
    private static List<ReceiverRefView> receiverViews(String receiversJson) {
        List<ReceiverRefView> out = new ArrayList<>();
        for (Map<String, Object> item : OaJsonb.readList(receiversJson)) {
            Object id = item.get(ReportConstants.KEY_ID);
            if (id instanceof Number number) {
                out.add(new ReceiverRefView(number.longValue(),
                        OaTexts.text((String) item.get(ReportConstants.KEY_NAME))));
            }
        }
        return out;
    }

    /** attachments JSONB → 具名列表 (size 数字化, 脏数据容忍丢行) */
    private static List<AttachItemView> attachViews(String attachmentsJson) {
        List<AttachItemView> out = new ArrayList<>();
        for (Map<String, Object> item : OaJsonb.readList(attachmentsJson)) {
            Object size = item.get(ReportConstants.KEY_SIZE);
            out.add(new AttachItemView(
                    OaTexts.text((String) item.get(ReportConstants.KEY_NAME)),
                    size instanceof Number number ? number.longValue() : null,
                    OaTexts.text((String) item.get(ReportConstants.KEY_TYPE)),
                    OaTexts.text((String) item.get(ReportConstants.KEY_PATH)),
                    OaTexts.text((String) item.get(ReportConstants.KEY_AT)),
                    OaTexts.text((String) item.get(ReportConstants.KEY_BY))));
        }
        return out;
    }

    /** 私有桥占位已裁 (Mapping 直用 OaTime.MINUTE, 不经 service/support) */
}
