package com.jc.oa.base.controller;

import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.dto.BaseInfosResult;
import com.jc.oa.base.service.BaseInfoQueryService;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地档案读端点: GET /api/bases。
 * 经 ReadGate 过闸出壳; 行级数据域在 QueryService 内 (visibleDeptIdsOrNull)。
 * (V233: 开支报表端点随任务域去金额化退役, 基地总支出后置由薪酬域/报表域出。)
 */
@Tag(name = "基地管理", description = "基地档案 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class BaseReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseInfoQueryService infoQuery;

    @GetMapping("/bases")
    @Operation(summary = "基地行集", description = "ReadGate 过闸; kw 编码/节点名模糊; "
            + "行带挂靠组织节点名与进行中任务数")
    public ApiResult<BaseInfosResult> bases(@RequestParam(required = false) String kw) {
        List<Object> rows = List.copyOf(infoQuery.bases(kw));
        return ApiResult.ok(gate.page(BaseConstants.READ_KEY_INFO, rows, roles.current(),
                BaseInfosResult::new));
    }
}
