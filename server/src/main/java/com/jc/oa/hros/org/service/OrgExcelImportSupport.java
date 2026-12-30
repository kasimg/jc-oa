package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgExcelConstants;
import com.jc.oa.hros.org.dto.OrgImportFileView;
import com.jc.oa.hros.org.dto.OrgImportResultView;
import com.jc.oa.hros.org.util.OrgExcelFileStore;
import com.jc.oa.hros.org.util.OrgExcelSheetUtils;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 组织域导入公共段 (部门/岗位两轨共用): 第一步上传落盘、读表、部分成功的结果装配
 * 与错误 Excel 落盘。错误 Excel 与导出文件同目录 (org-export), 下载走同一受控地址。
 */
@Component
@RequiredArgsConstructor
public class OrgExcelImportSupport {

    private final OrgExcelFileStore fileStore;

    /** 第一步上传: 返回原名/相对路径/字节数, 第二步原样回传 filePath */
    public OrgImportFileView upload(MultipartFile file) {
        OrgExcelFileStore.StoredImport stored = fileStore.storeImport(file);
        return new OrgImportFileView(stored.name(), stored.path(), stored.size());
    }

    /** 第二步读表: 空表/坏文件在文件层折 ORG-1095/1094, 整表无行折 ORG-1097 */
    public List<List<String>> readRows(String filePath) {
        List<List<String>> rows = OrgExcelSheetUtils.read(fileStore.readImport(filePath));
        if (rows.isEmpty()) {
            throw OrgErrorCode.IMPORT_SHEET_EMPTY.of();
        }
        return rows;
    }

    /** 部分成功结果: 有错误行才生成错误 Excel (无错误时 url 为 null) */
    public OrgImportResultView result(int success, List<List<String>> errors, String label) {
        String errorExcelUrl = errors.isEmpty() ? null : storeErrors(errors, label);
        return new OrgImportResultView(success, errors.size(), errorExcelUrl);
    }

    /** 错误 Excel: 两列「行号 / 错误原因」, 文件名按导入类型与日期 */
    private String storeErrors(List<List<String>> errors, String label) {
        byte[] bytes = OrgExcelSheetUtils.write(OrgExcelConstants.SHEET_ERROR,
                OrgExcelConstants.ERROR_HEADERS, errors);
        String displayName = String.format(OrgExcelConstants.ERROR_FILE_NAME, label,
                OaTime.DATE.format(OaTime.today()));
        String relPath = fileStore.storeExport(displayName, bytes);
        return String.format(OrgExcelConstants.EXPORT_URL_TEMPLATE,
                URLEncoder.encode(relPath, StandardCharsets.UTF_8));
    }
}
