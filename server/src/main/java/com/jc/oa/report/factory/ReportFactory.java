package com.jc.oa.report.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.ReportErrorCode;
import com.jc.oa.report.ReportProps;
import com.jc.oa.report.dto.WorkReportSubmitRequest;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.mapper.ReportUserRefMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 工作汇报域入参工厂: 表单值 → JSONB 载体与实体造行 (写路径 DB 实体 new+set 全在此)。
 * 纯函数无依赖: 不注入 mapper, 不查库 (查库在 Validator/QueryService)。
 */
public final class ReportFactory {

    private ReportFactory() {
    }

    /** 内容 JSONB (今日工作必填 ≤2000; 明日计划/其他事项选填 ≤2000, 空 = 空串) */
    public static String content(String today, String plan, String others) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(ReportConstants.KEY_TODAY, fieldText(today, ReportConstants.KEY_TODAY, true));
        map.put(ReportConstants.KEY_PLAN, fieldText(plan, ReportConstants.KEY_PLAN, false));
        map.put(ReportConstants.KEY_OTHERS, fieldText(others, ReportConstants.KEY_OTHERS, false));
        return OaJsonb.write(map);
    }

    /** 附件元数据 JSONB (≤ props.maxAttachments; path 必须已过上传口, at/by 服务端盖章) */
    public static String attachments(List<WorkReportSubmitRequest.AttachItemRequest> items,
            LocalDateTime now, String actorName, ReportProps props) {
        List<WorkReportSubmitRequest.AttachItemRequest> source =
                items == null ? List.of() : items;
        if (source.size() > props.maxAttachments()) {
            throw ReportErrorCode.ATTACH_TOO_MANY.of(props.maxAttachments());
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (WorkReportSubmitRequest.AttachItemRequest item : source) {
            if (item == null) {
                continue;
            }
            String path = OaTexts.blankToNull(OaTexts.trim(item.path()));
            if (path == null) {
                throw ReportErrorCode.ATTACH_PATH_EMPTY.of();
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(ReportConstants.KEY_NAME, OaTexts.text(item.name()));
            row.put(ReportConstants.KEY_SIZE, item.size());
            row.put(ReportConstants.KEY_TYPE, OaTexts.text(item.type()));
            row.put(ReportConstants.KEY_PATH, path);
            row.put(ReportConstants.KEY_AT, now.format(OaTime.DATE_TIME));
            row.put(ReportConstants.KEY_BY, actorName);
            rows.add(row);
        }
        return OaJsonb.write(rows);
    }

    /** 汇报对象 id 列表 (去重保序; 空 / 超上限 / 非数字各自抛; 上限 props 传入) */
    public static List<Long> receiverIds(List<String> raw, ReportProps props) {
        List<Long> out = new ArrayList<>();
        for (String one : raw == null ? List.<String>of() : raw) {
            String value = OaTexts.blankToNull(OaTexts.trim(one));
            if (value == null) {
                continue;
            }
            try {
                long id = Long.parseLong(value);
                if (!out.contains(id)) {
                    out.add(id);
                }
            } catch (NumberFormatException e) {
                throw ReportErrorCode.RECEIVER_UNAVAILABLE.of();
            }
        }
        if (out.isEmpty()) {
            throw ReportErrorCode.RECEIVER_EMPTY.of();
        }
        if (out.size() > props.maxReceivers()) {
            throw ReportErrorCode.RECEIVER_TOO_MANY.of(props.maxReceivers());
        }
        return out;
    }

    /** 汇报对象快照 JSONB [{id,name}] (名称快照零 join; ids 与 people 按成员位对齐) */
    public static String receiversJson(List<Long> ids, List<ReportUserRefMapper.PersonRow> people) {
        Map<Long, String> names = new LinkedHashMap<>();
        for (ReportUserRefMapper.PersonRow row : people) {
            names.put(row.userId(), row.displayName());
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Long id : ids) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(ReportConstants.KEY_ID, id);
            row.put(ReportConstants.KEY_NAME, names.get(id));
            rows.add(row);
        }
        return OaJsonb.write(rows);
    }

    /** receivers JSONB → id 列表 (通知收件人; 脏数据容忍跳过) */
    public static List<Long> receiverUserIds(String receiversJson) {
        List<Long> out = new ArrayList<>();
        for (Map<String, Object> item : OaJsonb.readList(receiversJson)) {
            Object id = item.get(ReportConstants.KEY_ID);
            if (id instanceof Number number) {
                out.add(number.longValue());
            }
        }
        return out;
    }

    /** id 列表 → CSV (mapper 的 {@code = any(string_to_array(...))} 入参) */
    public static String csv(List<Long> ids) {
        return ids.stream().map(String::valueOf)
                .collect(Collectors.joining(ReportConstants.SEPARATOR_CSV));
    }

    /** 实体造行 (写路径; 覆盖 = 复用旧行只换内容, 首交 = 新行) */
    public static void fill(WorkReportEntity entity, Long reporterUserId, String reporterName,
            LocalDate periodDate, String contentJson, String attachmentsJson, String receiversJson) {
        entity.setReporterUserId(reporterUserId);
        entity.setReporterName(reporterName);
        entity.setPeriodDate(periodDate);
        entity.setContent(contentJson);
        entity.setAttachments(attachmentsJson);
        entity.setReceivers(receiversJson);
    }

    /** 文本值域闸 (必填空抛 1001, 超长抛 1002; 选填空 = 空串) */
    private static String fieldText(String raw, String label, boolean required) {
        String value = OaTexts.trim(raw);
        if (required && !OaTexts.hasText(value)) {
            throw ReportErrorCode.TODAY_EMPTY.of();
        }
        if (value.length() > ReportConstants.TEXT_MAX) {
            throw ReportErrorCode.TEXT_TOO_LONG.of(label, ReportConstants.TEXT_MAX);
        }
        return value;
    }

    /** ReceiverRefView 列表裁掉 (读侧快照具名化单源在 Mapping, Factory 只管写路径) */
}