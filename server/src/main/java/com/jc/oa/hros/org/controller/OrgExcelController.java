package com.jc.oa.hros.org.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.OrgExportView;
import com.jc.oa.hros.org.dto.OrgImportFileView;
import com.jc.oa.hros.org.dto.OrgImportRequest;
import com.jc.oa.hros.org.dto.OrgImportResultView;
import com.jc.oa.hros.org.service.OrgDepartmentExcelImportService;
import com.jc.oa.hros.org.service.OrgExcelExportService;
import com.jc.oa.hros.org.service.OrgExcelImportSupport;
import com.jc.oa.hros.org.service.OrgPositionExcelImportService;
import com.jc.oa.hros.org.util.OrgExcelFileStore;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * 组织域 Excel 导入导出端点:
 * 导出为动作式 POST (返回 {url}), 下载同样挂 POST 且二进制直出 (不走 envelope) ——
 * 导出属动作而非行集读, 故不经读端点壳 (ReadGate 只管行集)。
 * 导入两步: 先 /import/upload 落盘拿 filePath, 再走部门/岗位各自的 import-add|import-update。
 */
@Tag(name = "组织架构-导入导出", description = "部门/岗位 xlsx 导出、两步导入与错误明细")
@RestController
@RequestMapping("/api/org")
@RequiredArgsConstructor
public class OrgExcelController {

    private final OrgExcelExportService exportService;
    private final OrgExcelImportSupport importSupport;
    private final OrgDepartmentExcelImportService departmentImportService;
    private final OrgPositionExcelImportService positionImportService;
    private final OrgExcelFileStore fileStore;

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/department/export")
    @Operation(summary = "部门列表导出", description = "全量未删部门 (含停用) 生成 xlsx, 返回受控下载 url")
    public ApiResult<OrgExportView> exportDepartments() {
        return ApiResult.ok(exportService.exportDepartments());
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/position/export")
    @Operation(summary = "岗位列表导出", description = "全量未删岗位生成 xlsx, 类别/部门出全路径, 在职人数现算")
    public ApiResult<OrgExportView> exportPositions() {
        return ApiResult.ok(exportService.exportPositions());
    }

    @RequiresPoint({OrgConstants.DEPARTMENT_EDIT_POINT, OrgConstants.POSITION_EDIT_POINT})
    @PostMapping(value = "/import/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "导入文件上传", description = "仅 .xlsx/.xls 且 ≤10MB; 返回 {fileName,filePath,size}, "
            + "第二步原样回传 filePath (部门与岗位导入共用)")
    public ApiResult<OrgImportFileView> upload(
            @RequestParam(FileConstants.PARAM_FILE) MultipartFile file) {
        return ApiResult.ok(importSupport.upload(file));
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/department/import-add")
    @Operation(summary = "部门导入新增", description = "逐行独立事务; 坏行不影响好行; "
            + "错误明细走 errorExcelUrl; 状态列不参与导入")
    public ApiResult<OrgImportResultView> importDepartmentAdd(
            @Valid @RequestBody OrgImportRequest req) {
        return ApiResult.ok(departmentImportService.importDepartments(req, false));
    }

    @RequiresPoint(OrgConstants.DEPARTMENT_EDIT_POINT)
    @PostMapping("/department/import-update")
    @Operation(summary = "部门导入更新", description = "按部门ID或组织编码定位; 空单元格保留原值")
    public ApiResult<OrgImportResultView> importDepartmentUpdate(
            @Valid @RequestBody OrgImportRequest req) {
        return ApiResult.ok(departmentImportService.importDepartments(req, true));
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/position/import-add")
    @Operation(summary = "岗位导入新增", description = "逐行独立事务; 坏行不影响好行; "
            + "在职人数/状态列不参与导入")
    public ApiResult<OrgImportResultView> importPositionAdd(
            @Valid @RequestBody OrgImportRequest req) {
        return ApiResult.ok(positionImportService.importPositions(req, false));
    }

    @RequiresPoint(OrgConstants.POSITION_EDIT_POINT)
    @PostMapping("/position/import-update")
    @Operation(summary = "岗位导入更新", description = "按岗位ID或岗位编号定位; 空单元格保留原值")
    public ApiResult<OrgImportResultView> importPositionUpdate(
            @Valid @RequestBody OrgImportRequest req) {
        return ApiResult.ok(positionImportService.importPositions(req, true));
    }

    @RequiresPoint({OrgConstants.DEPARTMENT_EDIT_POINT, OrgConstants.POSITION_EDIT_POINT})
    @PostMapping("/export/download")
    @Operation(summary = "导出/错误 Excel 下载", description = "二进制直出 (不走 envelope); "
            + "POST 而非 GET: 读端点必须经读闸出壳, 二进制下载属动作, 照导出先例挂 POST + 编辑点; "
            + "只认本域 org-export 路径形状")
    public ResponseEntity<Resource> download(
            @RequestParam(OrgConstants.EXCEL_PATH_PARAM) String path) {
        return fileStore.download(path);
    }
}
