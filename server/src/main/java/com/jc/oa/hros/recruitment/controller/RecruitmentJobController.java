package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobSaveRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentJobView;
import com.jc.oa.hros.recruitment.service.RecruitmentJobWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 招聘职位写端点 (V114 深化第一刀): POST /api/recruitment/job/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (REC-1xxx)。
 * 职位主数据复用 org hros_position, 本域只维护招聘扩展档 (一岗位一条 REC-1052);
 * 在招开关只经 toggle 改 (save 不碰), 删除受候选人挂档守卫 (REC-1054)。
 * 原站职位审批链/发布到外部招聘网站/批量族/Excel 导入职位一律不做 (recruitment.md 回填)。
 */
@Tag(name = "招聘-职位", description = "招聘职位新增/编辑、开停招聘、删除")
@RestController
@RequestMapping("/api/recruitment/job")
@RequiredArgsConstructor
public class RecruitmentJobController {

    private final RecruitmentJobWriteService writeService;

    @RequiresPoint(RecruitmentConstants.JOB_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑招聘职位", description = "id 空 = 新增 (默认在招); positionId 挂 org 既有岗位 "
            + "(查无 REC-1051)、一岗位一条在招记录 (REC-1052)、人数 1~999 (REC-1053)、"
            + "投放渠道须未删 (REC-1056); title 空 = 回落岗位名")
    public ApiResult<RecruitmentJobView> save(@Valid @RequestBody RecruitmentJobSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(RecruitmentConstants.JOB_EDIT_POINT)
    @PostMapping("/toggle")
    @Operation(summary = "开/关招聘", description = "翻转在招开关 (停招后候选人不可新挂 REC-1055, 既有挂档不清退); "
            + "查无/非数字 id REC-1050; 回显职位行")
    public ApiResult<RecruitmentJobView> toggle(@Valid @RequestBody RecruitmentIdRequest req) {
        return ApiResult.ok(writeService.toggle(req));
    }

    @RequiresPoint(RecruitmentConstants.JOB_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除招聘职位", description = "逻辑删 (软删行不占岗位唯一位); "
            + "该岗位仍有候选人投递记录不可删 REC-1054")
    public ApiResult<Void> delete(@Valid @RequestBody RecruitmentIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
