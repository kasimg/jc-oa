package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidatesReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobsReadResult;
import com.jc.oa.hros.recruitment.dto.RecruitmentOffersReadResult;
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
 * 招聘域表头交叉分面读端点: /candidates/facets /jobs/facets /interviews/facets /offers/facets /talentpools/facets。
 */
@Tag(name = "招聘-分面", description = "招聘五页签表头交叉分面读")
@RestController
@RequestMapping("/api/recruitment")
@RequiredArgsConstructor
public class RecruitmentFacetReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final RecruitmentQueryService queryService;
    private final RecruitmentJobQueryService jobQueryService;
    private final RecruitmentInterviewQueryService interviewQueryService;
    private final RecruitmentOfferQueryService offerQueryService;
    private final RecruitmentTalentpoolQueryService talentpoolQueryService;

    @GetMapping("/candidates/facets")
    @Operation(summary = "候选人列交叉分面")
    public ApiResult<RecruitmentCandidatesReadResult> candidateFacets(
            @RequestParam(required = false) Long status,
            @RequestParam(required = false) String channelId,
            @RequestParam(required = false) String positionId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_CANDIDATES,
                queryService.candidateFacets(status, OrgIdUtils.parseOrNull(channelId),
                        OrgIdUtils.parseOrNull(positionId), keyword,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), RecruitmentCandidatesReadResult::new));
    }

    @GetMapping("/jobs/facets")
    @Operation(summary = "招聘职位列交叉分面")
    public ApiResult<RecruitmentJobsReadResult> jobFacets(
            @RequestParam(required = false) Boolean recruiting,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_JOBS,
                jobQueryService.jobFacets(recruiting, keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), RecruitmentJobsReadResult::new));
    }

    @GetMapping("/interviews/facets")
    @Operation(summary = "面试安排列交叉分面")
    public ApiResult<RecruitmentInterviewsReadResult> interviewFacets(
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_INTERVIEWS,
                interviewQueryService.interviewFacets(scope, status, keyword,
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), RecruitmentInterviewsReadResult::new));
    }

    @GetMapping("/offers/facets")
    @Operation(summary = "Offer 列交叉分面")
    public ApiResult<RecruitmentOffersReadResult> offerFacets(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_OFFERS,
                offerQueryService.offerFacets(status, keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), RecruitmentOffersReadResult::new));
    }

    @GetMapping("/talentpools/facets")
    @Operation(summary = "人才库列交叉分面")
    public ApiResult<RecruitmentTalentpoolsReadResult> talentpoolFacets(
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(RecruitmentConstants.KEY_TALENTPOOLS,
                talentpoolQueryService.poolFacets(tag, keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), RecruitmentTalentpoolsReadResult::new));
    }
}
