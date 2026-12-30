package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportResult;
import com.jc.oa.hros.payroll.dto.PayrollBaseImportTemplateView;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollArchiveSourceEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.BaseEmpRow;
import com.jc.oa.hros.payroll.service.support.PayrollBaseOperatingImportSupport;
import com.jc.oa.hros.payroll.service.support.PayrollBaseOperatingImportSupport.EmpIndex;
import com.jc.oa.hros.payroll.service.support.PayrollBaseOperatingImportSupport.MoneyCell;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.ArchiveItem;
import com.jc.oa.hros.payroll.service.support.PayrollFormatGate;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * 基地薪酬个人定薪 Excel 模板与批量导入服务 (V463 ticket 07).
 */
@Service
@RequiredArgsConstructor
public class PayrollBaseOperatingArchiveImportWriteService {

    private static final String COL_EMP_NO = "工号";
    private static final String COL_EMP_NAME = "姓名";
    private static final String COL_EMP_ID = "员工ID";
    private static final String COL_ENABLE_DATE = "生效日期";
    private static final String SHEET_ARCHIVE = "基地个人定薪";
    private static final String ARCHIVE_TPL_NAME = "基地个人定薪导入模板.xlsx";
    private static final String IMPORT_REASON = "Excel导入定薪";

    private final PayrollZoneService zoneService;
    private final PayrollQueryService queryService;
    private final PayrollOpLogWriteService opLog;
    private final PayrollFactory factory;
    private final PayrollArchiveMapper archiveMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollBaseOperatingValidator validator;

    /** 下载个人定薪导入模板 (预填本基地在职花名册与固定基准项目列) */
    @Transactional(readOnly = true)
    public PayrollBaseImportTemplateView archiveImportTemplate(long baseId) {
        return PayrollZoneHolder.callBase(baseId, () -> {
            List<PayrollItemEntity> items = archiveBaseItems();
            List<String> headers = new ArrayList<>();
            headers.add(COL_EMP_NO);
            headers.add(COL_EMP_NAME);
            headers.add(COL_ENABLE_DATE);
            items.forEach(i -> headers.add(OaTexts.text(i.getName())));

            String defaultDate = OaTime.today().withDayOfMonth(1).toString();
            List<List<String>> rows = baseRosterEmployees(baseId).stream()
                    .map(emp -> buildTemplateRow(emp, defaultDate, items.size())).toList();
            byte[] bytes = SheetTextUtils.write(SHEET_ARCHIVE, headers.toArray(String[]::new),
                    rows, PayrollErrorCode.EXPORT_FAILED::of);
            return new PayrollBaseImportTemplateView(ARCHIVE_TPL_NAME, Base64.getEncoder().encodeToString(bytes));
        });
    }

    /** 批量导入个人定薪 (zone=2, baseId; 按本基地花名册匹配, 整批校验失败回滚) */
    @Transactional
    public PayrollBaseImportResult importArchives(long baseId, String rawEnableDate, MultipartFile file) {
        return PayrollZoneHolder.callBase(baseId, () -> {
            List<List<String>> sheetRows = validator.readSheetRows(file);
            Map<String, Integer> header = SheetTextUtils.headerIndex(sheetRows.get(0));
            Map<Integer, PayrollItemEntity> itemCols = matchArchiveItemCols(header);
            validator.requireArchiveColumns(itemCols);

            LocalDate fallbackDate = OaTexts.hasText(rawEnableDate)
                    ? PayrollFormatGate.requireDate(rawEnableDate) : OaTime.today().withDayOfMonth(1);
            EmpIndex index = EmpIndex.of(baseRosterEmployees(baseId));
            List<ArchiveImportRow> parsed = parseArchiveRows(
                    validator.dataRows(sheetRows), header, fallbackDate, itemCols, index);
            List<String> updatedNames = applyArchiveImport(parsed);
            opLog.record(PayrollOpModuleEnum.ARCHIVE, PayrollOpActionEnum.CREATE,
                    SHEET_ARCHIVE, String.format(PayrollConstants.OP_DETAIL_ADJUST_COUNT, updatedNames.size()));
            return new PayrollBaseImportResult(updatedNames.size(), updatedNames);
        });
    }

    private List<String> buildTemplateRow(BaseEmpRow emp, String defaultDate, int itemCount) {
        List<String> row = new ArrayList<>();
        row.add(OaTexts.text(emp.empNo()));
        row.add(OaTexts.text(emp.empName()));
        row.add(defaultDate);
        for (int i = 0; i < itemCount; i++) {
            row.add(OaConstants.EMPTY);
        }
        return row;
    }

    private List<PayrollItemEntity> archiveBaseItems() {
        return queryService.allItems().stream().filter(validator::isArchiveBaseItem).toList();
    }

    private List<BaseEmpRow> baseRosterEmployees(long baseId) {
        Set<Long> depts = zoneService.baseDepartmentIds(baseId);
        return employeeRefMapper.baseEmployees().stream()
                .filter(e -> e.departmentId() != null && depts.contains(e.departmentId()))
                .filter(e -> e.workStatus() != PayrollConstants.EMPLOYEE_STATUS_LEFT)
                .toList();
    }

    private Map<Integer, PayrollItemEntity> matchArchiveItemCols(Map<String, Integer> header) {
        Map<String, PayrollItemEntity> byName = archiveBaseItems().stream()
                .collect(Collectors.toMap(i -> OaTexts.text(i.getName()), i -> i, (a, b) -> a));
        Map<Integer, PayrollItemEntity> out = new LinkedHashMap<>();
        header.forEach((colName, idx) -> {
            PayrollItemEntity item = byName.get(colName);
            if (item != null) {
                out.put(idx, item);
            }
        });
        return out;
    }

    private List<ArchiveImportRow> parseArchiveRows(List<List<String>> rows, Map<String, Integer> header,
            LocalDate fallbackDate, Map<Integer, PayrollItemEntity> itemCols, EmpIndex index) {
        int empNoCol = SheetTextUtils.column(header, COL_EMP_NO);
        int nameCol = SheetTextUtils.column(header, COL_EMP_NAME);
        int idCol = SheetTextUtils.column(header, COL_EMP_ID);
        int dateCol = SheetTextUtils.column(header, COL_ENABLE_DATE);
        Map<Integer, Long> idCols = new LinkedHashMap<>();
        Map<Integer, String> labels = new LinkedHashMap<>();
        itemCols.forEach((idx, item) -> {
            idCols.put(idx, item.getId());
            labels.put(idx, OaTexts.text(item.getName()));
        });
        List<ArchiveImportRow> parsed = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (SheetTextUtils.blankRow(row)) {
                continue;
            }
            parseSingleRow(row, i + 2, empNoCol, nameCol, idCol, dateCol, fallbackDate, idCols, labels,
                    index, parsed, errors);
        }
        validator.checkImportErrors(errors);
        return parsed;
    }

    private void parseSingleRow(List<String> row, int lineNo, int empNoCol, int nameCol, int idCol,
            int dateCol, LocalDate fallbackDate, Map<Integer, Long> idCols, Map<Integer, String> labels,
            EmpIndex index, List<ArchiveImportRow> parsed, List<String> errors) {
        BaseEmpRow emp = index.resolve(SheetTextUtils.value(row, idCol),
                SheetTextUtils.value(row, empNoCol), SheetTextUtils.value(row, nameCol));
        if (emp == null) {
            errors.add(validator.lineError(lineNo, "员工不存在、非本基地在职或姓名重名"));
            return;
        }
        LocalDate enableDate = resolveRowDate(SheetTextUtils.value(row, dateCol), fallbackDate, lineNo, errors);
        if (enableDate == null) {
            return;
        }
        List<MoneyCell<Long>> values = PayrollBaseOperatingImportSupport.readMoneyCells(
                row, idCols, labels, lineNo, errors, validator);
        if (values != null && !values.isEmpty()) {
            parsed.add(new ArchiveImportRow(emp, enableDate, values));
        }
    }

    private LocalDate resolveRowDate(String rawDate, LocalDate fallback, int lineNo, List<String> errors) {
        if (!OaTexts.hasText(rawDate)) {
            return fallback;
        }
        try {
            return PayrollFormatGate.requireDate(rawDate);
        } catch (RuntimeException e) {
            errors.add(validator.lineError(lineNo, "生效日期格式须为 yyyy-MM-dd（" + e.getMessage() + "）"));
            return null;
        }
    }

    private List<String> applyArchiveImport(List<ArchiveImportRow> parsed) {
        List<String> names = new ArrayList<>();
        for (ArchiveImportRow row : parsed) {
            long empId = row.emp().employeeId();
            archiveMapper.lockArchiveCell(empId);
            List<PayrollArchiveEntity> versions = archiveMapper.selectList(PayrollZoneSqlSupport.query(
                    Wrappers.<PayrollArchiveEntity>lambdaQuery()
                            .eq(PayrollArchiveEntity::getEmployeeId, empId)
                            .orderByAsc(PayrollArchiveEntity::getEnableDate)
                            .orderByAsc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone));
            PayrollArchiveEntity sameDay = versions.stream()
                    .filter(v -> row.enableDate().equals(v.getEnableDate())).findFirst().orElse(null);
            PayrollArchiveEntity base = pickBaseVersion(versions, row.enableDate());
            LinkedHashMap<Long, BigDecimal> merged = mergeArchiveValues(base, row.values());
            if (sameDay != null) {
                PayrollZoneSqlSupport.deleteById(archiveMapper, PayrollArchiveEntity::getId,
                        PayrollArchiveEntity::getZone, sameDay.getId());
            }
            int source = versions.isEmpty()
                    ? PayrollArchiveSourceEnum.FIX.code() : PayrollArchiveSourceEnum.ADJUST.code();
            List<ArchiveItem> items = new ArrayList<>();
            merged.forEach((k, v) -> items.add(new ArchiveItem(k, v)));
            archiveMapper.insert(factory.archiveVersion(empId, row.enableDate(),
                    groupTemplateOf(empId), items, source, IMPORT_REASON));
            names.add(OaTexts.text(row.emp().empName()));
        }
        return names;
    }

    private Long groupTemplateOf(long empId) {
        Long attGroupId = queryService.attGroupOfEmployee(empId);
        PayrollGroupEntity group = attGroupId == null ? null : queryService.findGroupByAttendanceGroupId(attGroupId);
        return group == null ? null : group.getTemplateId();
    }

    private static PayrollArchiveEntity pickBaseVersion(List<PayrollArchiveEntity> versions, LocalDate enableDate) {
        PayrollArchiveEntity base = null;
        for (PayrollArchiveEntity v : versions) {
            if (!v.getEnableDate().isAfter(enableDate)) {
                base = v;
            }
        }
        return base != null ? base : (versions.isEmpty() ? null : versions.get(0));
    }

    private static LinkedHashMap<Long, BigDecimal> mergeArchiveValues(PayrollArchiveEntity base,
            List<MoneyCell<Long>> updates) {
        LinkedHashMap<Long, BigDecimal> merged = new LinkedHashMap<>();
        if (base != null) {
            for (ArchiveItem item : PayrollCalcSupport.readArchiveItems(base.getItemValues())) {
                merged.put(item.itemId(), item.amount());
            }
        }
        updates.forEach(c -> merged.put(c.key(), c.amount()));
        return merged;
    }

    private record ArchiveImportRow(BaseEmpRow emp, LocalDate enableDate, List<MoneyCell<Long>> values) {
    }
}
