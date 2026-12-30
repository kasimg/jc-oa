package com.jc.oa.hros.personnel.util;

import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import java.util.List;
import java.util.Map;

/**
 * 人事 xlsx 读写入口 —— 通用原语收在 {@link SheetTextUtils}, 本类只固定域错误码:
 * 读失败折 PER-1074, 导出失败折 PER-1076。
 */
public final class PersonnelSheetUtils {

    private PersonnelSheetUtils() {
    }

    /** 读第一张工作表 (含表头行) */
    public static List<List<String>> read(byte[] bytes) {
        return SheetTextUtils.read(bytes, () -> PersonnelErrorCode.IMPORT_FILE_UNREADABLE.of());
    }

    /** 表头行 → 列名索引 (重复列名取首次出现; 空表头跳过) */
    public static Map<String, Integer> headerIndex(List<String> header) {
        return SheetTextUtils.headerIndex(header);
    }

    /** 按别名数组找列号 (先到先得); 未命中 = -1 */
    public static int column(Map<String, Integer> index, String... aliases) {
        return SheetTextUtils.column(index, aliases);
    }

    /** 按列号取单元格文本 (行列不存在/越界折空串) */
    public static String value(List<String> row, int column) {
        return SheetTextUtils.value(row, column);
    }

    /** 整行是否空白 (全空行跳过, 不记错误) */
    public static boolean blankRow(List<String> row) {
        return SheetTextUtils.blankRow(row);
    }

    /** 写出单表 xlsx (表头 + 文本行) */
    public static byte[] write(String sheetName, String[] headers, List<List<String>> rows) {
        return SheetTextUtils.write(sheetName, headers, rows, () -> PersonnelErrorCode.EXPORT_FAILED.of());
    }
}
