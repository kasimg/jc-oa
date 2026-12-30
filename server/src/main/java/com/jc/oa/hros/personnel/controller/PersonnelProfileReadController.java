package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelProfileTexts;
import com.jc.oa.hros.personnel.dto.PersonnelProfileBlockView;
import com.jc.oa.hros.personnel.dto.PersonnelProfileReadResult;
import com.jc.oa.hros.personnel.service.PersonnelProfileQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工详情六块读端点 (GET /api/personnel/employee/&lt;block&gt;?emp_id=), 参数名沿用原站 emp_id;
 * 六块键序照原站样本 (65/63/56/21/18/5), 全部经 ReadGate 出壳。
 */
@Tag(name = "人事-员工详情块", description = "base/work/personal/contact/other/tax 六块 (读)")
@RestController
@RequestMapping("/api/personnel/employee")
@RequiredArgsConstructor
public class PersonnelProfileReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PersonnelProfileQueryService profileQueryService;

    @GetMapping(PersonnelProfileTexts.PATH_BASE)
    @Operation(summary = "基本信息块", description = "主档 + 组织名 + 可操作位; 65 键")
    public ApiResult<PersonnelProfileReadResult> base(
            @RequestParam(name = PersonnelProfileTexts.PARAM_EMP_ID, required = false) String empId) {
        return read(profileQueryService.base(OrgIdUtils.parseOrNull(empId)));
    }

    @GetMapping(PersonnelProfileTexts.PATH_WORK)
    @Operation(summary = "任职信息块", description = "任职字段 + 最近离职单; 63 键")
    public ApiResult<PersonnelProfileReadResult> work(
            @RequestParam(name = PersonnelProfileTexts.PARAM_EMP_ID, required = false) String empId) {
        return read(profileQueryService.work(OrgIdUtils.parseOrNull(empId)));
    }

    @GetMapping(PersonnelProfileTexts.PATH_PERSONAL)
    @Operation(summary = "个人信息块", description = "个人/学历快照/证件; 56 键")
    public ApiResult<PersonnelProfileReadResult> personal(
            @RequestParam(name = PersonnelProfileTexts.PARAM_EMP_ID, required = false) String empId) {
        return read(profileQueryService.personal(OrgIdUtils.parseOrNull(empId)));
    }

    @GetMapping(PersonnelProfileTexts.PATH_CONTACT)
    @Operation(summary = "联系信息块", description = "联系方式 + 紧急联系人占位; 21 键")
    public ApiResult<PersonnelProfileReadResult> contact(
            @RequestParam(name = PersonnelProfileTexts.PARAM_EMP_ID, required = false) String empId) {
        return read(profileQueryService.contact(OrgIdUtils.parseOrNull(empId)));
    }

    @GetMapping(PersonnelProfileTexts.PATH_OTHER)
    @Operation(summary = "其他信息块", description = "工资卡 + 社保公积金; 18 键")
    public ApiResult<PersonnelProfileReadResult> other(
            @RequestParam(name = PersonnelProfileTexts.PARAM_EMP_ID, required = false) String empId) {
        return read(profileQueryService.other(OrgIdUtils.parseOrNull(empId)));
    }

    @GetMapping(PersonnelProfileTexts.PATH_TAX)
    @Operation(summary = "个税信息块", description = "基线占位 5 键")
    public ApiResult<PersonnelProfileReadResult> tax(
            @RequestParam(name = PersonnelProfileTexts.PARAM_EMP_ID, required = false) String empId) {
        return read(profileQueryService.tax(OrgIdUtils.parseOrNull(empId)));
    }

    private ApiResult<PersonnelProfileReadResult> read(PersonnelProfileBlockView block) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE, block.fields(), roles.current(),
                PersonnelProfileReadResult::new));
    }
}
