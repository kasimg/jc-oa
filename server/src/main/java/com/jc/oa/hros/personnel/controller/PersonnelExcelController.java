package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.dto.PersonnelExportView;
import com.jc.oa.hros.personnel.dto.PersonnelImportResultView;
import com.jc.oa.hros.personnel.dto.PersonnelRosterExportRequest;
import com.jc.oa.hros.personnel.dto.PersonnelRosterFilterRequest;
import com.jc.oa.hros.personnel.service.PersonnelExcelExportService;
import com.jc.oa.hros.personnel.service.PersonnelExcelImportService;
import com.jc.oa.hros.personnel.util.PersonnelExcelFileStore;
import com.jc.oa.hros.personnel.util.PersonnelFilterUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 人事 Excel 导入导出端点: 导出为动作式 POST (返回 {url}), 下载同样挂 POST 且二进制直出
 * (不走 envelope) —— 导出属动作而非行集读, 故不经读端点壳 (ReadGate 只管行集)。
 * 导入一步 multipart (原站 import_full 两步链路不可用, 沙箱自定义)。
 */
@Tag(name = "人事-导入导出", description = "花名册 xlsx 导出、一步导入与错误明细")
@RestController
@RequestMapping("/api/personnel")
@RequiredArgsConstructor
public class PersonnelExcelController {

    private final PersonnelExcelExportService exportService;
    private final PersonnelExcelImportService importService;
    private final PersonnelExcelFileStore fileStore;

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/employee/roster/export")
    @Operation(summary = "花名册导出", description = "按当前花名册筛选/排序与数据范围生成导入同构 xlsx, "
            + "返回受控下载 url")
    public ApiResult<PersonnelExportView> exportRoster(
            @RequestParam(required = false) Integer type,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestBody(required = false) PersonnelRosterExportRequest body) {
        PersonnelRosterExportRequest req = body == null
                ? new PersonnelRosterExportRequest(type, keyword, null, null, null, null,
                        null, null, null, null, null, null, null, colFilters, sortKey, sortDir)
                : body;
        PersonnelRosterFilterRequest filter = new PersonnelRosterFilterRequest(
                type != null ? type : req.type(),
                keyword != null ? keyword : req.keyword(),
                OrgIdUtils.parseOrNull(req.departmentId()),
                OrgIdUtils.parseOrNull(req.positionId()),
                PersonnelFilterUtils.parseStatusesOrNull(req.workType()),
                PersonnelFilterUtils.parseStatusesOrNull(req.workStatus()),
                PersonnelFilterUtils.parseStatusOrNull(req.sex()),
                PersonnelFilterUtils.parseStatusOrNull(req.education()),
                OrgIdUtils.parseOrNull(req.jobLevelId()),
                PersonnelFilterUtils.parseDateOrNull(req.hireDateFrom()),
                PersonnelFilterUtils.parseDateOrNull(req.hireDateTo()),
                PersonnelFilterUtils.parseDateOrNull(req.contractFrom()),
                PersonnelFilterUtils.parseDateOrNull(req.contractTo()),
                colFilters != null ? colFilters : req.colFilters(),
                sortKey != null ? sortKey : req.sortKey(),
                sortDir != null ? sortDir : req.sortDir());
        return ApiResult.ok(exportService.exportRoster(filter));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/transfer/ledger/export")
    @Operation(summary = "异动台账导出", description = "tab: entry/formal/change/leave, "
            + "keyword 与表头筛选排序同读口; 按页签出同构表头 xlsx, 返回受控下载 url")
    public ApiResult<PersonnelExportView> exportLedger(@RequestParam String tab,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir) {
        return ApiResult.ok(exportService.exportLedger(tab, keyword, colFilters, sortKey, sortDir));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping(value = "/employee/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "花名册导入", description = "mode 缺省 1 新增 / 2 按工号更新; 仅 .xlsx/.xls 且 ≤10MB; "
            + "表头按中文列名识别 (新增须有姓名列, 更新须有工号列); 逐行独立事务, 坏行进错误 Excel; "
            + "新增行落待入职, 更新行只改非空列")
    public ApiResult<PersonnelImportResultView> importRoster(
            @RequestParam(FileConstants.PARAM_FILE) MultipartFile file,
            @RequestParam(required = false) Integer mode) {
        return ApiResult.ok(importService.importRoster(file, mode));
    }

    @RequiresPoint(PersonnelConstants.EMPLOYEE_EDIT_POINT)
    @PostMapping("/export/download")
    @Operation(summary = "导出/错误 Excel 下载", description = "二进制直出 (不走 envelope); "
            + "POST 而非 GET: 二进制下载属动作, 照组织域先例挂 POST + 编辑点; 只认本域 personnel-export 路径形状")
    public ResponseEntity<Resource> download(
            @RequestParam(PersonnelFieldConstants.EXPORT_PATH_PARAM) String path) {
        return fileStore.download(path);
    }
}
