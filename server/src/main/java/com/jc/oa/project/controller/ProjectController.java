package com.jc.oa.project.controller;

import com.jc.oa.project.ProjectConstants;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.project.dto.ProjectAdvanceRequest;
import com.jc.oa.project.dto.ProjectDailyAddRequest;
import com.jc.oa.project.dto.ProjectDeleteApplyRequest;
import com.jc.oa.project.dto.ProjectDeleteApplyResult;
import com.jc.oa.project.dto.ProjectDetailBaseMountRequest;
import com.jc.oa.project.dto.ProjectDailyDelRequest;
import com.jc.oa.project.dto.ProjectMemberRequest;
import com.jc.oa.project.dto.ProjectPartyRemoveRequest;
import com.jc.oa.project.dto.ProjectPartyRequest;
import com.jc.oa.project.dto.ProjectRangeDelRequest;
import com.jc.oa.project.dto.ProjectRecycleRequest;
import com.jc.oa.project.dto.ProjectRangeSaveRequest;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.dto.ProjectTerminateRequest;
import com.jc.oa.project.dto.ProjectUrgeRequest;
import com.jc.oa.project.service.ProjectBasePricingWriteService;
import com.jc.oa.project.service.ProjectDailyService;
import com.jc.oa.project.service.ProjectDeleteWriteService;
import com.jc.oa.project.service.ProjectPricingService;
import com.jc.oa.project.service.ProjectRangeService;
import com.jc.oa.project.service.ProjectRecycleWriteService;
import com.jc.oa.project.service.ProjectWriteService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目域写端点 (契约 §2) —— 动作式 POST /api/project/&lt;action&gt;, 动作名 = 契约 §2
 * 「前端函数」列 (接线时 src/data/projects.ts 实现同名函数)。HTTP 恒 200,
 * 业务失败走 envelope code (PRJ-0001~0005); 返回 data = 重读后的该行聚合 (前端「重注该行」)。
 * 操作人一律会话 sys_user.nickname (A4), 请求体不含 who。
 * 服务面按 checkstyle 300 行上限拆四件: 主档面/日报面/供应商计价面/价格区间面。
 *
 * <p>返回行端点脱敏走 Jackson 三件套 (PR4-4.3): 嵌套 ProjectItemView/ProjectPricingLineView/
 * ProjectRangeView 挂 @JsonFilter+@PolicyKey(projects)+ap/ar @Masked(HIDE), money=false 基线
 * (pm/employee/hr/supplier, pm 另按基线默认 seed 保留 ap, V45) 序列化时整字段不发 —— 逐字节由
 * golden-face4 存真钉 (老链 narrowKey 递归删键轨随 FA2 末刀退役)。</p>
 */
@Tag(name = "项目管理", description = "项目主档/状态机/供应商计价区间/日报")
@RestController
@RequestMapping("/api/project")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectWriteService writeService;
    private final ProjectRecycleWriteService recycleWriteService;
    private final ProjectDailyService dailyService;
    private final ProjectPricingService pricingService;
    private final ProjectBasePricingWriteService basePricingService;
    private final ProjectRangeService rangeService;
    private final ProjectDeleteWriteService deleteWriteService;
    @RequiresPoint(ProjectConstants.CREATE_POINT)
    @PostMapping("/create")
    public ApiResult<ProjectRowView> create(@Valid @RequestBody ProjectSaveRequest req) {
        return ApiResult.ok(writeService.create(req));
    }

    @RequiresPoint(ProjectConstants.STAGES_POINT)
    @PostMapping("/update")
    public ApiResult<ProjectRowView> update(@Valid @RequestBody ProjectSaveRequest req) {
        return ApiResult.ok(writeService.update(req));
    }

    @RequiresPoint({ProjectConstants.STATUS_EXEC, ProjectConstants.STATUS_ACCEPT,
            ProjectConstants.STATUS_RECON, ProjectConstants.STATUS_INVOICE, ProjectConstants.STATUS_PAID})
    @PostMapping("/advance")
    public ApiResult<ProjectRowView> advance(@Valid @RequestBody ProjectAdvanceRequest req) {
        return ApiResult.ok(writeService.advance(req));
    }

    /** 状态逆流转: 已收款 → 执行中 (月度轮回重新执行; 原因必填 PRJ-0069) */
    @RequiresPoint(ProjectConstants.STATUS_RECYCLE)
    @PostMapping("/recycle")
    public ApiResult<ProjectRowView> recycle(@Valid @RequestBody ProjectRecycleRequest req) {
        return ApiResult.ok(recycleWriteService.recycle(req));
    }

    @RequiresPoint(ProjectConstants.STATUS_EXEC)
    @PostMapping("/terminate")
    public ApiResult<ProjectRowView> terminate(@Valid @RequestBody ProjectTerminateRequest req) {
        return ApiResult.ok(writeService.terminate(req));
    }

    @RequiresPoint(ProjectConstants.PARTY_POINT)
    @PostMapping("/party-add")
    public ApiResult<ProjectRowView> partyAdd(@Valid @RequestBody ProjectPartyRequest req) {
        return ApiResult.ok(pricingService.partyAdd(req));
    }

    @RequiresPoint(ProjectConstants.PRICE_POINT)
    @PostMapping("/pricing-save")
    public ApiResult<ProjectRowView> pricingSave(@Valid @RequestBody ProjectPartyRequest req) {
        return ApiResult.ok(pricingService.pricingSave(req));
    }

    @RequiresPoint(ProjectConstants.PRICE_POINT)
    @PostMapping("/party-remove")
    public ApiResult<ProjectRowView> partyRemove(@Valid @RequestBody ProjectPartyRemoveRequest req) {
        return ApiResult.ok(pricingService.partyRemove(req));
    }

    @RequiresPoint(ProjectConstants.PRICE_POINT)
    @PostMapping("/detail-bases-save")
    public ApiResult<ProjectRowView> detailBasesSave(@Valid @RequestBody ProjectDetailBaseMountRequest req) {
        return ApiResult.ok(basePricingService.saveDetailBases(req));
    }

    @RequiresPoint(ProjectConstants.PRICE_POINT)
    @PostMapping("/range-save")
    public ApiResult<ProjectRowView> rangeSave(@Valid @RequestBody ProjectRangeSaveRequest req) {
        return ApiResult.ok(rangeService.rangeSave(req));
    }

    @RequiresPoint(ProjectConstants.PRICE_POINT)
    @PostMapping("/range-del")
    public ApiResult<ProjectRowView> rangeDel(@Valid @RequestBody ProjectRangeDelRequest req) {
        return ApiResult.ok(rangeService.rangeDel(req));
    }

    @RequiresPoint(ProjectConstants.DAILY_POINT)
    @PostMapping("/daily-add")
    public ApiResult<ProjectRowView> dailyAdd(@Valid @RequestBody ProjectDailyAddRequest req) {
        return ApiResult.ok(dailyService.dailyAdd(req));
    }

    @RequiresPoint(ProjectConstants.DAILY_POINT)
    @PostMapping("/daily-del")
    public ApiResult<ProjectRowView> dailyDel(@Valid @RequestBody ProjectDailyDelRequest req) {
        return ApiResult.ok(dailyService.dailyDel(req));
    }

    @RequiresPoint(ProjectConstants.PARTY_POINT)
    @PostMapping("/member-add")
    public ApiResult<ProjectRowView> memberAdd(@Valid @RequestBody ProjectMemberRequest req) {
        return ApiResult.ok(writeService.memberAdd(req));
    }

    @RequiresPoint(ProjectConstants.PARTY_POINT)
    @PostMapping("/urge")
    public ApiResult<ProjectRowView> urge(@Valid @RequestBody ProjectUrgeRequest req) {
        return ApiResult.ok(writeService.urge(req));
    }

    @RequiresPoint(ProjectConstants.DELETE_POINT)
    @PostMapping("/delete-apply")
    public ApiResult<ProjectDeleteApplyResult> deleteApply(
            @Valid @RequestBody ProjectDeleteApplyRequest req) {
        return ApiResult.ok(deleteWriteService.applyDelete(req));
    }
}
