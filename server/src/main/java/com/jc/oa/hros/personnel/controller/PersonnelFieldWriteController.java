package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.PersonnelCustomFieldKeyRequest;
import com.jc.oa.hros.personnel.dto.PersonnelCustomFieldSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelCustomFieldUpdateRequest;
import com.jc.oa.hros.personnel.dto.PersonnelFieldView;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderView;
import com.jc.oa.hros.personnel.service.PersonnelFieldWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人事字段层写端点: 自定义字段增改删 (按 field_key 定位) 与列头保存。
 * HTTP 恒 200, 业务失败走 envelope code (PER-1xxx)。
 */
@Tag(name = "人事-自定义字段与列头", description = "自定义字段 CRUD / 列头保存")
@RestController
@RequestMapping("/api/personnel")
@RequiredArgsConstructor
public class PersonnelFieldWriteController {

    private final PersonnelFieldWriteService writeService;

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/fields/save")
    @Operation(summary = "新建自定义字段", description = "field_key 服务端生成 field_ + 6 位数字; "
            + "字段组 10/20/30, 控件类型 1/2/3/4/5/7")
    public ApiResult<PersonnelFieldView> create(@Valid @RequestBody PersonnelCustomFieldSaveRequest req) {
        return ApiResult.ok(writeService.create(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/fields/update")
    @Operation(summary = "更新自定义字段", description = "按 field_key 定位 (非主键 id)")
    public ApiResult<PersonnelFieldView> update(@Valid @RequestBody PersonnelCustomFieldUpdateRequest req) {
        return ApiResult.ok(writeService.update(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/fields/delete")
    @Operation(summary = "删除自定义字段", description = "逻辑删定义并连带逻辑删员工值")
    public ApiResult<Void> delete(@Valid @RequestBody PersonnelCustomFieldKeyRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/list-header/save")
    @Operation(summary = "保存花名册列头", description = "fields 顺序即列顺序; 固定 6 列恒在最前; "
            + "hideFields 里的非固定列被剔除; 只支持 action=employee")
    public ApiResult<PersonnelListHeaderView> saveHeader(
            @Valid @RequestBody PersonnelListHeaderSaveRequest req) {
        return ApiResult.ok(writeService.saveHeader(req));
    }
}
