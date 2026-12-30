package com.jc.oa.settle.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.settle.dto.SettleMyTasksView;
import com.jc.oa.settle.service.SettleQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 移动端聚合读端点 (非 readKey 行集): 按会话身份过滤的待办两桶, 天然无越权面 ——
 * 不走 ReadGate (读闸管「域行集窄化」, 这里没有行集可裁), ArchUnit 读豁免登记有据。
 */
@Tag(name = "结算移动端", description = "移动端按人待办 (app 专用聚合)")
@RestController
@RequestMapping("/api/settle")
@RequiredArgsConstructor
public class SettleMobileReadController {

    private final SettleQueryService settleQueryService;

    @GetMapping("/my-tasks")
    @Operation(summary = "移动端按人待办",
            description = "pending=待我办 (链上 1/3/4 号位按行级资格; 2 待供应商不出 app), mine=我发起; "
                    + "actions 服务端按 状态×资格 下发原生动作, app 直发按钮")
    public ApiResult<SettleMyTasksView> myTasks() {
        return ApiResult.ok(settleQueryService.myTasks());
    }
}
