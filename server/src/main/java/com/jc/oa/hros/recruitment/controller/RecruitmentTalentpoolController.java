package com.jc.oa.hros.recruitment.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.recruitment.RecruitmentConstants;
import com.jc.oa.hros.recruitment.dto.RecruitmentIdRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolAddRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolUpdateRequest;
import com.jc.oa.hros.recruitment.dto.RecruitmentTalentpoolView;
import com.jc.oa.hros.recruitment.service.RecruitmentTalentpoolWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人才库写端点 (V116 深化第二刀): POST /api/recruitment/talentpool/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (REC-1xxx)。
 * 入池只许终局档 32/43/54 (REC-1081, 53 已入职转员工口径不归池〔自研定案〕),
 * 一人一池位 (REC-1082, partial unique 兜底, 出池后可再入);
 * update = 标签/备注全量覆盖不换人; remove = 出池软删 (档案与轨迹原样保留)。
 * 「转候选人重新跟进」不做 (漏斗不可逆 REC-1022, 后置登记); 激活/文件夹树/简历导入一律不做。
 */
@Tag(name = "招聘-人才库", description = "终局档候选人入池、池内整新、出池")
@RestController
@RequestMapping("/api/recruitment/talentpool")
@RequiredArgsConstructor
public class RecruitmentTalentpoolController {

    private final RecruitmentTalentpoolWriteService writeService;

    @RequiresPoint(RecruitmentConstants.TALENTPOOL_EDIT_POINT)
    @PostMapping("/add")
    @Operation(summary = "入池", description = "候选人查无 REC-1010; 非终局档 (32/43/54 之外) 拒 REC-1081; "
            + "已在池拒 REC-1082; 标签单项 ≤20 字 (REC-1083), trim 后空/重复归一跳过")
    public ApiResult<RecruitmentTalentpoolView> add(@Valid @RequestBody RecruitmentTalentpoolAddRequest req) {
        return ApiResult.ok(writeService.add(req));
    }

    @RequiresPoint(RecruitmentConstants.TALENTPOOL_EDIT_POINT)
    @PostMapping("/update")
    @Operation(summary = "池内整新", description = "标签/备注全量覆盖 (空数组 = 清标签); 不换候选人挂靠; "
            + "池位查无 REC-1080")
    public ApiResult<RecruitmentTalentpoolView> update(@Valid @RequestBody RecruitmentTalentpoolUpdateRequest req) {
        return ApiResult.ok(writeService.update(req));
    }

    @RequiresPoint(RecruitmentConstants.TALENTPOOL_EDIT_POINT)
    @PostMapping("/remove")
    @Operation(summary = "出池", description = "软删池位行 (查无 REC-1080); 候选人档案与漏斗轨迹原样保留, 可再入池")
    public ApiResult<Void> remove(@Valid @RequestBody RecruitmentIdRequest req) {
        writeService.remove(req);
        return ApiResult.ok(null);
    }
}
