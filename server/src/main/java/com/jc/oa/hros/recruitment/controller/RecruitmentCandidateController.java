package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateDetailView;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentCandidateTransitionRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.service.RecruitmentCandidateWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 候选人写端点: POST /api/recruitment/candidate/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (REC-1xxx)。
 * 建档/编辑不碰状态列 (档位只经 transition 改); 状态机单源 RecruitmentStageEnum,
 * V114 起可挂招聘职位 (闸见 save 描述); Offer/转人才库/批量操作族本刀仍不做 (recruitment.md 回填)。
 */
@Tag(name = "招聘-候选人", description = "候选人建档/编辑、漏斗状态流转、删除")
@RestController
@RequestMapping("/api/recruitment/candidate")
@RequiredArgsConstructor
public class RecruitmentCandidateController {

    private final RecruitmentCandidateWriteService writeService;

    @RequiresPoint(RecruitmentConstants.CANDIDATE_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "建档/编辑候选人", description = "id 空 = 建档 (恒 30 待初筛 + 建档留痕行); "
            + "手机 11 位闸 (REC-1011)、渠道存在且可挂 (REC-1001/1004)、同渠道同手机防撞档 (REC-1012); "
            + "投递日期空 = 建档当日 (REC-1040 格式闸); "
            + "positionId 可空增量: 挂 org 岗位 (REC-1051)、须有招聘扩展档 (REC-1057)、停招拦新挂 (REC-1055)")
    public ApiResult<RecruitmentCandidateDetailView> save(@Valid @RequestBody RecruitmentCandidateSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(RecruitmentConstants.CANDIDATE_EDIT_POINT)
    @PostMapping("/transition")
    @Operation(summary = "漏斗状态流转", description = "单链许可 30→{31,32}, 31→{40,32}, 40→{50,43}, 50→{53,54}; "
            + "非法码 REC-1020 / 非法跃迁 REC-1021 / 终局不可逆 REC-1022; 成功落一行流转留痕 (备注可空); "
            + "40→50/43 追加轻闸: 须至少一场已完成面试 REC-1066〔自研定案: 不传面试 id, 引用由后端按候选人现查〕")
    public ApiResult<RecruitmentCandidateDetailView> transition(
            @Valid @RequestBody RecruitmentCandidateTransitionRequest req) {
        return ApiResult.ok(writeService.transition(req));
    }

    @RequiresPoint(RecruitmentConstants.CANDIDATE_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除候选人", description = "逻辑删 (软删行不占撞档位); 查无 REC-1010")
    public ApiResult<Void> delete(@Valid @RequestBody RecruitmentIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
