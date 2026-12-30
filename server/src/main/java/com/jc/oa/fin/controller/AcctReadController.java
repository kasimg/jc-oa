package com.jc.oa.fin.controller;

import com.jc.oa.common.web.ApiResult;
import com.jc.oa.fin.dto.AcctReadView.SubjectsResponse;
import com.jc.oa.fin.service.AcctQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会计科目只读接口 —— /acctsubject 页取数端点, 形状照原站
 * {@code api.get('acct/subjects')}。
 *
 * <p>不设权限点 (同 /api/sysadmin/me 的先例): 科目表是全员只读参考数据, 与 bootstrap
 * expTree 整键下发的口径一致; 本域无写端点 (做账本期不做), 写闸只拦写动词故 GET 不入
 * permission-policy.json, GenPermissionPolicy 无需重跑 (零新增权限点)。</p>
 */
@Tag(name = "会计科目", description = "科目表/支出细目映射 (只读)")
@RestController
@RequestMapping("/api/acct")
@RequiredArgsConstructor
public class AcctReadController {

    private final AcctQueryService query;

    @GetMapping("/subjects")
    @Operation(summary = "科目表与细目映射",
            description = "63 科目 + 26 映射, 表序 id ASC; leaf 服务端按编码树推导; "
                    + "events 分录模板无消费方照 F98 裁决不搬")
    public ApiResult<SubjectsResponse> subjects() {
        return ApiResult.ok(query.subjectsResponse());
    }
}
