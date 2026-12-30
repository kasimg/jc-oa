package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOpTaskCloseRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskDailyRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskLeaderRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskMemberRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskSaveRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskSettleRequest;
import com.jc.oa.baseoperating.dto.BaseOpTaskUnlockRequest;
import com.jc.oa.baseoperating.service.BaseOperatingTaskWriteService;
import com.jc.oa.baseoperating.service.BaseOperatingTaskWriteService.MemberSaveView;
import com.jc.oa.baseoperating.service.BaseOperatingTaskWriteService.SettleActionView;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营任务、成员、代录日报与独立量结写端点。
 */
@Tag(name = "基地经营-任务写", description = "任务建改关 / 成员加退 / 代录日报 / 按月独立量结与解锁")
@RestController
@RequestMapping("/api/base-operating/tasks")
@RequiredArgsConstructor
public class BaseOperatingTaskWriteController {

    /** 写回执: 受影响任务或日报 id */
    public record OpTaskWriteView(long id) {
    }

    private final BaseOperatingTaskWriteService writeService;

    @PostMapping("/save")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_PROJECT_PARTY,
        BaseOperatingConstants.POINT_PROJECT_PRICE,
        BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE
    })
    @Operation(summary = "新建或编辑基地经营任务", description = "允许同项目×基地×执行计价明细建多条任务；基地侧限选已挂载本基地明细")
    public ApiResult<OpTaskWriteView> save(@Valid @RequestBody BaseOpTaskSaveRequest req) {
        return ApiResult.ok(new OpTaskWriteView(writeService.save(req)));
    }

    @PostMapping("/close")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_PROJECT_PARTY,
        BaseOperatingConstants.POINT_PROJECT_PRICE,
        BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE
    })
    @Operation(summary = "完成或终止基地经营任务", description = "status: 2 已完成 / 3 已终止")
    public ApiResult<Void> close(@Valid @RequestBody BaseOpTaskCloseRequest req) {
        writeService.close(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/leader")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_PROJECT_PARTY,
        BaseOperatingConstants.POINT_PROJECT_PRICE,
        BaseOperatingConstants.POINT_LEGACY_TASK_MANAGE
    })
    @Operation(summary = "更换基地经营任务负责人", description = "负责人须为在职员工")
    public ApiResult<Void> leader(@Valid @RequestBody BaseOpTaskLeaderRequest req) {
        writeService.leader(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/member")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_LEGACY_TASK_MEMBER
    })
    @Operation(summary = "绑定或移除基地经营任务成员", description = "允许添加 HQ 或他基地临时支援人员，返回外部支援警示")
    public ApiResult<MemberSaveView> member(@Valid @RequestBody BaseOpTaskMemberRequest req) {
        return ApiResult.ok(writeService.member(req));
    }

    @PostMapping("/daily")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_LEGACY_TASK_MEMBER
    })
    @Operation(summary = "代录或修正日报", description = "量结前可代录或修改，值变记入 base_task_daily_log；生效中量结月锁定禁改")
    public ApiResult<OpTaskWriteView> daily(@Valid @RequestBody BaseOpTaskDailyRequest req) {
        return ApiResult.ok(new OpTaskWriteView(writeService.proxyDaily(req)));
    }

    @PostMapping("/settle")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_LEGACY_TASK_MEMBER
    })
    @Operation(summary = "按月独立量结", description = "追加新量结版本并固化逐人逐日原始产量快照；后月已结不阻断前月")
    public ApiResult<SettleActionView> settle(@Valid @RequestBody BaseOpTaskSettleRequest req) {
        return ApiResult.ok(writeService.settle(req));
    }

    @PostMapping("/unlock")
    @RequiresPoint({
        BaseOperatingConstants.POINT_TASK,
        BaseOperatingConstants.POINT_LEGACY_TASK_MEMBER
    })
    @Operation(summary = "解锁月度量结", description = "解除当月日报锁，保留历次版本与快照供追溯，后月已结不限制解锁前月")
    public ApiResult<SettleActionView> unlock(@Valid @RequestBody BaseOpTaskUnlockRequest req) {
        return ApiResult.ok(writeService.unlock(req));
    }
}
