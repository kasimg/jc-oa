package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportResult;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportTemplateView;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyEditSourceEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.BaseEmpRow;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.service.support.PayrollBaseOperatingImportSupport;
import com.jc.oa.hros.payroll.service.support.PayrollBaseOperatingImportSupport.EmpIndex;
import com.jc.oa.hros.payroll.service.support.PayrollBaseOperatingImportSupport.MoneyCell;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 基地薪酬月度手填项 (个税/补贴/扣款) Excel 模板与批量导入服务 (V463 ticket 07).
 */
@Service
@RequiredArgsConstructor
public class PayrollBaseOperatingMonthlyImportWriteService {

    private static final String COL_EMP_NO = "工号";
    private static final String COL_EMP_NAME = "姓名";
    private static final String COL_EMP_ID = "员工ID";
    private static final String SHEET_MONTHLY = "月度个税补贴扣款";
    private static final String MONTHLY_TPL_FMT = "基地月度手填项导入模板_%d-%02d.xlsx";

    private final PayrollZoneValidator zoneValidator;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyValidator monthlyValidator;
    private final PayrollArchiveGateValidator archiveGate;
    private final PayrollMonthlyCalculateWriteService calculateWriteService;
    private final PayrollMonthlyEditLogWriteService editLogWriter;
    private final PayrollOpLogWriteService opLog;
    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollBaseOperatingValidator validator;

    /** 下载月度手填项导入模板 (预填组×月计薪单人员与可手填的个税/补贴/扣款列) */
    @Transactional(readOnly = true)
    public PayrollBaseImportTemplateView monthlyImportTemplate(long baseId, Long groupId, int year, int month) {
        return PayrollZoneHolder.callBase(baseId, () -> {
            PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(
                    queryService.findGroupOrNull(groupId));
            zoneValidator.assertAttendanceGroupInCurrentZone(group.getAttGroupId());
            List<PayrollMonthlyEntity> batch = monthlyValidator.requireBatch(group, year, month);
            List<PayrollItemEntity> editableItems = monthlyManualItems(batch);
            Map<Long, BaseEmpRow> empById = baseEmpById();

            List<String> headers = new ArrayList<>();
            headers.add(COL_EMP_NO);
            headers.add(COL_EMP_NAME);
            editableItems.forEach(i -> headers.add(OaTexts.text(i.getName())));

            List<List<String>> rows = batch.stream()
                    .map(m -> buildTemplateRow(m, empById.get(m.getEmployeeId()), editableItems)).toList();
            byte[] bytes = SheetTextUtils.write(SHEET_MONTHLY, headers.toArray(String[]::new),
                    rows, PayrollErrorCode.EXPORT_FAILED::of);
            return new PayrollBaseImportTemplateView(
                    String.format(MONTHLY_TPL_FMT, year, month), Base64.getEncoder().encodeToString(bytes));
        });
    }

    /** 批量导入月度个税、补贴与扣款 (整批非锁定校验, 保留于重算) */
    @Transactional
    public PayrollBaseImportResult importMonthlyValues(long baseId, Long groupId, int year, int month,
            MultipartFile file) {
        return PayrollZoneHolder.callBase(baseId, () -> {
            PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(
                    queryService.findGroupOrNull(groupId));
            zoneValidator.assertAttendanceGroupInCurrentZone(group.getAttGroupId());
            List<PayrollMonthlyEntity> batch = monthlyValidator.requireBatch(group, year, month);
            archiveGate.checkCalculable(batch);

            List<List<String>> sheetRows = validator.readSheetRows(file);
            Map<String, Integer> header = SheetTextUtils.headerIndex(sheetRows.get(0));
            List<PayrollItemEntity> manualItems = monthlyManualItems(batch);
            Map<Integer, Long> colItemIds = matchMonthlyManualCols(header, manualItems);
            validator.requireMonthlyEditableColumns(colItemIds);

            Map<Long, PayrollMonthlyEntity> monthlyByEmp = batch.stream()
                    .collect(Collectors.toMap(PayrollMonthlyEntity::getEmployeeId, m -> m, (a, b) -> a));
            EmpIndex index = EmpIndex.of(batchEmployees(monthlyByEmp.keySet()));
            List<MonthlyImportRow> parsed = parseMonthlyRows(
                    validator.dataRows(sheetRows), header, colItemIds, index, monthlyByEmp);
            List<String> updatedNames = applyMonthlyImport(parsed, index);
            opLog.record(PayrollOpModuleEnum.MONTHLY, PayrollOpActionEnum.EDIT_VALUE,
                    OaTexts.text(queryService.attGroupNameOf(group.getId())),
                    String.format(PayrollConstants.OP_DETAIL_PERIOD_PEOPLE, year, month, updatedNames.size()));
            return new PayrollBaseImportResult(updatedNames.size(), updatedNames);
        });
    }

    private List<String> buildTemplateRow(PayrollMonthlyEntity monthly, BaseEmpRow emp,
            List<PayrollItemEntity> editableItems) {
        Map<Long, BigDecimal> colAmounts = columnAmountMap(monthly);
        List<String> row = new ArrayList<>();
        row.add(emp == null ? OaConstants.EMPTY : OaTexts.text(emp.empNo()));
        row.add(emp == null ? OaConstants.EMPTY : OaTexts.text(emp.empName()));
        for (PayrollItemEntity item : editableItems) {
            BigDecimal amt = colAmounts.get(item.getId());
            row.add(amt == null ? BigDecimal.ZERO.toPlainString() : amt.toPlainString());
        }
        return row;
    }

    private List<PayrollItemEntity> monthlyManualItems(List<PayrollMonthlyEntity> batch) {
        Map<Long, PayrollItemEntity> itemsById = queryService.allItems().stream()
                .collect(Collectors.toMap(PayrollItemEntity::getId, i -> i, (a, b) -> a));
        List<PayrollItemEntity> out = new ArrayList<>();
        if (batch.isEmpty()) {
            return out;
        }
        for (Column col : PayrollCalcSupport.readColumns(batch.get(0).getItemValues())) {
            PayrollItemEntity item = itemsById.get(col.itemId());
            if (validator.isMonthlyManualItem(item)) {
                out.add(item);
            }
        }
        return out;
    }

    private List<BaseEmpRow> batchEmployees(Set<Long> empIds) {
        return employeeRefMapper.baseEmployees().stream()
                .filter(e -> empIds.contains(e.employeeId()))
                .toList();
    }

    private Map<Long, BaseEmpRow> baseEmpById() {
        return employeeRefMapper.baseEmployees().stream()
                .collect(Collectors.toMap(BaseEmpRow::employeeId, e -> e, (a, b) -> a));
    }

    private static Map<Integer, Long> matchMonthlyManualCols(Map<String, Integer> header,
            List<PayrollItemEntity> manualItems) {
        Map<String, Long> byName = manualItems.stream()
                .collect(Collectors.toMap(i -> OaTexts.text(i.getName()), PayrollItemEntity::getId, (a, b) -> a));
        Map<Integer, Long> out = new LinkedHashMap<>();
        header.forEach((colName, idx) -> {
            Long itemId = byName.get(colName);
            if (itemId != null) {
                out.put(idx, itemId);
            }
        });
        return out;
    }

    private List<MonthlyImportRow> parseMonthlyRows(List<List<String>> rows, Map<String, Integer> header,
            Map<Integer, Long> colItemIds, EmpIndex index, Map<Long, PayrollMonthlyEntity> monthlyByEmp) {
        int empNoCol = SheetTextUtils.column(header, COL_EMP_NO);
        int nameCol = SheetTextUtils.column(header, COL_EMP_NAME);
        int idCol = SheetTextUtils.column(header, COL_EMP_ID);
        Map<Integer, String> labels = new LinkedHashMap<>();
        header.forEach((name, idx) -> labels.put(idx, name));
        List<MonthlyImportRow> parsed = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (SheetTextUtils.blankRow(row)) {
                continue;
            }
            parseSingleRow(row, i + 2, empNoCol, nameCol, idCol, colItemIds, labels,
                    index, monthlyByEmp, parsed, errors);
        }
        validator.checkImportErrors(errors);
        return parsed;
    }

    private void parseSingleRow(List<String> row, int lineNo, int empNoCol, int nameCol, int idCol,
            Map<Integer, Long> colItemIds, Map<Integer, String> labels, EmpIndex index,
            Map<Long, PayrollMonthlyEntity> monthlyByEmp, List<MonthlyImportRow> parsed, List<String> errors) {
        BaseEmpRow emp = index.resolve(SheetTextUtils.value(row, idCol),
                SheetTextUtils.value(row, empNoCol), SheetTextUtils.value(row, nameCol));
        PayrollMonthlyEntity monthly = emp == null ? null : monthlyByEmp.get(emp.employeeId());
        if (monthly == null) {
            errors.add(validator.lineError(lineNo, "员工不在该考勤组本月计薪单内或姓名重名"));
            return;
        }
        List<MoneyCell<Long>> values = PayrollBaseOperatingImportSupport.readMoneyCells(
                row, colItemIds, labels, lineNo, errors, validator);
        if (values != null && !values.isEmpty()) {
            parsed.add(new MonthlyImportRow(monthly, values));
        }
    }

    private List<String> applyMonthlyImport(List<MonthlyImportRow> parsed, EmpIndex index) {
        List<String> names = new ArrayList<>();
        for (MonthlyImportRow entry : parsed) {
            PayrollMonthlyEntity monthly = entry.monthly();
            List<Column> columns = new ArrayList<>(PayrollCalcSupport.readColumns(monthly.getItemValues()));
            if (applyRowColumns(monthly, columns, entry.values())) {
                calculateWriteService.refreshDerivedAfterPatch(monthly, columns);
                monthly.setItemValues(PayrollCalcSupport.writeColumns(columns));
                PayrollZoneSqlSupport.updateById(monthlyMapper, monthly,
                        PayrollMonthlyEntity::getId, PayrollMonthlyEntity::getZone);
                BaseEmpRow emp = index.byId(monthly.getEmployeeId());
                names.add(emp == null ? String.valueOf(monthly.getEmployeeId()) : OaTexts.text(emp.empName()));
            }
        }
        return names;
    }

    private boolean applyRowColumns(PayrollMonthlyEntity monthly, List<Column> columns,
            List<MoneyCell<Long>> values) {
        Map<Long, BigDecimal> nextByItem = new LinkedHashMap<>();
        values.forEach(c -> nextByItem.put(c.key(), c.amount()));
        boolean changed = false;
        for (int idx = 0; idx < columns.size(); idx++) {
            Column col = columns.get(idx);
            BigDecimal next = nextByItem.get(col.itemId());
            if (next == null) {
                continue;
            }
            BigDecimal old = PayrollCalcSupport.money(col.amount());
            columns.set(idx, col.withEdit(next));
            editLogWriter.record(monthly, col, old, next, PayrollMonthlyEditSourceEnum.DIRECT, null);
            changed = true;
        }
        return changed;
    }

    private static Map<Long, BigDecimal> columnAmountMap(PayrollMonthlyEntity monthly) {
        Map<Long, BigDecimal> map = new LinkedHashMap<>();
        for (Column col : PayrollCalcSupport.readColumns(monthly.getItemValues())) {
            map.put(col.itemId(), col.amount());
        }
        return map;
    }

    private record MonthlyImportRow(PayrollMonthlyEntity monthly, List<MoneyCell<Long>> values) {
    }
}
