package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelExcelTexts;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import com.jc.oa.hros.personnel.PersonnelLedgerTexts;
import com.jc.oa.hros.personnel.dto.PersonnelExportView;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerChangeRow;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerEntryRow;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerFormalRow;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerLeaveRow;
import com.jc.oa.hros.personnel.dto.PersonnelRosterFilterRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.SexEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.CompanyRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.PositionRow;
import com.jc.oa.hros.personnel.util.PersonnelExcelFileStore;
import com.jc.oa.hros.personnel.util.PersonnelSheetUtils;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事 xlsx 导出 (POST /api/personnel/employee/roster/export): 按当前花名册筛选/排序与数据范围
 * 生成导入同构模板 (10 列), 同步落本域受控目录, 返回下载 url。
 * 列口径与导入表头单源 (PersonnelExcelTexts), 导出文件可直接改完回导 (回导落待入职)。
 */
@Service
@RequiredArgsConstructor
public class PersonnelExcelExportService {

    private final PersonnelRefMapper refMapper;
    private final PersonnelExcelFileStore fileStore;
    private final PersonnelLedgerQueryService ledgerQueryService;
    private final PersonnelRosterQueryService rosterQueryService;

    /** 花名册导出 (无参兼容): 缺省在册口径 + 组织数据范围 */
    @Transactional(readOnly = true)
    public PersonnelExportView exportRoster() {
        return exportRoster(new PersonnelRosterFilterRequest(
                null, null, null, null, null, null, null, null, null, null, null, null, null));
    }

    /** 花名册导出: 与 /roster 共享全部筛选、排序与组织数据域隔离 */
    @Transactional(readOnly = true)
    public PersonnelExportView exportRoster(PersonnelRosterFilterRequest filter) {
        List<PersonnelEmployeeEntity> rows = rosterQueryService.exportEntities(filter);
        Map<Long, String> departments = departmentNames();
        Map<Long, String> positions = positionNames();
        List<List<String>> lines = new ArrayList<>();
        for (PersonnelEmployeeEntity row : rows) {
            lines.add(rosterLine(row, departments, positions));
        }
        return store(lines);
    }

    /** 异动台账导出: 按页签出同构表头 (tab 非法由台账服务折 PER-1108) */
    @Transactional(readOnly = true)
    public PersonnelExportView exportLedger(String tab, String keyword, String colFilters,
            String sortKey, String sortDir) {
        List<?> rows = ledgerQueryService.ledgerRows(tab, keyword, colFilters, sortKey, sortDir);
        List<List<String>> lines = rows.stream().map(row -> ledgerLine(tab, row)).toList();
        byte[] bytes = PersonnelSheetUtils.write(ledgerSheet(tab), ledgerHeaders(tab), lines);
        String displayName = String.format(PersonnelLedgerTexts.EXPORT_NAME, companyName(),
                OaTime.DATE.format(OaTime.today()));
        String relPath = fileStore.storeExport(displayName, bytes);
        return new PersonnelExportView(String.format(PersonnelFieldConstants.EXPORT_URL_TEMPLATE,
                URLEncoder.encode(relPath, StandardCharsets.UTF_8)));
    }

    private static String[] ledgerHeaders(String tab) {
        return switch (tab) {
            case PersonnelConstants.LEDGER_TAB_ENTRY -> PersonnelLedgerTexts.ENTRY_HEADERS;
            case PersonnelConstants.LEDGER_TAB_FORMAL -> PersonnelLedgerTexts.FORMAL_HEADERS;
            case PersonnelConstants.LEDGER_TAB_CHANGE -> PersonnelLedgerTexts.CHANGE_HEADERS;
            case PersonnelConstants.LEDGER_TAB_LEAVE -> PersonnelLedgerTexts.LEAVE_HEADERS;
            default -> throw PersonnelErrorCode.LEDGER_TAB_INVALID.of(OaTexts.text(tab));
        };
    }

    private static String ledgerSheet(String tab) {
        return switch (tab) {
            case PersonnelConstants.LEDGER_TAB_ENTRY -> PersonnelLedgerTexts.SHEET_ENTRY;
            case PersonnelConstants.LEDGER_TAB_FORMAL -> PersonnelLedgerTexts.SHEET_FORMAL;
            case PersonnelConstants.LEDGER_TAB_CHANGE -> PersonnelLedgerTexts.SHEET_CHANGE;
            case PersonnelConstants.LEDGER_TAB_LEAVE -> PersonnelLedgerTexts.SHEET_LEAVE;
            default -> throw PersonnelErrorCode.LEDGER_TAB_INVALID.of(OaTexts.text(tab));
        };
    }

    private static List<String> ledgerLine(String tab, Object row) {
        if (row instanceof LedgerEntryRow r) {
            return List.of(r.employeeName(), r.entryDate(), r.departmentName(), r.positionName(),
                    r.jobLevelName(), r.leaderName(), r.operatorName());
        }
        if (row instanceof LedgerFormalRow r) {
            return List.of(r.employeeName(), r.formalDate(), numberText(r.probationMonths()),
                    r.departmentName(), r.positionName(), r.jobLevelName(), r.leaderName(),
                    r.note(), r.operatorName());
        }
        if (row instanceof LedgerChangeRow r) {
            return List.of(r.employeeName(), r.taskTypeText(), r.effectiveDate(),
                    r.newDepartmentName(), r.oldDepartmentName(), r.newPositionName(),
                    r.oldPositionName(), r.newJobLevelName(), r.oldJobLevelName(),
                    r.newLeaderName());
        }
        if (row instanceof LedgerLeaveRow r) {
            return List.of(r.employeeName(), r.leaveDate(), r.leaveTypeText(), r.leaveReasonText(),
                    r.remark(), r.departmentName(), r.positionName(), r.jobLevelName(),
                    r.leaderName(), r.assetText());
        }
        throw PersonnelErrorCode.LEDGER_TAB_INVALID.of(OaTexts.text(tab));
    }

    private static List<String> rosterLine(PersonnelEmployeeEntity row,
            Map<Long, String> departments, Map<Long, String> positions) {
        return List.of(
                OaTexts.text(row.getEmpName()),
                SexEnum.textOf(row.getSex()),
                OaTexts.text(row.getMobile()),
                OaTexts.text(row.getEmpNo()),
                OaTexts.text(row.getEmail()),
                departments.getOrDefault(row.getDepartmentId(), OaConstants.EMPTY),
                positions.getOrDefault(row.getPositionId(), OaConstants.EMPTY),
                dateText(row.getHireDate()),
                numberText(row.getProbationMonths()),
                WorkTypeEnum.textOf(row.getWorkType()),
                OaTexts.text(row.getRemark()));
    }

    private Map<Long, String> departmentNames() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (DepartmentRow row : refMapper.departments()) {
            out.put(row.id(), OaTexts.text(row.name()));
        }
        return out;
    }

    private Map<Long, String> positionNames() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (PositionRow row : refMapper.positions()) {
            out.put(row.id(), OaTexts.text(row.name()));
        }
        return out;
    }

    private PersonnelExportView store(List<List<String>> lines) {
        byte[] bytes = PersonnelSheetUtils.write(PersonnelFieldTexts.SHEET_EMPLOYEE,
                PersonnelExcelTexts.ROSTER_HEADERS, lines);
        String displayName = String.format(PersonnelFieldTexts.EXPORT_NAME, companyName(),
                OaTime.DATE.format(OaTime.today()));
        String relPath = fileStore.storeExport(displayName, bytes);
        return new PersonnelExportView(String.format(PersonnelFieldConstants.EXPORT_URL_TEMPLATE,
                URLEncoder.encode(relPath, StandardCharsets.UTF_8)));
    }

    /** 公司名单例 (无行/空名回「公司」) */
    private String companyName() {
        CompanyRow company = refMapper.company();
        return company == null || !OaTexts.hasText(company.name())
                ? PersonnelFieldTexts.COMPANY_FALLBACK : company.name();
    }

    private static String numberText(Integer value) {
        return value == null ? OaConstants.EMPTY : String.valueOf(value);
    }

    private static String dateText(LocalDate date) {
        return date == null ? OaConstants.EMPTY : OaTime.DATE.format(date);
    }
}
