package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewCancelRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewFinishRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentInterviewView;
import com.jc.oa.hros.recruitment.service.RecruitmentInterviewWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 面试安排写端点 (V114 深化第一刀): POST /api/recruitment/interview/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (REC-1xxx)。
 * 新建要求候选人处于 31 初筛通过 或 40 面试中 (REC-1064, 40 档可追加多轮);
 * 待面态是唯一可变窗口 —— finish 落完成/爽约 + 结果意见, cancel 落取消 + 原因;
 * 候选人 40→50/43 跃迁须有已完成面试 (闸在 candidate/transition, REC-1066)。
 * 面试官多选、评价模板、签到码、邀约通知、日历冲突检测不做 (recruitment.md 回填)。
 */
@Tag(name = "招聘-面试", description = "面试新建/编辑、结果登记、取消")
@RestController
@RequestMapping("/api/recruitment/interview")
@RequiredArgsConstructor
public class RecruitmentInterviewController {

    private final RecruitmentInterviewWriteService writeService;

    @RequiresPoint(RecruitmentConstants.INTERVIEW_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新建/编辑面试", description = "id 空 = 新建 (恒 1 待面; 候选人档位非 31/40 拒 REC-1064); "
            + "时刻严格 yyyy-MM-dd HH:mm (REC-1061)、形式 1 现场/2 电话/3 视频 (REC-1062); "
            + "编辑只改时刻/形式/地点/备注, 定格态不可改 REC-1065")
    public ApiResult<RecruitmentInterviewView> save(@Valid @RequestBody RecruitmentInterviewSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(RecruitmentConstants.INTERVIEW_EDIT_POINT)
    @PostMapping("/finish")
    @Operation(summary = "登记面试结果", description = "待面 → 2 完成 / 3 爽约 (其余码 REC-1063); "
            + "opinion = 结果意见留痕; 已完成面试是候选人进录用/淘汰结论的前置证据 (REC-1066)")
    public ApiResult<RecruitmentInterviewView> finish(@Valid @RequestBody RecruitmentInterviewFinishRequest req) {
        return ApiResult.ok(writeService.finish(req));
    }

    @RequiresPoint(RecruitmentConstants.INTERVIEW_EDIT_POINT)
    @PostMapping("/cancel")
    @Operation(summary = "取消面试", description = "待面 → 4 取消 (定格态不可再变 REC-1065); "
            + "reason 折写备注位, 空 = 原备注不动")
    public ApiResult<RecruitmentInterviewView> cancel(@Valid @RequestBody RecruitmentInterviewCancelRequest req) {
        return ApiResult.ok(writeService.cancel(req));
    }
}
