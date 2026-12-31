package com.jc.oa.asset.controller;

import com.jc.oa.asset.dto.AssetDeptScopeReadResult;
import com.jc.oa.asset.dto.AssetItemsReadResult;
import com.jc.oa.asset.dto.AssetLogsReadResult;
import com.jc.oa.asset.dto.AssetRepairsReadResult;
import com.jc.oa.asset.dto.AssetSelfReadResult;
import com.jc.oa.asset.dto.AssetWarnReadResult;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.asset.AssetConstants;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.jc.oa.asset.service.AssetQueryService;

/**
 * 资产域四读键读端点 (B8a, bootstrap 退役): GET /api/assetItems、/api/assetLogs、
 * /api/assetWarn、/api/assetRepairs —— 键名 = readKey = 现 policy 键, 经 {@link ReadGate}
 * 过闸出壳 {rows, hiddenColumns}; 数据源与 {@link AssetQueryService} 同一
 * {@link AssetQueryService} (B1a 两口一源先例, B9b 聚合退役后为唯一读轨)。
 * 四键已迁出 readRoles，改为显式校验 {@code act:asset.view}（无点返回 rows=null）;
 * assetItems/assetLogs/assetRepairs 行裁落域内闸 (OrgDataScopeService 可见部门集, governance §12.2:
 * null=不受限/空集=全拒/org NULL 无归属不可见), assetWarn 配置面不裁; assetItems 行内 projectName 为
 * Q-C 项目显示格 (VISIBLE identity, code 反查项目名悬空回空串); 行包勘察四键全键活零可砍 (Q-6 出口)。
 * assetRepairs 行 id=Long 全局 mapper 转 string, 与聚合 toMap 桥 number 有意差异不对拍。
 * 第五口 /api/asset/self (员工中心刀2, 2026-11-15): 行裁在 service 按会话人姓名, 不吃 scope=mine。
 */
@Tag(name = "固定资产", description = "资产台账/流转日志/库存预警/维修记录 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AssetReadController {

    private static final String POINT_ASSET_VIEW = "act:asset.view";

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final AssetQueryService queryService;

    @GetMapping("/assetItems")
    @Operation(summary = "资产台账行集",
            description = "显式校验 act:asset.view + ReadGate 过闸 + 域内闸按可见部门集裁 (org∈可见部门, NULL 无归属受限不可见); "
                    + "行 19 键全活零可砍直发 (创建时间倒序); "
                    + "projectName 为 Q-C 项目显示格 VISIBLE 默认, 骨架/金额键不进登记簿")
    public ApiResult<AssetItemsReadResult> assetItems() {
        Object rows = pointGate.holds(POINT_ASSET_VIEW) ? queryService.itemViews() : null;
        return ApiResult.ok(gate.page(AssetConstants.KEY_ASSET_ITEMS,
                rows, roles.current(), AssetItemsReadResult::new));
    }

    @GetMapping("/assetLogs")
    @Operation(summary = "资产流转日志行集",
            description = "显式校验 act:asset.view + ReadGate 过闸 + 域内闸经 asset_code 一跳按可见资产集裁; 行 8 键全活零可砍直发 "
                    + "(创建时间倒序; 前端状态/持有人/在借现算的次序前提, D1 吃水由前端按 id 升序重排)")
    public ApiResult<AssetLogsReadResult> assetLogs() {
        Object rows = pointGate.holds(POINT_ASSET_VIEW) ? queryService.logViews() : null;
        return ApiResult.ok(gate.page(AssetConstants.KEY_ASSET_LOGS,
                rows, roles.current(), AssetLogsReadResult::new));
    }

    @GetMapping("/assetWarn")
    @Operation(summary = "库存预警配置行集",
            description = "显式校验 act:asset.view + ReadGate 过闸 (scope=all 全量直发); 行 2 键全活零可砍直发 "
                    + "(asset_cat ASC; minQty null=不预警照出)")
    public ApiResult<AssetWarnReadResult> assetWarn() {
        Object rows = pointGate.holds(POINT_ASSET_VIEW) ? queryService.warnViews() : null;
        return ApiResult.ok(gate.page(AssetConstants.KEY_ASSET_WARN,
                rows, roles.current(), AssetWarnReadResult::new));
    }

    @GetMapping("/asset/self")
    @Operation(summary = "会话人自有资产行集", description = "ReadGate 过闸 (scope=all 无行裁); 行裁在 service: "
            + "holder 由日志现算并与会话显示名归一后比对 (身份只从会话取, 结构上不吃参数); "
            + "N=0 返回空列表; 行形状同 assetItems (AssetItemView)")
    public ApiResult<AssetSelfReadResult> self() {
        return ApiResult.ok(gate.page(AssetConstants.KEY_SELF,
                queryService.selfItemViews(), roles.current(), AssetSelfReadResult::new));
    }

    @GetMapping("/asset/dept-scope")
    @Operation(summary = "当前账号可见使用部门集", description = "ReadGate 过闸 (scope=all readRoles=*); "
            + "deptIds=null 不受限 (全部档/admin), 数组=可见部门 id 文本集 (空数组=全拒); "
            + "与读侧行裁/写侧覆盖闸同源 OrgDataScopeService.visibleDeptIdsOrNull; 建档/筛选下拉候选按此过滤")
    public ApiResult<AssetDeptScopeReadResult> deptScope() {
        return ApiResult.ok(gate.page(AssetConstants.KEY_DEPT_SCOPE,
                queryService.deptScope(), roles.current(), AssetDeptScopeReadResult::of));
    }

    @GetMapping("/assetRepairs")
    @Operation(summary = "维修记录行集",
            description = "显式校验 act:asset.view + ReadGate 过闸 + 域内闸经 asset_code 一跳按可见资产集裁; 行 9 键全活零可砍直发 "
                    + "(送修日倒序; 唯一写入口=AB6 钩子, 只读面)")
    public ApiResult<AssetRepairsReadResult> assetRepairs() {
        Object rows = pointGate.holds(POINT_ASSET_VIEW) ? queryService.repairViews() : null;
        return ApiResult.ok(gate.page(AssetConstants.KEY_ASSET_REPAIRS,
                rows, roles.current(), AssetRepairsReadResult::new));
    }
}
