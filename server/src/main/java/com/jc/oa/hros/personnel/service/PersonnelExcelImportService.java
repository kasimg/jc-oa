package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelExcelTexts;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import com.jc.oa.hros.personnel.PersonnelUpdateTexts;
import com.jc.oa.hros.personnel.dto.EmployeeSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelImportResultView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.util.PersonnelExcelCellUtils;
import com.jc.oa.hros.personnel.util.PersonnelExcelFileStore;
import com.jc.oa.hros.personnel.util.PersonnelSheetUtils;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 人事花名册导入 (一步 multipart; 原站 import_full 两步链路不可用, 沙箱自定义):
 * 表头按中文列名识别 (导出模板同源), 新增模式缺「姓名」/更新模式缺「工号」整批拒;
 * 数据行逐行独立事务, 坏行只记错误 Excel; 新增行落待入职 (-1), 更新模式按工号定位且只改非空列;
 * 部门/岗位按名称定位 (重名即该行失败)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonnelExcelImportService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelRefMapper refMapper;
    private final PersonnelExcelImportRowWriter rowWriter;
    private final PersonnelExcelFileStore fileStore;
    private final PersonnelExcelImportValidator excelImportValidator;

    /** 导入数据行 (文件层/表头/数据行闸外置 {@link PersonnelExcelImportValidator}) */
    public PersonnelImportResultView importRoster(MultipartFile file, Integer mode) {
        int importMode = normalizeMode(mode);
        List<List<String>> rows = PersonnelSheetUtils.read(readChecked(file));
        excelImportValidator.checkRows(rows);
        Columns columns = Columns.of(PersonnelSheetUtils.headerIndex(rows.get(0)));
        excelImportValidator.checkHeader(columns.name(), columns.empNo(), importMode);
        PersonnelImportLookupSupport lookup = new PersonnelImportLookupSupport(
                refMapper.departments(), refMapper.positions());
        int success = 0;
        boolean hasData = false;
        List<List<String>> errors = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (PersonnelSheetUtils.blankRow(row)) {
                continue;
            }
            hasData = true;
            int line = i + 1;
            try {
                if (importMode == PersonnelFieldConstants.IMPORT_MODE_UPDATE) {
                    rowWriter.update(buildUpdate(row, columns, lookup));
                } else {
                    rowWriter.save(build(row, columns, lookup));
                }
                success++;
            } catch (BizException e) {
                log.warn(PersonnelExcelTexts.LOG_ROW_FAILED, line, e);
                errors.add(List.of(String.valueOf(line), e.getMessage()));
            }
        }
        excelImportValidator.checkHasData(hasData);
        return result(success, errors);
    }

    /** 导入模式闸: 缺省新增; 只认 1 新增 / 2 按工号更新 */
    private static int normalizeMode(Integer mode) {
        if (mode == null || mode == PersonnelFieldConstants.IMPORT_MODE_ADD) {
            return PersonnelFieldConstants.IMPORT_MODE_ADD;
        }
        if (mode == PersonnelFieldConstants.IMPORT_MODE_UPDATE) {
            return PersonnelFieldConstants.IMPORT_MODE_UPDATE;
        }
        throw PersonnelErrorCode.IMPORT_MODE_INVALID.of();
    }

    /** 文件字节读取 (文件层闸外置 {@link PersonnelExcelImportValidator#checkImportFile};
     *  读取失败折 IMPORT_FILE_UNREADABLE) */
    private byte[] readChecked(MultipartFile file) {
        excelImportValidator.checkImportFile(file);
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw PersonnelErrorCode.IMPORT_FILE_UNREADABLE.of();
        }
    }

    /** 行 → 建档请求 (id 空 = 新增; 校验细节交给写服务/factory, 失败即该行错误) */
    private static EmployeeSaveRequest build(List<String> row, Columns columns,
            PersonnelImportLookupSupport lookup) {
        String name = PersonnelSheetUtils.value(row, columns.name());
        if (!OaTexts.hasText(name)) {
            throw PersonnelExcelCellUtils.rowError(PersonnelExcelTexts.MSG_NAME_REQUIRED);
        }
        Integer sex = PersonnelExcelCellUtils.sex(PersonnelSheetUtils.value(row, columns.sex()));
        Long departmentId = lookup.department(PersonnelSheetUtils.value(row, columns.department()));
        Long positionId = lookup.position(PersonnelSheetUtils.value(row, columns.position()));
        String hireDate = PersonnelSheetUtils.value(row, columns.hireDate());
        PersonnelExcelCellUtils.date(hireDate, PersonnelExcelTexts.COL_HIRE_DATE);
        Integer probation = PersonnelExcelCellUtils.integer(
                PersonnelSheetUtils.value(row, columns.probation()), PersonnelExcelTexts.COL_PROBATION);
        Integer workType = PersonnelExcelCellUtils.workType(
                PersonnelSheetUtils.value(row, columns.workType()));
        return new EmployeeSaveRequest(null,
                PersonnelSheetUtils.value(row, columns.empNo()),
                name, sex,
                PersonnelSheetUtils.value(row, columns.mobile()),
                PersonnelSheetUtils.value(row, columns.email()),
                idText(departmentId), idText(positionId), hireDate, probation,
                PersonnelSheetUtils.value(row, columns.remark()),
                null, null, workType, null, null);
    }

    /** 行 → 全量编辑键面 (更新模式: 空白单元格 = 不改该字段, 不改在职状态) */
    private Map<String, Object> buildUpdate(List<String> row, Columns columns,
            PersonnelImportLookupSupport lookup) {
        Long employeeId = employeeId(PersonnelSheetUtils.value(row, columns.empNo()));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(PersonnelUpdateTexts.K_ID, String.valueOf(employeeId));
        putText(body, PersonnelUpdateTexts.K_EMP_NAME,
                PersonnelSheetUtils.value(row, columns.name()));
        putText(body, PersonnelUpdateTexts.K_MOBILE,
                PersonnelSheetUtils.value(row, columns.mobile()));
        putText(body, PersonnelUpdateTexts.K_EMAIL,
                PersonnelSheetUtils.value(row, columns.email()));
        putText(body, PersonnelUpdateTexts.K_REMARK,
                PersonnelSheetUtils.value(row, columns.remark()));
        putInteger(body, PersonnelUpdateTexts.K_SEX,
                PersonnelExcelCellUtils.sexOrNull(PersonnelSheetUtils.value(row, columns.sex())));
        putInteger(body, PersonnelUpdateTexts.K_PROBATION,
                PersonnelExcelCellUtils.integer(PersonnelSheetUtils.value(row, columns.probation()),
                        PersonnelExcelTexts.COL_PROBATION));
        putInteger(body, PersonnelUpdateTexts.K_WORK_TYPE,
                PersonnelExcelCellUtils.workType(
                        PersonnelSheetUtils.value(row, columns.workType())));
        putReference(body, PersonnelUpdateTexts.K_DEP_ID,
                PersonnelSheetUtils.value(row, columns.department()), lookup::department);
        putReference(body, PersonnelUpdateTexts.K_JOB_TITLE_ID,
                PersonnelSheetUtils.value(row, columns.position()), lookup::position);
        String hireDate = PersonnelSheetUtils.value(row, columns.hireDate());
        if (OaTexts.hasText(hireDate)) {
            PersonnelExcelCellUtils.date(hireDate, PersonnelExcelTexts.COL_HIRE_DATE);
            body.put(PersonnelUpdateTexts.K_HIRE_DATE, OaTexts.trim(hireDate));
        }
        return body;
    }

    /** 工号 → 员工 id (更新模式定位键; 空/查无均为该行错误) */
    private Long employeeId(String empNo) {
        if (!OaTexts.hasText(empNo)) {
            throw PersonnelExcelCellUtils.rowError(PersonnelExcelTexts.MSG_EMP_NO_REQUIRED);
        }
        String key = OaTexts.trim(empNo);
        PersonnelEmployeeEntity employee = employeeMapper.selectOne(
                Wrappers.<PersonnelEmployeeEntity>lambdaQuery()
                        .eq(PersonnelEmployeeEntity::getEmpNo, key)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (employee == null) {
            throw PersonnelExcelCellUtils.rowError(
                    String.format(PersonnelExcelTexts.MSG_EMP_NO_NOT_FOUND, key));
        }
        return employee.getId();
    }

    private static void putText(Map<String, Object> body, String key, String value) {
        if (OaTexts.hasText(value)) {
            body.put(key, OaTexts.trim(value));
        }
    }

    private static void putInteger(Map<String, Object> body, String key, Integer value) {
        if (value != null) {
            body.put(key, value);
        }
    }

    private static void putReference(Map<String, Object> body, String key, String raw,
            Function<String, Long> resolver) {
        if (OaTexts.hasText(raw)) {
            body.put(key, String.valueOf(resolver.apply(raw)));
        }
    }

    /** 部分成功结果: 有错误行才生成错误 Excel (无错误时 url 为 null) */
    private PersonnelImportResultView result(int success, List<List<String>> errors) {
        String errorExcelUrl = errors.isEmpty() ? null : storeErrors(errors);
        return new PersonnelImportResultView(success, errors.size(), errorExcelUrl);
    }

    /** 错误 Excel: 两列「行号 / 错误原因」, 落导出目录复用同一受控下载地址 */
    private String storeErrors(List<List<String>> errors) {
        byte[] bytes = PersonnelSheetUtils.write(PersonnelFieldTexts.SHEET_ERROR,
                PersonnelFieldTexts.ERROR_HEADERS, errors);
        String displayName = String.format(PersonnelFieldTexts.ERROR_NAME,
                PersonnelFieldTexts.SHEET_EMPLOYEE, OaTime.DATE.format(OaTime.today()));
        String relPath = fileStore.storeExport(displayName, bytes);
        return String.format(PersonnelFieldConstants.EXPORT_URL_TEMPLATE,
                URLEncoder.encode(relPath, StandardCharsets.UTF_8));
    }

    private static String idText(Long id) {
        return id == null ? null : String.valueOf(id);
    }

    /** 表头列号 (按别名解析; -1 = 未命中) */
    private record Columns(int name, int sex, int mobile, int empNo, int email, int department,
            int position, int hireDate, int probation, int workType, int remark) {

        static Columns of(Map<String, Integer> index) {
            return new Columns(
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.NAME_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.SEX_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.MOBILE_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.EMP_NO_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.EMAIL_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.DEPARTMENT_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.POSITION_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.HIRE_DATE_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.PROBATION_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.WORK_TYPE_ALIASES),
                    PersonnelSheetUtils.column(index, PersonnelExcelTexts.REMARK_ALIASES));
        }
    }
}
