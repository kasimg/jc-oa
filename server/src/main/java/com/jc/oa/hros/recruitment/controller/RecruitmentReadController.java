package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateInterviewsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateOffersReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateOptionsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidatesReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentChannelsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentFunnelReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobOptionsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentOfferReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentOffersReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolsReadResult;
import com.jc.oa.hros.recruitment.service.RecruitmentInterviewQueryService;
import com.jc.oa.hros.recruitment.service.RecruitmentJobQueryService;
import com.jc.oa.hros.recruitment.service.RecruitmentOfferQueryService;
import com.jc.oa.hros.recruitment.service.RecruitmentQueryService;
import com.jc.oa.hros.recruitment.service.RecruitmentTalentpoolQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 招聘域读端点: 渠道/候选人/漏斗/职位/面试/Offer/人才库 (分面端点见 {@link RecruitmentFacetReadController})。
 */
@Tag(name = "招聘-查询", description = "渠道/候选人/漏斗/职位/面试/Offer/人才库 (读)")
@RestController
@RequestMapping("/api/recruitment")
@RequiredArgsConstructor
public class RecruitmentReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final RecruitmentQueryService queryService;
    private final RecruitmentJobQueryService jobQueryService;
    private final RecruitmentInterviewQueryService interviewQueryService;
    private final RecruitmentOfferQueryService offerQueryService;
    private final RecruitmentTalentpoolQueryService talentpoolQueryService;

    @GetMapping("/channels")
    @Operation(summary = "渠道全量列表")
    public ApiResult<RecruitmentChannelsReadResult> channels() {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_CHANNELS,
                queryService.channelList(), roles.current(), RecruitmentChannelsReadResult::new));
    }

    @GetMapping("/candidates")
    @Operation(summary = "候选人分页")
    public ApiResult<RecruitmentCandidatesReadResult> candidates(
            @RequestParam(required = false) Long status,
            @RequestParam(required = false) String channelId,
            @RequestParam(required = false) String positionId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_CANDIDATES,
                queryService.candidatePage(status, OrgIdUtils.parseOrNull(channelId),
                        OrgIdUtils.parseOrNull(positionId), keyword,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), RecruitmentCandidatesReadResult::new));
    }

    @GetMapping("/candidate")
    @Operation(summary = "候选人详情")
    public ApiResult<RecruitmentCandidateReadResult> candidate(
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_CANDIDATE,
                queryService.candidateDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), RecruitmentCandidateReadResult::new));
    }

    @GetMapping("/funnel")
    @Operation(summary = "漏斗计数统计")
    public ApiResult<RecruitmentFunnelReadResult> funnel() {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_FUNNEL,
                queryService.funnel(), roles.current(), RecruitmentFunnelReadResult::new));
    }

    @GetMapping("/jobs")
    @Operation(summary = "招聘职位分页")
    public ApiResult<RecruitmentJobsReadResult> jobs(
            @RequestParam(required = false) Boolean recruiting,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_JOBS,
                jobQueryService.jobPage(recruiting, keyword, colFilters, sortKey, sortDir,
                        page, size),
                roles.current(), RecruitmentJobsReadResult::new));
    }

    @GetMapping("/candidates/options")
    @Operation(summary = "候选人候选")
    public ApiResult<RecruitmentCandidateOptionsReadResult> candidateOptions() {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_CANDIDATE_OPTIONS,
                queryService.candidateOptions(), roles.current(),
                RecruitmentCandidateOptionsReadResult::new));
    }

    @GetMapping("/jobs/options")
    @Operation(summary = "职位候选")
    public ApiResult<RecruitmentJobOptionsReadResult> jobOptions() {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_JOB_OPTIONS,
                jobQueryService.jobOptions(), roles.current(),
                RecruitmentJobOptionsReadResult::new));
    }

    @GetMapping("/job")
    @Operation(summary = "招聘职位详情")
    public ApiResult<RecruitmentJobReadResult> job(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_JOB,
                jobQueryService.jobDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), RecruitmentJobReadResult::new));
    }

    @GetMapping("/interviews")
    @Operation(summary = "面试全局分页")
    public ApiResult<RecruitmentInterviewsReadResult> interviews(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_INTERVIEWS,
                interviewQueryService.interviewPage(scope, status, keyword,
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), RecruitmentInterviewsReadResult::new));
    }

    @GetMapping("/candidate-interviews")
    @Operation(summary = "单候选人面试列表")
    public ApiResult<RecruitmentCandidateInterviewsReadResult> candidateInterviews(
            @RequestParam(required = false) String candidateId) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_CANDIDATE_INTERVIEWS,
                interviewQueryService.candidateInterviews(OrgIdUtils.parseOrNull(candidateId)),
                roles.current(), RecruitmentCandidateInterviewsReadResult::new));
    }

    @GetMapping("/offers")
    @Operation(summary = "Offer 全局分页")
    public ApiResult<RecruitmentOffersReadResult> offers(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_OFFERS,
                offerQueryService.offerPage(status, keyword, colFilters, sortKey, sortDir,
                        page, size),
                roles.current(), RecruitmentOffersReadResult::new));
    }

    @GetMapping("/offer")
    @Operation(summary = "Offer 详情")
    public ApiResult<RecruitmentOfferReadResult> offer(@RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_OFFER,
                offerQueryService.offerDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), RecruitmentOfferReadResult::new));
    }

    @GetMapping("/candidate-offers")
    @Operation(summary = "单候选人 Offer 列表")
    public ApiResult<RecruitmentCandidateOffersReadResult> candidateOffers(
            @RequestParam(required = false) String candidateId) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_CANDIDATE_OFFERS,
                offerQueryService.candidateOffers(OrgIdUtils.parseOrNull(candidateId)),
                roles.current(), RecruitmentCandidateOffersReadResult::new));
    }

    @GetMapping("/talentpools")
    @Operation(summary = "人才库分页")
    public ApiResult<RecruitmentTalentpoolsReadResult> talentpools(
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_TALENTPOOLS,
                talentpoolQueryService.poolPage(tag, keyword, colFilters, sortKey, sortDir,
                        page, size),
                roles.current(), RecruitmentTalentpoolsReadResult::new));
    }

    @GetMapping("/talentpool")
    @Operation(summary = "人才库详情")
    public ApiResult<RecruitmentTalentpoolReadResult> talentpool(
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_TALENTPOOL,
                talentpoolQueryService.poolDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), RecruitmentTalentpoolReadResult::new));
    }
}
