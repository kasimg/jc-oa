package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.BatchIdsRequest;
import com.jc.oa.hros.personnel.dto.RecycleRestoreView;
import com.jc.oa.hros.personnel.service.PersonnelLifecycleWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工回收站写端点: 批量还原 (入参 = 员工 id 集, 原站 reduce_employee 口径);
 * HTTP 恒 200, 逐条错误走 errorList。
 */
@Tag(name = "人事-回收站", description = "删除员工还原")
@RestController
@RequestMapping("/api/personnel/recycle")
@RequiredArgsConstructor
public class PersonnelRecycleController {

    private final PersonnelLifecycleWriteService lifecycleWriteService;

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/restore")
    @Operation(summary = "还原员工", description = "按员工 id 批量还原; 快照不存在/已还原计入 errorList")
    public ApiResult<RecycleRestoreView> restore(@Valid @RequestBody BatchIdsRequest req) {
        return ApiResult.ok(lifecycleWriteService.restore(req));
    }
}
