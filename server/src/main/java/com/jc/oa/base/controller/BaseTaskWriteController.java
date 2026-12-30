package com.jc.oa.base.controller;

import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.dto.BaseOperatingToggleRequest;
import com.jc.oa.base.dto.BaseSaveRequest;
import com.jc.oa.base.dto.BaseStatusRequest;
import com.jc.oa.base.dto.BaseTaskCloseRequest;
import com.jc.oa.base.dto.BaseTaskDailyRequest;
import com.jc.oa.base.dto.BaseTaskFloorQtyRequest;
import com.jc.oa.base.dto.BaseTaskLeaderRequest;
import com.jc.oa.base.dto.BaseTaskMemberRequest;
import com.jc.oa.base.dto.BaseTaskSaveRequest;
import com.jc.oa.base.dto.BaseTaskSettleRequest;
import com.jc.oa.base.service.BaseDailyWriteService;
import com.jc.oa.base.service.BaseInfoWriteService;
import com.jc.oa.base.service.BaseMemberWriteService;
import com.jc.oa.base.service.BaseSettleWriteService;
import com.jc.oa.base.service.BaseTaskWriteService;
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
 * 基地域写端点 (八口; HTTP 恒 200, 业务失败走 envelope code BASE-1xxx)。
 *
 * <p>七口挂功能点: 基地档案 act:base.edit / 项目侧任务 act:basetask.manage /
 * 负责人侧 act:basetask.member (V219 默认只授 admin, 权限页发放)。
 * 日报一口<b>刻意不挂点</b>: 在册成员自填 + 任务负责人代改的当事人业务闸是真闸
 * (BaseAccessValidator.requireDailyAuthor + checkDaily 在册/未结月校验),
 * 照任务中心「当事人业务闸」先例进 ArchUnit WRITE_ENDPOINT_ALLOWLIST。</p>
 *
 * @param record WriteView 写回执 (前端原地刷新用)
 */
@Tag(name = "基地管理-写", description = "基地档案/任务/成员/日报/月度量结")
@RestController
@RequestMapping("/api/base")
@RequiredArgsConstructor
public class BaseTaskWriteController {

    private final BaseInfoWriteService infoWrite;
    private final BaseTaskWriteService taskWrite;
    private final BaseMemberWriteService memberWrite;
    private final BaseDailyWriteService dailyWrite;
    private final BaseSettleWriteService settleWrite;

    /** 写回执: 受影响行 id */
    public record WriteView(long id) {
    }

    // ---------- 基地档案 (act:base.edit) ----------

    @PostMapping("/save")
    @RequiresPoint(BaseConstants.POINT_BASE_EDIT)
    @Operation(summary = "基地新建/编辑", description = "id 空 = 新建; 节点必须是分公司/子公司/"
            + "分支机构边界类型 (BASE-1003), 一对一与编码唯一 (BASE-1004/1006)")
    public ApiResult<WriteView> save(@Valid @RequestBody BaseSaveRequest req) {
        return ApiResult.ok(new WriteView(infoWrite.save(req)));
    }

    @PostMapping("/status")
    @RequiresPoint(BaseConstants.POINT_BASE_EDIT)
    @Operation(summary = "基地启停", description = "status 1 启用 / 2 停用 (BASE-1031 值域外)")
    public ApiResult<Void> status(@Valid @RequestBody BaseStatusRequest req) {
        infoWrite.status(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/operating/toggle")
    @RequiresPoint(BaseConstants.POINT_BASE_EDIT)
    @Operation(summary = "切换启用基地经营核算", description = "开启前校验边界类型、一对一与三互斥（含镇江保密区互斥）")
    public ApiResult<Void> operatingToggle(@Valid @RequestBody BaseOperatingToggleRequest req) {
        infoWrite.operatingToggle(req);
        return ApiResult.ok(null);
    }

    // ---------- 任务项目侧 (act:basetask.manage) ----------

    @PostMapping("/task/save")
    @RequiresPoint(BaseConstants.POINT_TASK_MANAGE)
    @Operation(summary = "任务新建/编辑", description = "id 空 = 新建 (一条计价配置: 组合+保底量, "
            + "项目×基地×组合唯一 BASE-1008); 编辑只改标题/备注/保底量; "
            + "只有项目负责人 (BASE-1011)")
    public ApiResult<WriteView> taskSave(@Valid @RequestBody BaseTaskSaveRequest req) {
        return ApiResult.ok(new WriteView(taskWrite.save(req)));
    }

    @PostMapping("/task/close")
    @RequiresPoint(BaseConstants.POINT_TASK_MANAGE)
    @Operation(summary = "任务完成/终止", description = "status 2 已完成 / 3 已终止; 终态停填"
            + "日报, 已产生的量与量结照算 (BASE-1010)")
    public ApiResult<Void> taskClose(@Valid @RequestBody BaseTaskCloseRequest req) {
        taskWrite.close(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/task/leader")
    @RequiresPoint(BaseConstants.POINT_TASK_MANAGE)
    @Operation(summary = "任务换负责人", description = "负责人必须是在职员工 (BASE-1030); "
            + "负责人只管基地侧业务, 不能碰项目")
    public ApiResult<Void> taskLeader(@Valid @RequestBody BaseTaskLeaderRequest req) {
        taskWrite.leader(req);
        return ApiResult.ok(null);
    }

    // ---------- 任务负责人侧 (act:basetask.member) ----------

    @PostMapping("/task/member")
    @RequiresPoint(BaseConstants.POINT_TASK_MEMBER)
    @Operation(summary = "成员绑/解", description = "action 1 绑定 (joinDate 可空=今天) / "
            + "2 退出 (quit=今天); 员工须在职 (BASE-1017), 重复绑定拒 (BASE-1018)")
    public ApiResult<Void> member(@Valid @RequestBody BaseTaskMemberRequest req) {
        memberWrite.member(req);
        return ApiResult.ok(null);
    }

    @PostMapping("/task/settle")
    @RequiresPoint(BaseConstants.POINT_TASK_MEMBER)
    @Operation(summary = "月度量结", description = "ym「yyyy-MM」; 点结 = 当月量定稿 "
            + "(各人超量值冻结, 薪酬闸依据; 该月日报禁改); 同月重结=覆盖重算, 有更晚结算的"
            + "早期月拒 (BASE-1029); 每次点结/重结落量结留痕快照 (base_task_settle_log) "
            + "并站内信通知组内成员 (V238)")
    public ApiResult<WriteView> settle(@Valid @RequestBody BaseTaskSettleRequest req) {
        return ApiResult.ok(new WriteView(settleWrite.settle(req)));
    }

    @PostMapping("/task/floor-qty")
    @RequiresPoint(BaseConstants.POINT_TASK_MEMBER)
    @Operation(summary = "保底量后设", description = "V238 定案 20②: 保底量不随任务下发, "
            + "任务负责人点结前随时可设 (0 = 无保底全量计件); 当月已点结拒 (BASE-1040, "
            + "与日报同款月锁); 超量永远按点结时刻保底现算冻结")
    public ApiResult<Void> floorQty(@Valid @RequestBody BaseTaskFloorQtyRequest req) {
        taskWrite.floorQty(req);
        return ApiResult.ok(null);
    }

    // ---------- 日报 (当事人闸, 不挂点 —— ArchUnit WRITE_ENDPOINT_ALLOWLIST) ----------

    @PostMapping("/task/daily")
    @Operation(summary = "任务日报", description = "在册成员自填 (empId 空=自己) 或任务负责人"
            + "代改; reportDate 可空=今天, 未结月可补填历史日, 同天重填覆盖; 一任务一单位只报单量")
    public ApiResult<WriteView> daily(@Valid @RequestBody BaseTaskDailyRequest req) {
        return ApiResult.ok(new WriteView(dailyWrite.daily(req)));
    }
}
