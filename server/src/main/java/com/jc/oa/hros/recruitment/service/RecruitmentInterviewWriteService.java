package com.jc.oa.hros.recruitment.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.recruitment.RecruitmentErrorCode;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewCancelRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewFinishRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewView;
import com.jc.oa.hros.recruitment.entity.RecruitmentCandidateEntity;
import com.jc.oa.hros.recruitment.entity.RecruitmentInterviewEntity;
import com.jc.oa.hros.recruitment.enums.RecruitmentInterviewStatusEnum;
import com.jc.oa.hros.recruitment.enums.RecruitmentStageEnum;
import com.jc.oa.hros.recruitment.factory.RecruitmentFactory;
import com.jc.oa.hros.recruitment.mapper.RecruitmentInterviewMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 面试安排写服务: 新建/改 (待面期)、结果登记 (完成/爽约)、取消。
 * 联动口径〔自研定案, 原站新建面试端点未取证 recruitment.md §3.5〕:
 * ① 新建要求候选人处于 31 初筛通过 或 40 面试中 (REC-1064) —— 40 档允许追加多轮
 *   (一轮一条记录, 无轮次列), 终局档与 30/50 一律拒;
 * ② 编辑只改「时刻/形式/地点/备注」且不重查候选人档位
 *   (时刻填错要能改, 不该被档位拦〔自研定案〕); 状态与结果意见不在 save 面 (只经 finish/cancel 改);
 * ③ 待面态是唯一的可变窗口: 完成/爽约/取消皆定格 (REC-1065)。
 * 不做日历冲突检测与面试官额度校验 (原站 query_validate_info 族〔待探测〕, YAGNI)。
 */
@Service
@RequiredArgsConstructor
public class RecruitmentInterviewWriteService {

    private final RecruitmentInterviewMapper interviewMapper;
    private final RecruitmentInterviewQueryService interviewQueryService;
    private final RecruitmentQueryService queryService;
    private final RecruitmentFactory factory;

    /** 新增/编辑合一: id 空 = 新建 (恒 1 待面 + 档位闸); 回显面试行 (含候选人姓名与职位名) */
    @Transactional
    public RecruitmentInterviewView save(RecruitmentInterviewSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        RecruitmentInterviewEntity current = id == null ? null
                : RecruitmentErrorCode.INTERVIEW_NOT_FOUND
                        .require(interviewQueryService.findInterviewOrNull(id));
        RecruitmentInterviewEntity entity = factory.interview(req);
        if (current != null) {
            assertPending(current);
            entity.setId(current.getId());
            entity.setStatus(current.getStatus());
            interviewMapper.updateById(entity);
        } else {
            assertStageAllowsNewInterview(entity.getCandidateId());
            entity.setStatus(RecruitmentInterviewStatusEnum.PENDING.code());
            interviewMapper.insert(entity);
        }
        return interviewQueryService.interviewDetail(entity.getId());
    }

    /** 结果登记: 待面 → 2 完成 / 3 爽约 (REC-1063 码闸, REC-1065 定格闸); opinion 落结果意见列 */
    @Transactional
    public RecruitmentInterviewView finish(RecruitmentInterviewFinishRequest req) {
        RecruitmentInterviewEntity interview = RecruitmentErrorCode.INTERVIEW_NOT_FOUND.require(
                interviewQueryService.findInterviewOrNull(OrgIdUtils.parseOrNull(req.id())));
        assertPending(interview);
        RecruitmentInterviewStatusEnum result = factory.requireResult(req.result());
        interview.setStatus(result.code());
        interview.setOpinion(OaTexts.blankToNull(OaTexts.trim(req.opinion())));
        interviewMapper.updateById(interview);
        return interviewQueryService.interviewDetail(interview.getId());
    }

    /** 取消: 待面 → 4 取消 (照原站 cancel 带 reason〔包 §2.4〕; reason 空 = 原备注不动) */
    @Transactional
    public RecruitmentInterviewView cancel(RecruitmentInterviewCancelRequest req) {
        RecruitmentInterviewEntity interview = RecruitmentErrorCode.INTERVIEW_NOT_FOUND.require(
                interviewQueryService.findInterviewOrNull(OrgIdUtils.parseOrNull(req.id())));
        assertPending(interview);
        String reason = OaTexts.blankToNull(OaTexts.trim(req.reason()));
        interview.setStatus(RecruitmentInterviewStatusEnum.CANCELLED.code());
        if (reason != null) {
            interview.setRemark(reason);
        }
        interviewMapper.updateById(interview);
        return interviewQueryService.interviewDetail(interview.getId());
    }

    /** 排面档位闸 (仅新建路径; 候选人查无 REC-1010, 档位非 31/40 拒 REC-1064) */
    private void assertStageAllowsNewInterview(Long candidateId) {
        RecruitmentCandidateEntity candidate = RecruitmentErrorCode.CANDIDATE_NOT_FOUND
                .require(queryService.findCandidateOrNull(candidateId));
        RecruitmentStageEnum stage = RecruitmentStageEnum.ofCode(candidate.getStatus());
        if (stage != RecruitmentStageEnum.SCREEN_PASSED && stage != RecruitmentStageEnum.INTERVIEWING) {
            throw RecruitmentErrorCode.INTERVIEW_STAGE_NOT_ALLOWED
                    .of(RecruitmentStageEnum.textOf(candidate.getStatus()));
        }
    }

    /** 待面窗口闸 (非待面 = 定格态, 不可改/登记/取消 REC-1065) */
    private void assertPending(RecruitmentInterviewEntity interview) {
        RecruitmentInterviewStatusEnum status =
                RecruitmentInterviewStatusEnum.ofCode(interview.getStatus());
        if (status != null && status.settled()) {
            throw RecruitmentErrorCode.INTERVIEW_NOT_PENDING.of(status.text());
        }
    }
}
