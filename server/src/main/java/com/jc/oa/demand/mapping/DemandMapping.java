package com.jc.oa.demand.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandAttachView;
import com.jc.oa.demand.dto.DemandCommentView;
import com.jc.oa.demand.dto.DemandDetailView;
import com.jc.oa.demand.dto.DemandLogView;
import com.jc.oa.demand.dto.DemandView;
import com.jc.oa.demand.entity.DemandCommentEntity;
import com.jc.oa.demand.entity.DemandLogEntity;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.enums.DemandLogActionEnum;
import com.jc.oa.demand.enums.DemandPriorityEnum;
import com.jc.oa.demand.enums.DemandStatusEnum;
import com.jc.oa.demand.enums.DemandWorkloadEnum;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 需求域读映射单源: DB 列 ↔ 行/详情键口径全集中在这里 (照 TaskMapping/ReportMapping 先例)。
 *
 * <p>「逾期未验收」判据只有这里一处: status=2 且 finished_at 早于 now − 7 天
 * ({@link DemandConstants#VERIFY_OVERDUE_DAYS}) 即真; 第 7 天不标、第 8 天起标, 不落库。
 * 时间文案: 期望完成日期到日, 其余时间戳到秒 (与全局 stamp 同形); 可空文本归一 ""。</p>
 */
public final class DemandMapping {

    private DemandMapping() {
    }

    /** 列表行集 (排序/筛选在查询侧, 这里纯函数 entity→view) */
    public static List<DemandView> rows(List<DemandMainEntity> all, LocalDateTime now) {
        return all.stream().map(e -> row(e, now)).toList();
    }

    /** 单列表行 */
    public static DemandView row(DemandMainEntity e, LocalDateTime now) {
        Labels labels = labels(e);
        return new DemandView(e.getId(), text(e.getCode()), text(e.getTitle()),
                text(e.getDescription()), text(e.getCategory()),
                e.getPriority(), labels.priority(), dateText(e.getDueDate()),
                e.getSubmitterUserId(), text(e.getSubmitterName()),
                e.getHandlerUserId(), text(e.getHandlerName()),
                e.getStatus(), labels.status(),
                dateTime(e.getSubmittedAt()), dateTime(e.getAcceptedAt()),
                dateTime(e.getFinishedAt()), dateTime(e.getVerifiedAt()),
                dateTime(e.getClosedAt()),
                e.getWorkload(), labels.workload(),
                e.getProxy(), overdueVerify(e, now));
    }

    /** 详情单行 (列表列 + 处理/验收/评分面 + 流水 + 留言 + 附件) */
    public static DemandDetailView detail(DemandMainEntity e, List<DemandLogEntity> logs,
            List<DemandCommentEntity> comments, LocalDateTime now) {
        Labels labels = labels(e);
        return new DemandDetailView(e.getId(), text(e.getCode()), text(e.getTitle()),
                text(e.getDescription()), text(e.getCategory()),
                e.getPriority(), labels.priority(), dateText(e.getDueDate()),
                e.getSubmitterUserId(), text(e.getSubmitterName()),
                e.getHandlerUserId(), text(e.getHandlerName()),
                e.getStatus(), labels.status(),
                dateTime(e.getSubmittedAt()), dateTime(e.getAcceptedAt()),
                dateTime(e.getFinishedAt()), dateTime(e.getVerifiedAt()),
                dateTime(e.getClosedAt()),
                e.getWorkload(), labels.workload(),
                text(e.getHandleNote()), text(e.getAcceptNote()), text(e.getCloseReason()),
                e.getRatingSpeed(), e.getRatingProfessional(), e.getRatingCommunication(),
                e.getRatingOverall(), e.getRatingAvg(), e.getProxy(), overdueVerify(e, now),
                attachViews(e.getAttachments()),
                logs.stream().map(DemandMapping::log).toList(),
                comments.stream().map(DemandMapping::comment).toList());
    }

    /** 码值译文言 (行/详情共用的三段枚举译文, 消 DTO 装参重复) */
    private record Labels(String priority, String status, String workload) {
    }

    private static Labels labels(DemandMainEntity e) {
        return new Labels(DemandPriorityEnum.textOf(e.getPriority()),
                DemandStatusEnum.textOf(e.getStatus()),
                DemandWorkloadEnum.textOf(e.getWorkload()));
    }

    /** 流水行 (action 码译文言; 时刻到秒) */
    public static DemandLogView log(DemandLogEntity e) {
        return new DemandLogView(e.getId(), dateTime(e.getCreatedAt()), text(e.getAction()),
                DemandLogActionEnum.textOf(e.getAction()), e.getFromStatus(), e.getToStatus(),
                e.getOperatorUserId(), text(e.getOperatorName()),
                e.getAdminOverride(), text(e.getNote()));
    }

    /** 留言行 (时刻到秒) */
    public static DemandCommentView comment(DemandCommentEntity e) {
        return new DemandCommentView(e.getId(), dateTime(e.getCreatedAt()), e.getUserId(),
                text(e.getUserName()), text(e.getContent()));
    }

    /**
     * 逾期未验收 (读侧现算, 不落库): 待验收且完成时刻早于 now − 7 天。
     * 严格「超 7 天」: 满 7 天整不标, 第 8 天起标; 非待验收/完成时刻缺失恒 false。
     */
    public static boolean overdueVerify(DemandMainEntity e, LocalDateTime now) {
        if (DemandStatusEnum.ofCode(e.getStatus()) != DemandStatusEnum.WAITING_ACCEPT
                || e.getFinishedAt() == null) {
            return false;
        }
        return e.getFinishedAt().plusDays(DemandConstants.VERIFY_OVERDUE_DAYS).isBefore(now);
    }

    /** attachments JSONB → 具名列表 (size 数字化, 脏数据容忍空值) */
    private static List<DemandAttachView> attachViews(String attachmentsJson) {
        List<DemandAttachView> out = new ArrayList<>();
        for (Map<String, Object> item : OaJsonb.readList(attachmentsJson)) {
            Object size = item.get(DemandConstants.KEY_SIZE);
            Object id = item.get(DemandConstants.KEY_ID);
            out.add(new DemandAttachView(
                    id == null ? EMPTY : String.valueOf(id),
                    text((String) item.get(DemandConstants.KEY_NAME)),
                    size instanceof Number number ? number.longValue() : null,
                    text((String) item.get(DemandConstants.KEY_TYPE)),
                    text((String) item.get(DemandConstants.KEY_PATH))));
        }
        return out;
    }

    private static String dateText(LocalDate value) {
        return value == null ? EMPTY : OaTime.DATE.format(value);
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }
}