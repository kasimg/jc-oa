package com.jc.oa.fin.controller;

import com.jc.oa.fin.FinConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.fin.dto.ExpHookSaveRequest;
import com.jc.oa.fin.dto.ExpHookStateView;
import com.jc.oa.fin.dto.ExpMapRemoveRequest;
import com.jc.oa.fin.dto.ExpNoteMapView;
import com.jc.oa.fin.dto.ExpMapSaveRequest;
import com.jc.oa.fin.dto.ExpNodeAddRequest;
import com.jc.oa.fin.dto.ExpNodeView;
import com.jc.oa.fin.dto.ExpNodeRemoveRequest;
import com.jc.oa.fin.dto.ExpNodeRenameRequest;
import com.jc.oa.fin.service.ExpConfigWriteService;
import com.jc.oa.fin.service.ExpTreeWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 支出分类写端点 —— /exptree 页三处写链六条动作:
 * 分类树 增 / 改名 / 删、备注映射 存 / 删、挂点 保存。
 *
 * <p>抓包零写样本, 动作名取自本仓前端 {@code src/data/exptree.ts} 的六个写函数
 * (expAdd / expRename / expRemove / expMapSave / expMapRemove / expSaveHooks);
 * HTTP 恒 200, 业务失败走 envelope code (EXP-0001~0016, 提示语与前端校验同句)。
 * 六个 DTO 都不挂 Bean Validation —— 框架层回的是 COMMON-0001 且文案带字段名前缀,
 * 这一页要的是「两轨同一句人话」, 必填与查重一律在 service 判。</p>
 *
 * <p>返回体一律是「写后的整键」(expTree / expMap / costHook 三读键同形), 前端拿它原地覆写整个数组
 * —— 分类树与映射的任何改动都会牵动派生视图 (报销定档下拉、流水一级分类) 的全路径文本,
 * 逐行拼装反而容易和刷新后的库态漂开。三键均无 @Masked 字段, 回显无需脱敏 (narrowKey 老链
 * 已随 FA2 末刀退役)。</p>
 *
 * <p>闸口两条: 树与挂点吃 {@code exp.tree}, 映射吃 {@code exp.map} (seed auth.sql 1092/1093,
 * admin / finance / gm 三角色持有)。挂点没有独立功能点 —— V18 只给了 expTree/expMap 两枚,
 * 挂点是同一页财务配置, 归 tree。</p>
 */
@Tag(name = "支出分类", description = "分类树维护 / 备注映射 / 单据分类挂点")
@RestController
@RequestMapping("/api/exp")
@RequiredArgsConstructor
public class ExpWriteController {

    private final ExpTreeWriteService treeService;
    private final ExpConfigWriteService configService;

    @RequiresPoint(FinConstants.EXP_TREE_POINT)
    @PostMapping("/tree-add")
    @Operation(summary = "新增分类节点", description = "pid 空 = 一级; E 编码由服务端按 V18 样式发号")
    public ApiResult<List<ExpNodeView>> addNode(@RequestBody ExpNodeAddRequest req) {
        return ApiResult.ok(treeService.add(req));
    }

    @RequiresPoint(FinConstants.EXP_TREE_POINT)
    @PostMapping("/tree-rename")
    @Operation(summary = "分类改名", description = "E 编码不变; 系统条目与同层重名拒")
    public ApiResult<List<ExpNodeView>> renameNode(@RequestBody ExpNodeRenameRequest req) {
        return ApiResult.ok(treeService.rename(req));
    }

    @RequiresPoint(FinConstants.EXP_TREE_POINT)
    @PostMapping("/tree-remove")
    @Operation(summary = "删除空叶分类", description = "子节点 / 映射 / 流水 / 报销四类引用逐条拦 (EXP-0005~0008)")
    public ApiResult<List<ExpNodeView>> removeNode(@RequestBody ExpNodeRemoveRequest req) {
        return ApiResult.ok(treeService.remove(req));
    }

    @RequiresPoint(FinConstants.EXP_MAP_POINT)
    @PostMapping("/map-save")
    @Operation(summary = "新增/编辑备注映射", description = "id 空 = 新增; 目标节点须存在且为末级, 备注全表唯一")
    public ApiResult<List<ExpNoteMapView>> saveMap(@RequestBody ExpMapSaveRequest req) {
        return ApiResult.ok(configService.saveMap(req));
    }

    @RequiresPoint(FinConstants.EXP_MAP_POINT)
    @PostMapping("/map-remove")
    @Operation(summary = "删除备注映射", description = "物理删行; 删了只少一条补认建议, 不动存量流水")
    public ApiResult<List<ExpNoteMapView>> removeMap(@RequestBody ExpMapRemoveRequest req) {
        return ApiResult.ok(configService.removeMap(req));
    }

    @RequiresPoint(FinConstants.EXP_TREE_POINT)
    @PostMapping("/hook-save")
    @Operation(summary = "保存单据分类挂点", description = "只写差异并逐枚留痕; 调整只对新计入生效, 不重算存量台账 (BR-EXP-10)")
    public ApiResult<ExpHookStateView> saveHooks(@RequestBody ExpHookSaveRequest req) {
        return ApiResult.ok(configService.saveHooks(req));
    }
}
