package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 基地薪酬导入与初始化校验器 (V463, 红线 I-24 校验外置).
 */
@Component
public class PayrollBaseOperatingValidator {

    private static final int ERR_LIMIT = 3;
    private static final Set<String> ALLOWED_EXTS = Set.of(".xlsx", ".xls");

    /** 读取并解析 Excel 首表行列表 (空文件/扩展名非法/表空 → SAL-1143) */
    public List<List<String>> readSheetRows(MultipartFile file) {
        byte[] bytes = readValidBytes(file);
        List<List<String>> rows = SheetTextUtils.read(bytes, PayrollErrorCode.IMPORT_FILE_INVALID::of);
        if (rows.size() < 2) {
            throw PayrollErrorCode.IMPORT_FILE_INVALID.of();
        }
        return rows;
    }

    private static byte[] readValidBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw PayrollErrorCode.IMPORT_FILE_INVALID.of();
        }
        String name = OaTexts.text(file.getOriginalFilename()).toLowerCase();
        if (ALLOWED_EXTS.stream().noneMatch(name::endsWith)) {
            throw PayrollErrorCode.IMPORT_FILE_INVALID.of();
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw PayrollErrorCode.IMPORT_FILE_INVALID.of();
        }
    }

    /** 校验至少存在一个可导入项列 (空 → SAL-1144 或 SAL-1079) */
    public void requireArchiveColumns(Map<Integer, PayrollItemEntity> matchedCols) {
        if (matchedCols.isEmpty()) {
            throw PayrollErrorCode.IMPORT_ROWS_INVALID.of("未匹配到可定薪的固定基准项目列");
        }
    }

    /** 校验至少存在一个可手填月度项列 (个税/补贴/扣款; 空 → SAL-1144) */
    public void requireMonthlyEditableColumns(Map<Integer, Long> matchedCols) {
        if (matchedCols.isEmpty()) {
            throw PayrollErrorCode.MONTHLY_IMPORT_NO_EDITABLE_COLUMNS.of();
        }
    }

    /** 校验错行清单非空时整批抛出 SAL-1079 (截断至 3 条) */
    public void checkImportErrors(List<String> errors) {
        if (errors.isEmpty()) {
            return;
        }
        List<String> head = errors.subList(0, Math.min(errors.size(), ERR_LIMIT));
        String msg = String.join(PayrollConstants.IMPORT_FAIL_JOIN, head);
        if (errors.size() > ERR_LIMIT) {
            msg += String.format(PayrollConstants.IMPORT_FAIL_MORE, errors.size());
        }
        throw PayrollErrorCode.IMPORT_ROWS_INVALID.of(msg);
    }

    /** 解析非负金额 (0~AMOUNT_MAX, 2 位小数; 非法返回 null 并由调用方记错行) */
    public BigDecimal parseMoneyOrNull(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        try {
            BigDecimal val = new BigDecimal(OaTexts.trim(raw));
            if (val.signum() < 0 || val.compareTo(PayrollConstants.AMOUNT_MAX) > 0) {
                return null;
            }
            return val.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) { // swallow-ok: 非合法数字金额折 null 由批检汇总为 Excel 行号错误
            return null;
        }
    }

    /** 判断项目是否允许基地个人定薪导入 (启用 + 固定值 + 基准值) */
    public boolean isArchiveBaseItem(PayrollItemEntity item) {
        if (item == null || !Boolean.TRUE.equals(item.getEnabled())) {
            return false;
        }
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(item.getValueKind());
        PayrollItemFixedModeEnum mode = PayrollItemFixedModeEnum.ofCode(item.getFixedValueMode());
        return kind == PayrollItemValueKindEnum.FIXED_VALUE
                && (mode == null || mode == PayrollItemFixedModeEnum.BASE);
    }

    /** 判断项目是否允许月度手填导入 (个税 TAX 或 固定值每月手填 MONTHLY) */
    public boolean isMonthlyManualItem(PayrollItemEntity item) {
        if (item == null || !Boolean.TRUE.equals(item.getEnabled())) {
            return false;
        }
        int kind = PayrollCalcSupport.itemKindCode(item);
        return kind == PayrollItemValueKindEnum.TAX.code()
                || PayrollCalcSupport.monthlyFixed(item);
    }

    /** 构造行错文案 */
    public String lineError(int rowNum, String reason) {
        return String.format(PayrollConstants.IMPORT_FAIL_LINE, rowNum, reason);
    }

    /** 构造不可空行列表（若列表为空兜底空） */
    public List<List<String>> dataRows(List<List<String>> allRows) {
        return allRows.size() <= 1 ? new ArrayList<>() : allRows.subList(1, allRows.size());
    }
}
