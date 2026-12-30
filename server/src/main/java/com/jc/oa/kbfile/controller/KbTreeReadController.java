package com.jc.oa.kbfile.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.dto.KbfiletreeReadResult;
import com.jc.oa.kbfile.service.KbTreeQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公司资料树读端点 (任务计划 2026-12-16 S1): GET /api/kbfiletree ——
 * 键名 = readKey = policy 键 ({@link KbFileConstants#KEY_KBFILETREE}), 经 {@link ReadGate}
 * 过闸出壳 {rows, hiddenColumns} (照 KbFileReadController 逐段; B9b 后唯一读轨)。
 * 供应商不给: readAcl[kbfiletree].denyBases=["supplier"] (policy 生成器词表, 同 kbfiles 口径);
 * 全内部角色登录即可读 (readRoles=["*"], 菜单外闸不拦数据读)。读端点绝不挂 @RequiresPoint (红线③)。
 */
@Tag(name = "云盘", description = "公司资料目录树 (读; 2026-12-22 改名)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class KbTreeReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final KbTreeQueryService query;

    @GetMapping("/kbfiletree")
    @Operation(summary = "云盘目录树行集",
            description = "ReadGate 过闸 (readAcl/denyBases, kbfiletree 无 scope 行裁); "
                    + "全量目录展平 id asc, parentId 建树 (null = 根), files = 直属文件行集 "
                    + "(S2 文件链已接, 无文件目录出空数组); 分页由前端吃全量行自翻 (本仓域读端点惯例)")
    public ApiResult<KbfiletreeReadResult> kbfiletree() {
        return ApiResult.ok(gate.page(KbFileConstants.KEY_KBFILETREE,
                query.treeViews(), roles.current(), KbfiletreeReadResult::new));
    }
}