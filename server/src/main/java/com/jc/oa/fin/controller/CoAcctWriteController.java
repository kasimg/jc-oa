package com.jc.oa.fin.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.fin.dto.CoAcctRemoveRequest;
import com.jc.oa.fin.dto.FinCoAcctView;
import com.jc.oa.fin.dto.CoAcctSaveRequest;
import com.jc.oa.fin.service.CoAcctWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公司账户写端点 —— /coacct 页两处写链:
 * 账户新增/编辑合一 与 删除。
 *
 * <p>抓包零写样本 (V18 建表时 Java 零引用), 动作名取自本仓前端 {@code src/data/coaccts.ts}
 * 的两个写函数 (coAcctSave 双态合一 / coAcctRemove); HTTP 恒 200, 业务失败走 envelope code
 * (COA-0001~0007, 提示语与前端校验同句)。两个 DTO 都不挂 Bean Validation —— 框架层回的是
 * COMMON-0001 且文案带字段名前缀, 这一页要的是「两轨同一句人话」, 必填与查重一律在 service 判。</p>
 *
 * <p>返回体一律是「写后的整键」coAccounts (与 expTree/expMap 同例, 先例): 前端拿它原地覆写
 * 整个数组 —— 留痕随保存追加在行上, 整组换水最不容易和刷新后的库态漂开。该键无 @Masked
 * 字段, 回显无需脱敏 (narrowKey 老链已随 FA2 末刀退役)。</p>
 *
 * <p>闸口一条: 两动作同吃 {@code coacct.edit} (seed auth.sql id 1096, admin / finance / gm 三角色
 * 持有 —— V18 建表时就预留的页面功能点, 本端点无需新增)。</p>
 */
@Tag(name = "公司账户", description = "对方账号口径的公司账户维护 (互转剔除/贷款识别判据)")
@RestController
@RequestMapping("/api/coacct")
@RequiredArgsConstructor
public class CoAcctWriteController {

    private final CoAcctWriteService writeService;

    @RequiresPoint(FinConstants.COACCT_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑公司账户", description = "id 空 = 新增; 必填三条 + 账号归一化查重, 变更逐字段落留痕")
    public ApiResult<List<FinCoAcctView>> save(@RequestBody CoAcctSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(FinConstants.COACCT_EDIT_POINT)
    @PostMapping("/remove")
    @Operation(summary = "删除公司账户", description = "被流水引用 (主体·银行 判) 拦截; 软删主行, 留痕历史保留")
    public ApiResult<List<FinCoAcctView>> remove(@RequestBody CoAcctRemoveRequest req) {
        return ApiResult.ok(writeService.remove(req));
    }
}
