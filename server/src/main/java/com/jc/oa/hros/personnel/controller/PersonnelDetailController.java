package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelDetailTexts;
import com.jc.oa.hros.personnel.dto.AccountBindRequest;
import com.jc.oa.hros.personnel.dto.AccountCandidatesReadResult;
import com.jc.oa.hros.personnel.dto.AccountUnbindRequest;
import com.jc.oa.hros.personnel.dto.EmployeeFullDetailReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelAttachmentSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelAttachmentView;
import com.jc.oa.hros.personnel.dto.PersonnelEducationRowView;
import com.jc.oa.hros.personnel.dto.PersonnelEducationSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelEmergencyRowView;
import com.jc.oa.hros.personnel.dto.PersonnelEmergencySaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelFamilyRowView;
import com.jc.oa.hros.personnel.dto.PersonnelFamilySaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelIdRequest;
import com.jc.oa.hros.personnel.dto.PersonnelWorkExpRowView;
import com.jc.oa.hros.personnel.dto.PersonnelWorkExpSaveRequest;
import com.jc.oa.hros.personnel.service.PersonnelAccountBindWriteService;
import com.jc.oa.hros.personnel.service.PersonnelAttachmentWriteService;
import com.jc.oa.hros.personnel.service.PersonnelChildRowWriteService;
import com.jc.oa.hros.personnel.service.PersonnelDetailQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工详情整页读 + 明细行写端点 (企微人事口径): 教育/工作经历/紧急联系人/家庭成员/附件。
 * 读走 ReadGate 单轨 (personnelEmployee 键); 写全部挂员工编辑点, HTTP 恒 200。
 */
@Tag(name = "人事-员工详情", description = "详情整页聚合与多行明细增删改")
@RestController
@RequestMapping("/api/personnel/employee")
@RequiredArgsConstructor
public class PersonnelDetailController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PersonnelDetailQueryService detailQueryService;
    private final PersonnelChildRowWriteService childRowWriteService;
    private final PersonnelAttachmentWriteService attachmentWriteService;
    private final PersonnelAccountBindWriteService accountBindWriteService;

    @GetMapping(PersonnelDetailTexts.PATH_FULL_DETAIL)
    @Operation(summary = "员工详情整页", description = "主档 + 组织引用名 + 多行明细 + 合同摘要 + 流程标记; "
            + "查无 PER-1001")
    public ApiResult<EmployeeFullDetailReadResult> fullDetail(
            @RequestParam(required = false) String id) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE,
                detailQueryService.fullDetail(OrgIdUtils.parseOrNull(id)),
                roles.current(), EmployeeFullDetailReadResult::new));
    }

    /** 登录账号绑定 (2026-11-01 F8): 候选读口登录即可读 (员工读键), 绑定/解绑走人事编辑点 */
    @GetMapping(PersonnelDetailTexts.PATH_ACCOUNT_CANDIDATES)
    @Operation(summary = "候选登录账号", description = "未被任何员工关联的内部启用账号; 绑定下拉数据源")
    public ApiResult<AccountCandidatesReadResult> accountCandidates() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_EMPLOYEE,
                accountBindWriteService.candidates(), roles.current(),
                AccountCandidatesReadResult::new));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_ACCOUNT_BIND)
    @Operation(summary = "绑定登录账号", description = "员工 ↔ sys_user 桥接列写入口; 目标须未被他人关联")
    public ApiResult<String> bindAccount(@Valid @RequestBody AccountBindRequest req) {
        return ApiResult.ok(accountBindWriteService.bind(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_ACCOUNT_UNBIND)
    @Operation(summary = "解除登录账号绑定", description = "清桥接列 (幂等)")
    public ApiResult<Void> unbindAccount(@Valid @RequestBody AccountUnbindRequest req) {
        accountBindWriteService.unbind(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_EDUCATION_SAVE)
    @Operation(summary = "教育经历保存", description = "id 空 = 新增; 有 id = 全量编辑 (空值清空)")
    public ApiResult<PersonnelEducationRowView> saveEducation(
            @Valid @RequestBody PersonnelEducationSaveRequest req) {
        return ApiResult.ok(childRowWriteService.saveEducation(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_EDUCATION_DELETE)
    @Operation(summary = "教育经历删除", description = "逻辑删; 查无/已删同 PER-1100")
    public ApiResult<Void> deleteEducation(@Valid @RequestBody PersonnelIdRequest req) {
        childRowWriteService.deleteEducation(req.id());
        return ApiResult.ok(null);
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_WORK_EXP_SAVE)
    @Operation(summary = "工作经历保存", description = "id 空 = 新增; 有 id = 全量编辑")
    public ApiResult<PersonnelWorkExpRowView> saveWorkExp(
            @Valid @RequestBody PersonnelWorkExpSaveRequest req) {
        return ApiResult.ok(childRowWriteService.saveWorkExp(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_WORK_EXP_DELETE)
    @Operation(summary = "工作经历删除", description = "逻辑删; 查无/已删同 PER-1100")
    public ApiResult<Void> deleteWorkExp(@Valid @RequestBody PersonnelIdRequest req) {
        childRowWriteService.deleteWorkExp(req.id());
        return ApiResult.ok(null);
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_EMERGENCY_SAVE)
    @Operation(summary = "紧急联系人保存", description = "id 空 = 新增; 有 id = 全量编辑")
    public ApiResult<PersonnelEmergencyRowView> saveEmergency(
            @Valid @RequestBody PersonnelEmergencySaveRequest req) {
        return ApiResult.ok(childRowWriteService.saveEmergency(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_EMERGENCY_DELETE)
    @Operation(summary = "紧急联系人删除", description = "逻辑删")
    public ApiResult<Void> deleteEmergency(@Valid @RequestBody PersonnelIdRequest req) {
        childRowWriteService.deleteEmergency(req.id());
        return ApiResult.ok(null);
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_FAMILY_SAVE)
    @Operation(summary = "家庭成员保存", description = "id 空 = 新增; 有 id = 全量编辑")
    public ApiResult<PersonnelFamilyRowView> saveFamily(
            @Valid @RequestBody PersonnelFamilySaveRequest req) {
        return ApiResult.ok(childRowWriteService.saveFamily(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_FAMILY_DELETE)
    @Operation(summary = "家庭成员删除", description = "逻辑删")
    public ApiResult<Void> deleteFamily(@Valid @RequestBody PersonnelIdRequest req) {
        childRowWriteService.deleteFamily(req.id());
        return ApiResult.ok(null);
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_ATTACHMENT_ADD)
    @Operation(summary = "员工附件登记", description = "文件先经 /api/file/upload (biz=personnel) 落盘, "
            + "此处只登记元数据; storedPath 必须 personnel/ 前缀")
    public ApiResult<PersonnelAttachmentView> addAttachment(
            @Valid @RequestBody PersonnelAttachmentSaveRequest req) {
        return ApiResult.ok(attachmentWriteService.add(req));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(PersonnelDetailTexts.PATH_ATTACHMENT_DELETE)
    @Operation(summary = "员工附件删除", description = "逻辑删元数据; 物理文件不在此处删")
    public ApiResult<Void> deleteAttachment(@Valid @RequestBody PersonnelIdRequest req) {
        attachmentWriteService.delete(req.id());
        return ApiResult.ok(null);
    }
}
