package com.jc.oa.hros.recruitment.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateOptionView;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateView;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelView;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewView;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobOptionView;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobView;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferView;
import com.jc.oa.hros.recruitment.dto.RecruitmentStageLogView;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentChannelEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentInterviewEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentJobEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentOfferEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentStageLogEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentTalentpoolEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewStatusEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewWayEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentOfferStatusEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 招聘域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 渠道名/岗位名/候选人姓名由调用方批查带入, 缺失折空串 (同 AttendanceMapping 口径);
 * 档位与面试形式/状态文案单源各 *Enum; 日期/时刻出 OaTime 词面, 空值出空串, 视图列恒 string。
 */
public final class RecruitmentMapping {

    private RecruitmentMapping() {
    }

    /** 渠道行视图 (列表/写端点回显共用; candidateCount 由调用方计数 Map 带入) */
    public static RecruitmentChannelView channelView(RecruitmentChannelEntity c, long candidateCount) {
        return new RecruitmentChannelView(c.getId(), OaTexts.text(c.getName()),
                Boolean.TRUE.equals(c.getEnabled()), c.getSortOrder(),
                candidateCount, dateTime(c.getCreatedAt()));
    }

    /** 候选人行视图 (分页/详情/写端点回显共用; channelName/positionName 参数化传入) */
    public static RecruitmentCandidateView candidateView(RecruitmentCandidateEntity c,
            String channelName, String positionName) {
        return new RecruitmentCandidateView(c.getId(), OaTexts.text(c.getName()),
                OaTexts.text(c.getMobile()), OaTexts.text(c.getIntentPosition()),
                c.getPositionId(), OaTexts.text(positionName),
                c.getChannelId(), OaTexts.text(channelName),
                c.getStatus(), RecruitmentStageEnum.textOf(c.getStatus()),
                OaTexts.text(c.getRemark()), date(c.getApplyDate()), dateTime(c.getCreatedAt()));
    }

    /**
     * 招聘职位行视图 (分页/详情/写端点回显共用; positionName 参数化传入,
     * appliedCount 由本域职位挂档聚合带入; 投放渠道 JSONB 快照脏值折跳过)。
     */
    public static RecruitmentJobView jobView(RecruitmentJobEntity j, String positionName,
            long appliedCount) {
        return new RecruitmentJobView(j.getId(), j.getPositionId(), OaTexts.text(positionName),
                OaTexts.text(j.getTitle()), j.getHeadcount(), Boolean.TRUE.equals(j.getRecruiting()),
                OaTexts.text(j.getDutyRequire()), channelIdSnapshot(j.getChannelIds()),
                appliedCount, dateTime(j.getCreatedAt()));
    }

    /** 招聘职位候选行 (数据源单源刀): 窄投影直投, 不带已投数/渠道快照 */
    public static RecruitmentJobOptionView jobOptionView(RecruitmentJobEntity j, String positionName) {
        return new RecruitmentJobOptionView(j.getId(), j.getPositionId(), OaTexts.text(positionName),
                OaTexts.text(j.getTitle()), Boolean.TRUE.equals(j.getRecruiting()));
    }

    /** 候选人候选行 (数据源单源刀): 窄投影直投, 渠道/职位列不带 */
    public static RecruitmentCandidateOptionView candidateOptionView(RecruitmentCandidateEntity c) {
        return new RecruitmentCandidateOptionView(c.getId(), OaTexts.text(c.getName()),
                OaTexts.text(c.getMobile()), c.getStatus());
    }

    /** 面试行视图 (按候选人列表/全局分页/写端点回显共用; 候选人姓名与其职位名参数化传入) */
    public static RecruitmentInterviewView interviewView(RecruitmentInterviewEntity i,
            String candidateName, Long positionId, String positionName) {
        return new RecruitmentInterviewView(i.getId(), i.getCandidateId(), OaTexts.text(candidateName),
                positionId, OaTexts.text(positionName),
                dateTime(i.getInterviewAt()), i.getWay(), RecruitmentInterviewWayEnum.textOf(i.getWay()),
                OaTexts.text(i.getPlace()), i.getStatus(),
                RecruitmentInterviewStatusEnum.textOf(i.getStatus()),
                OaTexts.text(i.getOpinion()), OaTexts.text(i.getRemark()), dateTime(i.getCreatedAt()));
    }

    /** 流转留痕行视图 (建档行 fromStatus null 出空文案) */
    public static RecruitmentStageLogView stageLogView(RecruitmentStageLogEntity log) {
        return new RecruitmentStageLogView(log.getId(), log.getFromStatus(),
                RecruitmentStageEnum.textOf(log.getFromStatus()),
                log.getToStatus(), RecruitmentStageEnum.textOf(log.getToStatus()),
                OaTexts.text(log.getRemark()), dateTime(log.getCreatedAt()));
    }

    /** Offer 行视图 (分页/单候选人列表/详情/写端点回显共用; 候选人姓名与其职位名参数化传入) */
    public static RecruitmentOfferView offerView(RecruitmentOfferEntity o,
            String candidateName, Long positionId, String positionName) {
        return new RecruitmentOfferView(o.getId(), o.getCandidateId(), OaTexts.text(candidateName),
                positionId, OaTexts.text(positionName),
                OaTexts.text(o.getSalaryText()), o.getSalaryAmount(),
                date(o.getEntryDate()), date(o.getValidUntil()),
                o.getStatus(), RecruitmentOfferStatusEnum.textOf(o.getStatus()),
                dateTime(o.getSentAt()), OaTexts.text(o.getOpinion()), OaTexts.text(o.getRemark()),
                dateTime(o.getCreatedAt()));
    }

    /** 人才库池位行视图 (分页/详情/写端点回显共用; 候选人姓名/手机/档位由调用方批查带入, 缺失折空) */
    public static RecruitmentTalentpoolView talentpoolView(RecruitmentTalentpoolEntity p,
            RecruitmentCandidateEntity candidate) {
        return new RecruitmentTalentpoolView(p.getId(), p.getCandidateId(),
                OaTexts.text(candidate == null ? null : candidate.getName()),
                OaTexts.text(candidate == null ? null : candidate.getMobile()),
                candidate == null ? null : candidate.getStatus(),
                RecruitmentStageEnum.textOf(candidate == null ? null : candidate.getStatus()),
                tagSnapshot(p.getTags()), OaTexts.text(p.getRemark()), dateTime(p.getCreatedAt()));
    }

    /** JSONB 标签数组快照 → 字符串列表 (脏行折跳过不炸列表, 同渠道快照口径) */
    private static List<String> tagSnapshot(String json) {
        List<String> tags = new ArrayList<>();
        for (String raw : OaJsonb.readStrList(OaTexts.text(json))) {
            if (OaTexts.hasText(raw)) {
                tags.add(OaTexts.trim(raw));
            }
        }
        return tags;
    }

    /** JSONB 渠道 id 快照 → 字符串列表 (非数字/脏行折跳过, 展示位不炸列表; 同考勤组 scope 口径) */
    private static List<String> channelIdSnapshot(String json) {
        List<String> ids = new ArrayList<>();
        for (String raw : OaJsonb.readStrList(OaTexts.text(json))) {
            if (OrgIdUtils.parseOrNull(raw) != null) {
                ids.add(OaTexts.trim(raw));
            }
        }
        return ids;
    }

    /** 日期出 yyyy-MM-dd (null → 空串; 全局格式单源 OaTime, 红线 21a) */
    private static String date(LocalDate value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE);
    }

    /** 日期时间出 yyyy-MM-dd HH:mm:ss (null → 空串) */
    private static String dateTime(LocalDateTime value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE_TIME);
    }
}
