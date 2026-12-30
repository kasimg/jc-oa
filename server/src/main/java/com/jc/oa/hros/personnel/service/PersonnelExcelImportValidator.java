package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelExcelTexts;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 花名册导入规则闸 (红线 I 节 24: 多行规则判断外置): 文件层/数据行层/表头/全空数据。
 * 错误出口全走 PersonnelErrorCode, 闸序与原 service 方法体内判断顺序一致;
 * 行级单元格错误 (PersonnelExcelCellUtils.rowError) 仍住行构建段, 不属本条。
 */
@Component
public class PersonnelExcelImportValidator {

    /** 文件层闸: 空文件拒 → 超大拒 → 扩展名白名单 (xlsx/xls/csv) */
    public void checkImportFile(MultipartFile file) {
        if (file == null || file.getSize() == 0) {
            throw PersonnelErrorCode.IMPORT_FILE_EMPTY.of();
        }
        if (file.getSize() > PersonnelFieldConstants.IMPORT_MAX_BYTES) {
            throw PersonnelErrorCode.IMPORT_FILE_TOO_LARGE.of();
        }
        String name = OaTexts.text(file.getOriginalFilename());
        int dot = name.lastIndexOf(PersonnelFieldConstants.EXT_SEPARATOR);
        String ext = dot < 0 ? OaConstants.EMPTY : name.substring(dot + 1).toLowerCase();
        if (!PersonnelFieldConstants.IMPORT_EXTS.contains(ext)) {
            throw PersonnelErrorCode.IMPORT_FILE_TYPE_INVALID.of();
        }
    }

    /** 数据行层闸: 空表拒 → 超行数拒 */
    public void checkRows(List<List<String>> rows) {
        if (rows.isEmpty()) {
            throw PersonnelErrorCode.IMPORT_SHEET_EMPTY.of();
        }
        if (rows.size() - 1 > PersonnelFieldConstants.IMPORT_MAX_ROWS) {
            throw PersonnelErrorCode.IMPORT_ROW_LIMIT.of(PersonnelFieldConstants.IMPORT_MAX_ROWS);
        }
    }

    /** 表头闸: 新增模式须有「姓名」列, 更新模式须有「工号」列 (列号 -1 = 未命中) */
    public void checkHeader(int nameColumn, int empNoColumn, int importMode) {
        boolean missing = importMode == PersonnelFieldConstants.IMPORT_MODE_UPDATE
                ? empNoColumn < 0 : nameColumn < 0;
        if (missing) {
            String column = importMode == PersonnelFieldConstants.IMPORT_MODE_UPDATE
                    ? PersonnelExcelTexts.COL_EMP_NO : PersonnelExcelTexts.COL_NAME;
            throw PersonnelErrorCode.IMPORT_HEADER_MISSING.of(column);
        }
    }

    /** 全空数据闸 (除表头外无任何非空行同报空表) */
    public void checkHasData(boolean hasData) {
        if (!hasData) {
            throw PersonnelErrorCode.IMPORT_SHEET_EMPTY.of();
        }
    }
}
