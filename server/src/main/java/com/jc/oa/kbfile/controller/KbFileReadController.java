package com.jc.oa.kbfile.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.dto.KbFileAssignOptionsReadResult;
import com.jc.oa.kbfile.dto.KbfilesReadResult;
import com.jc.oa.kbfile.service.KbFileQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公司资料域读端点 (任务计划 2026-10-19 刀③ KB3): GET /api/kbfiles ——
 * 键名 = readKey = policy 键 ({@link KbFileConstants#KEY_KBFILES}), 经 {@link ReadGate}
 * 过闸出壳 {rows, hiddenColumns} (照 CustomerReadController 逐段; B9b 后唯一读轨)。
 * 供应商不给: readAcl[kbfiles].denyBases=["supplier"] (policy 生成器词表), 主站 supplier
 * 基线整键不发; 门户 sid 会话走 selfNarrowed 白名单外恒整键不发 (BootstrapNarrower 既有闸)。
 */
@Tag(name = "规章制度", description = "公司级文件资料 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class KbFileReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final KbFileQueryService query;

    @GetMapping("/kbfiles")
    @Operation(summary = "规章制度行集",
            description = "ReadGate 过闸 (readAcl/denyBases, kbfiles 无 scope 行裁); "
                    + "服务端按会话裁行 (显式分配命中行 + 上传人自己上传行 + admin 全部); "
                    + "关键字 title/note 大小写不敏感模糊 + 类目精确筛选, 上传时间新在前; "
                    + "分页由前端吃全量行自翻 (本仓域读端点惯例)")
    public ApiResult<KbfilesReadResult> kbfiles(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String cat) {
        return ApiResult.ok(gate.page(KbFileConstants.KEY_KBFILES,
                query.rows(keyword, cat), roles.current(), KbfilesReadResult::new));
    }

    @GetMapping("/kbfile/assign-options")
    @Operation(summary = "规章制度分配选项",
            description = "分配抽屉候选: 全部启用角色 + 用户直接启用角色映射 (内部可读, supplier 不给)")
    public ApiResult<KbFileAssignOptionsReadResult> assignOptions() {
        return ApiResult.ok(gate.page(KbFileConstants.KEY_ASSIGN_OPTIONS,
                query.assignOptions(), roles.current(), KbFileAssignOptionsReadResult::new));
    }
}
