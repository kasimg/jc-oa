package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.dto.EntryFormView;
import com.jc.oa.hros.personnel.dto.EntrySubmitRequest;
import com.jc.oa.hros.personnel.dto.EntrySubmitView;
import com.jc.oa.hros.personnel.service.PersonnelEntryFormWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 门户入职登记表匿名端点 (与供应商邀约落地同源先例, D-sup 待 S 线追认):
 * 候选人打开链接时无会话, 一次性 token 即凭证; token 三态与字段校验全在服务端。
 * 因匿名无角色, 不吃 ReadGate 收窄链 (ArchUnit 豁免清单已登记)。
 */
@Tag(name = "门户-入职登记表", description = "候选人自助填报 (token 链接, 匿名)")
@RestController
@RequestMapping("/api/portal/entry")
@RequiredArgsConstructor
public class PersonnelEntryPortalController {

    private final PersonnelEntryFormWriteService formService;

    @GetMapping("/{token}")
    @Operation(summary = "登记表信息", description = "state = valid/submitted/expired/invalid; 含预填与字段配置")
    public ApiResult<EntryFormView> info(@PathVariable String token) {
        return ApiResult.ok(formService.formInfo(token));
    }

    @PostMapping("/{token}")
    @Operation(summary = "提交登记表", description = "校验必填/格式后回写员工主档; 重复提交拒绝")
    public ApiResult<EntrySubmitView> submit(@PathVariable String token,
            @Valid @RequestBody EntrySubmitRequest req) {
        return ApiResult.ok(formService.submit(token, req));
    }
}
