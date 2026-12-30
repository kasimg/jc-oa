package com.jc.oa.hros.recruitment.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.recruitment.entity.RecruitmentChannelEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewStatusEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewWayEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentOfferStatusEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import com.jc.oa.hros.recruitment.mapper.RecruitmentChannelMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper;
import com.jc.oa.hros.recruitment.mapper.RecruitmentPositionRefMapper.PositionRow;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 招聘域表头列白名单注册表 (候选人 / 职位 / 面试 / Offer / 人才库 五页签)。
 */
@Component
@RequiredArgsConstructor
public class RecruitmentFilterRegistry {

    private static final String COL_STATUS = "status";
    private static final String COL_CAND_NAME = "candidateName";
    private static final String EXPR_CAND_NAME = "c.name";
    private static final String COL_POS_NAME = "positionName";
    private static final String RECRUITING_TRUE = "true";
    private static final String RECRUITING_FALSE = "false";
    private static final String RECRUITING_ON_TEXT = "招聘中";
    private static final String RECRUITING_OFF_TEXT = "停止招聘";
    private static final String TAGS_EXPR = "(SELECT string_agg(el, ',') FROM"
            + " jsonb_array_elements_text(tp.tags) AS el)";

    private final RecruitmentChannelMapper channelMapper;
    private final RecruitmentPositionRefMapper positionRefMapper;

    /** 候选人列白名单。 */
    public TableFilterRegistry candidatesRegistry() {
        Map<String, String> posLabels = positionLabels();
        Map<String, String> chanLabels = channelLabels();
        return TableFilterRegistry.builder()
                .textCol("name", EXPR_CAND_NAME, Set.of("name"))
                .textCol("mobile", "c.mobile", Set.of("mobile"))
                .textCol("intentPosition", "c.intent_position", Set.of("intentPosition"))
                .longDictCol(COL_POS_NAME, "c.position_id", "NULLIF(BTRIM(p.name), '')",
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS_NAME, "positionId"))
                .longDictCol("channelName", "c.channel_id", "NULLIF(BTRIM(ch.name), '')",
                        chanLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(chanLabels, kw),
                        Set.of("channelName", "channelId"))
                .intDictCol(COL_STATUS, "c.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, RecruitmentStageEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(RecruitmentStageEnum.values(),
                                RecruitmentStageEnum::code, RecruitmentStageEnum::text, kw),
                        Set.of(COL_STATUS))
                .dateCol("applyDate", "c.apply_date", Set.of("applyDate"))
                .build();
    }

    /** 招聘职位列白名单。 */
    public TableFilterRegistry jobsRegistry() {
        Map<String, String> posLabels = positionLabels();
        return TableFilterRegistry.builder()
                .textCol("title", "COALESCE(NULLIF(BTRIM(j.title), ''), p.name)", Set.of("title"))
                .longDictCol(COL_POS_NAME, "j.position_id", "NULLIF(BTRIM(p.name), '')",
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS_NAME, "positionId"))
                .stringDictCol("recruiting",
                        "CASE WHEN j.recruiting THEN 'true' ELSE 'false' END", null,
                        RecruitmentFilterRegistry::recruitingLabel,
                        RecruitmentFilterRegistry::matchRecruiting,
                        Set.of("recruiting"))
                .numberCol("headcount", "j.headcount", Set.of("headcount"))
                .numberCol("appliedCount", "COALESCE(ac.applied_count, 0)", Set.of("appliedCount"))
                .build();
    }

    /** 面试安排列白名单。 */
    public TableFilterRegistry interviewsRegistry() {
        return TableFilterRegistry.builder()
                .textCol(COL_CAND_NAME, EXPR_CAND_NAME, Set.of(COL_CAND_NAME))
                .dateCol("interviewAt", "timezone('Asia/Shanghai', i.interview_at)",
                        Set.of("interviewAt"))
                .intDictCol("way", "i.way",
                        raw -> TableFilterLabelSupport.intLabel(raw, RecruitmentInterviewWayEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(RecruitmentInterviewWayEnum.values(),
                                RecruitmentInterviewWayEnum::code,
                                RecruitmentInterviewWayEnum::text, kw),
                        Set.of("way", "wayText"))
                .textCol("place", "i.place", Set.of("place"))
                .intDictCol(COL_STATUS, "i.status",
                        raw -> TableFilterLabelSupport.intLabel(
                                raw, RecruitmentInterviewStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(
                                RecruitmentInterviewStatusEnum.values(),
                                RecruitmentInterviewStatusEnum::code,
                                RecruitmentInterviewStatusEnum::text, kw),
                        Set.of(COL_STATUS))
                .build();
    }

    /** Offer 列白名单。 */
    public TableFilterRegistry offersRegistry() {
        return TableFilterRegistry.builder()
                .textCol(COL_CAND_NAME, EXPR_CAND_NAME, Set.of(COL_CAND_NAME))
                .numberCol("salary", "o.salary_amount", Set.of("salary", "salaryAmount"))
                .dateCol("entryDate", "o.entry_date", Set.of("entryDate"))
                .dateCol("validUntil", "o.valid_until", Set.of("validUntil"))
                .intDictCol(COL_STATUS, "o.status",
                        raw -> TableFilterLabelSupport.intLabel(
                                raw, RecruitmentOfferStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(RecruitmentOfferStatusEnum.values(),
                                RecruitmentOfferStatusEnum::code,
                                RecruitmentOfferStatusEnum::text, kw),
                        Set.of(COL_STATUS))
                .dateCol("sentAt", "timezone('Asia/Shanghai', o.sent_at)", Set.of("sentAt"))
                .build();
    }

    /** 人才库列白名单。 */
    public TableFilterRegistry talentpoolsRegistry() {
        return TableFilterRegistry.builder()
                .textCol(COL_CAND_NAME, EXPR_CAND_NAME, Set.of(COL_CAND_NAME))
                .intDictCol(COL_STATUS, "c.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, RecruitmentStageEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(RecruitmentStageEnum.values(),
                                RecruitmentStageEnum::code, RecruitmentStageEnum::text, kw),
                        Set.of(COL_STATUS))
                .multiCol("tags", TAGS_EXPR, Set.of("tags"))
                .textCol("remark", "tp.remark", Set.of("remark"))
                .dateCol("joinedAt", "timezone('Asia/Shanghai', tp.created_at)", Set.of("joinedAt"))
                .build();
    }

    private Map<String, String> positionLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (PositionRow row : positionRefMapper.activePositions()) {
            out.put(String.valueOf(row.positionId()), OaTexts.text(row.name()));
        }
        return out;
    }

    private Map<String, String> channelLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (RecruitmentChannelEntity row : channelMapper.selectList(Wrappers.emptyWrapper())) {
            out.put(String.valueOf(row.getId()), OaTexts.text(row.getName()));
        }
        return out;
    }

    private static String recruitingLabel(String raw) {
        if (RECRUITING_TRUE.equals(raw)) {
            return RECRUITING_ON_TEXT;
        }
        if (RECRUITING_FALSE.equals(raw)) {
            return RECRUITING_OFF_TEXT;
        }
        return raw;
    }

    private static List<String> matchRecruiting(String kw) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        if (RECRUITING_ON_TEXT.toLowerCase(Locale.ROOT).contains(lower)) {
            matched.add(RECRUITING_TRUE);
        }
        if (RECRUITING_OFF_TEXT.toLowerCase(Locale.ROOT).contains(lower)) {
            matched.add(RECRUITING_FALSE);
        }
        return matched;
    }
}
