package com.jc.oa.hros.recruitment.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobSaveRequest;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentChannelEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentInterviewEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentJobEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentStageLogEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentTalentpoolEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewStatusEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewWayEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 招聘域写路径实体造行与格式闸单源 (红线 E20: new + set 住 factory/)。
 * 值域闸 (手机号形态/渠道与职位 id 数字/投递日期/面试时刻/排序与人数值域/档位与面试形式状态码)
 * 在此收口; 渠道名查重、撞档查重、渠道与岗位存在性、面试排面档位等 DB 闸留在 WriteService
 * (维表引用口径同 AttendanceFactory)。
 */
@Component
public class RecruitmentFactory {

    /** 渠道实体 (新增/编辑共用; enabled 未传默认启用, sortOrder 未传落 0) */
    public RecruitmentChannelEntity channel(RecruitmentChannelSaveRequest req) {
        int sort = req.sortOrder() == null ? 0 : req.sortOrder();
        if (sort < RecruitmentConstants.CHANNEL_SORT_MIN || sort > RecruitmentConstants.CHANNEL_SORT_MAX) {
            throw RecruitmentErrorCode.CHANNEL_SORT_INVALID.of(req.sortOrder());
        }
        RecruitmentChannelEntity c = new RecruitmentChannelEntity();
        c.setName(OaTexts.text(OaTexts.trim(req.name())));
        c.setEnabled(req.enabled() == null || req.enabled());
        c.setSortOrder(sort);
        return c;
    }

    /**
     * 候选人实体 (新增/编辑共用; 状态列不在此处赋值 —— 新增恒 30 待初筛、
     * 编辑保留原值, 均由 WriteService 落, 保证档位只经 transition 改)。
     * mobile/channelId/applyDate 闸失败带原值出码; trim 后落库;
     * positionId 可空增量 (空 = 不传该列, updateById 非空策略保留原挂靠)。
     */
    public RecruitmentCandidateEntity candidate(RecruitmentCandidateSaveRequest req) {
        Long channelId = requireId(req.channelId());
        String mobile = OaTexts.text(OaTexts.trim(req.mobile()));
        if (!mobile.matches(RecruitmentConstants.MOBILE_REGEX)) {
            throw RecruitmentErrorCode.MOBILE_INVALID.of(mobile);
        }
        RecruitmentCandidateEntity c = new RecruitmentCandidateEntity();
        c.setName(OaTexts.text(OaTexts.trim(req.name())));
        c.setMobile(mobile);
        c.setIntentPosition(OaTexts.text(OaTexts.trim(req.intentPosition())));
        c.setPositionId(optionalId(req.positionId()));
        c.setChannelId(channelId);
        c.setRemark(OaTexts.blankToNull(OaTexts.trim(req.remark())));
        c.setApplyDate(requireDate(req.applyDate()));
        return c;
    }

    /**
     * 流转留痕行 (append-only, 只造不改; 建档行 fromStatus 传 null)。
     * 备注空折固定文案「建档登记」由调用方传入, 此处不猜语义。
     */
    public RecruitmentStageLogEntity stageLog(Long candidateId, Integer fromStatus,
            RecruitmentStageEnum toStage, String remark) {
        RecruitmentStageLogEntity log = new RecruitmentStageLogEntity();
        log.setCandidateId(candidateId);
        log.setFromStatus(fromStatus);
        log.setToStatus(toStage.code());
        log.setRemark(OaTexts.blankToNull(OaTexts.trim(remark)));
        return log;
    }

    /**
     * 招聘职位实体 (新增/编辑共用; save 是全量覆盖语义, 同候选人建档/编辑共用一个造行口径)。
     * 〔自研定案〕在招开关 recruiting 不在此赋值 —— 只经 /job/toggle 改, 与「档位只经 transition」同纪律;
     * title 空 = 回落 org 岗位主档名 (positionName 由调用方反查后参数化传入);
     * headcount 必填且 1~999 (REC-1053); channelIds 归一为数字串数组快照 (非数字 REC-1056,
     * 渠道存在性留在 WriteService 现查)。
     */
    public RecruitmentJobEntity job(RecruitmentJobSaveRequest req, String positionName) {
        int headcount = requireHeadcount(req.headcount());
        RecruitmentJobEntity j = new RecruitmentJobEntity();
        j.setPositionId(requireId(req.positionId()));
        String title = OaTexts.blankToNull(OaTexts.trim(req.title()));
        j.setTitle(OaTexts.text(title == null ? positionName : title));
        j.setHeadcount(headcount);
        j.setDutyRequire(OaTexts.blankToNull(OaTexts.trim(req.dutyRequire())));
        j.setChannelIds(OaJsonb.write(channelSnapshot(req.channelIds())));
        return j;
    }

    /**
     * 面试安排实体 (新增/编辑共用)。
     * 状态与结果意见不在此赋值 —— 待面态由 WriteService 落, 结果只经 finish、取消只经 cancel;
     * candidateId 数字闸 REC-1013, 时刻严格 yyyy-MM-dd HH:mm (REC-1061),
     * 形式码值非 1/2/3 拒 REC-1062 (存在性与档位闸留 WriteService)。
     */
    public RecruitmentInterviewEntity interview(RecruitmentInterviewSaveRequest req) {
        RecruitmentInterviewEntity i = new RecruitmentInterviewEntity();
        i.setCandidateId(requireId(req.candidateId()));
        i.setInterviewAt(requireDateTime(req.interviewAt()));
        RecruitmentInterviewWayEnum way = requireWay(req.way());
        i.setWay(way.code());
        i.setPlace(OaTexts.text(OaTexts.trim(req.place())));
        i.setRemark(OaTexts.blankToNull(OaTexts.trim(req.remark())));
        return i;
    }

    /** 面试结果登记码闸 (只许 2 完成 / 3 爽约; 其余 REC-1063) */
    public RecruitmentInterviewStatusEnum requireResult(Integer code) {
        RecruitmentInterviewStatusEnum status = RecruitmentInterviewStatusEnum.ofCode(code);
        if (status != RecruitmentInterviewStatusEnum.DONE
                && status != RecruitmentInterviewStatusEnum.NO_SHOW) {
            throw RecruitmentErrorCode.INTERVIEW_RESULT_INVALID.of(code);
        }
        return status;
    }

    /**
     * 人才库池位实体 (V116 深化第二刀; add/update 共用造行, 标签整新 = 全量覆盖语义)。
     * 入池时间 = created_at 单源不在此赋值; 入池档位闸/查重闸留 WriteService 现查;
     * tags 归一为字符串数组 JSONB 快照 (trim 后跳空、去重保序, 单项超 20 字拒 REC-1083)。
     */
    public RecruitmentTalentpoolEntity talentpool(Long candidateId, List<String> rawTags, String remark) {
        RecruitmentTalentpoolEntity p = new RecruitmentTalentpoolEntity();
        p.setCandidateId(candidateId);
        p.setTags(OaJsonb.write(tagSnapshot(rawTags)));
        p.setRemark(OaTexts.blankToNull(OaTexts.trim(remark)));
        return p;
    }

    /** 标签数组归一 (跳空白折「未传」, 去重保序同 job channelSnapshot 口径; 越界显式拒不静默截断) */
    private List<String> tagSnapshot(List<String> rawTags) {
        List<String> out = new ArrayList<>();
        for (String raw : (rawTags == null ? List.<String>of() : rawTags)) {
            String tag = OaTexts.text(OaTexts.trim(raw));
            if (!OaTexts.hasText(tag)) {
                continue;
            }
            if (tag.length() > RecruitmentConstants.TALENTPOOL_TAG_MAX_LEN) {
                throw RecruitmentErrorCode.TALENTPOOL_TAG_INVALID.of(tag);
            }
            if (!out.contains(tag)) {
                out.add(tag);
            }
        }
        return out;
    }

    /** 目标档位码闸 (非八档之一 REC-1020, 带原值出码) */
    public RecruitmentStageEnum requireStage(Integer code) {
        RecruitmentStageEnum stage = RecruitmentStageEnum.ofCode(code);
        if (stage == null) {
            throw RecruitmentErrorCode.STAGE_CODE_INVALID.of(code);
        }
        return stage;
    }

    /** 面试形式码闸 (非 1 现场 / 2 电话 / 3 视频 REC-1062, 带原值出码) */
    public RecruitmentInterviewWayEnum requireWay(Integer code) {
        RecruitmentInterviewWayEnum way = RecruitmentInterviewWayEnum.ofCode(code);
        if (way == null) {
            throw RecruitmentErrorCode.INTERVIEW_WAY_INVALID.of(code);
        }
        return way;
    }

    /** 写侧入口 id 数字闸 (非数字/空 REC-1013; 读侧筛选才允许非法值折未筛选) */
    public Long requireId(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw RecruitmentErrorCode.ID_INVALID.of(OaTexts.text(raw));
        }
        return id;
    }

    /**
     * 候选人挂靠职位 id 闸 (可空增量: 空/未传 = null 表示不动原挂靠;
     * 非数字 REC-1013 —— 传了就要能解析, 不静默折「未挂」)。
     */
    public Long optionalId(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        return requireId(raw);
    }

    /** 招聘人数值域闸 (必填; 空或越界 REC-1053) */
    private int requireHeadcount(Integer headcount) {
        if (headcount == null || headcount < RecruitmentConstants.HEADCOUNT_MIN
                || headcount > RecruitmentConstants.HEADCOUNT_MAX) {
            throw RecruitmentErrorCode.JOB_HEADCOUNT_INVALID.of(headcount);
        }
        return headcount;
    }

    /** 投放渠道 id 列表 → 数字串快照 (非数字 REC-1056; 去重保序, 同考勤组 idSnapshot 口径) */
    private List<String> channelSnapshot(List<String> rawIds) {
        List<String> out = new ArrayList<>();
        for (String raw : (rawIds == null ? List.<String>of() : rawIds)) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id == null) {
                throw RecruitmentErrorCode.JOB_CHANNEL_INVALID.of(OaTexts.text(raw));
            }
            String normalized = String.valueOf(id);
            if (!out.contains(normalized)) {
                out.add(normalized);
            }
        }
        return out;
    }

    /** 面试时刻严格闸 (OaTime.MINUTE 单源格式 yyyy-MM-dd HH:mm; 空或非法 REC-1061) */
    private LocalDateTime requireDateTime(String raw) {
        if (!OaTexts.hasText(raw)) {
            throw RecruitmentErrorCode.INTERVIEW_TIME_INVALID.of(OaTexts.text(raw));
        }
        try {
            return LocalDateTime.parse(OaTexts.trim(raw), OaTime.MINUTE);
        } catch (DateTimeParseException e) {
            throw RecruitmentErrorCode.INTERVIEW_TIME_INVALID.of(OaTexts.trim(raw));
        }
    }

    /** 投递日期闸 (空 = 建档当日 OaTime.today 单点; 传值非法 REC-1040) */
    private LocalDate requireDate(String raw) {
        if (OaTexts.hasText(raw)) {
            LocalDate date = OaTime.parseDate(raw);
            if (date == null) {
                throw RecruitmentErrorCode.DATE_INVALID.of(OaTexts.trim(raw));
            }
            return date;
        }
        return OaTime.today();
    }
}
