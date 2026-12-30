package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgExcelConstants;
import com.jc.oa.hros.org.dto.OrgImportRequest;
import com.jc.oa.hros.org.dto.OrgImportResultView;
import com.jc.oa.hros.org.dto.PositionSaveRequest;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgExcelCellUtils;
import com.jc.oa.hros.org.util.OrgExcelSheetUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 岗位 Excel 导入 (新增 / 更新两轨同一解析器):
 * 更新行按「岗位ID」或「岗位编号」定位; 空单元格 = 保留原值 (岗位写服务本身按 null 保留),
 * 「在职人数 / 状态」列只读参考 —— 统计列现算、停启用走专门端点, 导入不改。
 * 类别/所属部门按名称或斜杠全路径定位, 重名要求填全路径。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrgPositionExcelImportService {

    private final OrgExcelImportSupport support;
    private final OrgExcelImportRowWriter rowWriter;
    private final OrgExcelImportCatalog lookup;
    private final OrgPositionMapper positionMapper;
    private final OrgPositionQueryService positionQueryService;

    /** 导入数据行 (update=true 定位不到目标即该行失败) */
    public OrgImportResultView importPositions(OrgImportRequest req, boolean update) {
        List<List<String>> rows = support.readRows(req.filePath());
        PositionColumns columns = PositionColumns.of(OrgExcelSheetUtils.headerIndex(rows.get(0)));
        if (columns.name() < 0) {
            throw OrgErrorCode.IMPORT_HEADER_MISSING.of(OrgExcelConstants.POSITION_COL_NAME);
        }
        OrgExcelImportCatalog.DepartmentSnapshot departments = lookup.departments();
        OrgExcelImportCatalog.CategorySnapshot categories = lookup.categories();
        int success = 0;
        List<List<String>> errors = new ArrayList<>();
        boolean hasData = false;
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            if (OrgExcelSheetUtils.blankRow(row)) {
                continue;
            }
            hasData = true;
            int line = i + 1;
            try {
                rowWriter.writePosition(build(row, columns, update, departments, categories));
                success++;
            } catch (BizException e) {
                log.warn(OrgExcelConstants.LOG_ROW_FAILED, line, e);
                errors.add(List.of(String.valueOf(line), e.getMessage()));
            }
        }
        if (!hasData) {
            throw OrgErrorCode.IMPORT_SHEET_EMPTY.of();
        }
        return support.result(success, errors, OrgExcelConstants.SHEET_POSITION);
    }

    private PositionSaveRequest build(List<String> row, PositionColumns columns, boolean update,
            OrgExcelImportCatalog.DepartmentSnapshot departments,
            OrgExcelImportCatalog.CategorySnapshot categories) {
        OrgPositionEntity current = update ? locate(row, columns) : null;
        return new PositionSaveRequest(
                current == null ? null : String.valueOf(current.getId()),
                resolveName(row, columns, current),
                cellText(row, columns.number()),
                cellText(row, columns.alias()),
                resolveCategory(row, columns, categories),
                resolveDepartment(row, columns, departments),
                cellText(row, columns.duty()),
                cellText(row, columns.education()),
                cellText(row, columns.requirement()),
                OrgExcelCellUtils.bool(OrgExcelSheetUtils.value(row, columns.management()),
                        OrgExcelConstants.POSITION_COL_MANAGEMENT),
                OrgExcelCellUtils.bool(OrgExcelSheetUtils.value(row, columns.keyRole()),
                        OrgExcelConstants.POSITION_COL_KEY_ROLE),
                OrgExcelCellUtils.bool(OrgExcelSheetUtils.value(row, columns.developer()),
                        OrgExcelConstants.POSITION_COL_DEVELOPER),
                null,
                null,
                null,
                null,
                null,
                cellText(row, columns.remark()),
                resolveOpenDate(row, columns),
                null,
                null,
                null,
                null,
                null);
    }

    /** 更新定位: 岗位ID 优先, 其次岗位编号; 两者都空/查无即该行失败 */
    private OrgPositionEntity locate(List<String> row, PositionColumns columns) {
        String rawId = OrgExcelSheetUtils.value(row, columns.id());
        if (OaTexts.hasText(rawId)) {
            Long id = OrgIdUtils.parseOrNull(rawId);
            OrgPositionEntity found = positionQueryService.findOrNull(id);
            if (found == null) {
                throw OrgExcelCellUtils.rowError(
                        String.format(OrgExcelConstants.MSG_POSITION_NOT_FOUND_BY_ID, rawId));
            }
            return found;
        }
        String rawNumber = OrgExcelSheetUtils.value(row, columns.number());
        if (!OaTexts.hasText(rawNumber)) {
            throw OrgExcelCellUtils.rowError(OrgExcelConstants.MSG_POSITION_ID_OR_NUMBER_REQUIRED);
        }
        OrgPositionEntity found = positionMapper.selectOne(Wrappers.<OrgPositionEntity>lambdaQuery()
                .eq(OrgPositionEntity::getJobTitleNumber, OaTexts.trim(rawNumber)));
        if (found == null) {
            throw OrgExcelCellUtils.rowError(
                    String.format(OrgExcelConstants.MSG_POSITION_NOT_FOUND_BY_NUMBER, rawNumber));
        }
        return found;
    }

    /** 名称: 新增必填, 更新空 = 保留原值; 长度 1~100 */
    private static String resolveName(List<String> row, PositionColumns columns,
            OrgPositionEntity current) {
        String raw = OrgExcelSheetUtils.value(row, columns.name());
        if (!OaTexts.hasText(raw)) {
            if (current == null) {
                throw OrgExcelCellUtils.rowError(OrgExcelConstants.MSG_POSITION_NAME_REQUIRED);
            }
            return OaTexts.text(current.getName());
        }
        return OrgExcelCellUtils.name(raw, OrgExcelConstants.POSITION_NAME_MIN_LEN,
                OrgExcelConstants.POSITION_NAME_MAX_LEN,
                OrgExcelConstants.MSG_POSITION_NAME_TOO_LONG);
    }

    /** 类别: 空 = 新增未分类/更新保持; 有值按名称或全路径定位 */
    private String resolveCategory(List<String> row, PositionColumns columns,
            OrgExcelImportCatalog.CategorySnapshot categories) {
        String raw = OrgExcelSheetUtils.value(row, columns.category());
        return OaTexts.hasText(raw)
                ? String.valueOf(lookup.resolveCategoryId(raw, categories)) : null;
    }

    /** 所属部门: 空 = 不挂部门/更新保持; 有值按名称或全路径定位启用部门 */
    private String resolveDepartment(List<String> row, PositionColumns columns,
            OrgExcelImportCatalog.DepartmentSnapshot departments) {
        String raw = OrgExcelSheetUtils.value(row, columns.department());
        return OaTexts.hasText(raw)
                ? String.valueOf(lookup.resolveDepartmentId(raw, departments)) : null;
    }

    /** 启用日期: 空 = 新增落今天/更新保留; 有值先校验格式 (服务层再解析一次) */
    private static String resolveOpenDate(List<String> row, PositionColumns columns) {
        String raw = OrgExcelSheetUtils.value(row, columns.openDate());
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        OrgExcelCellUtils.date(raw, OrgExcelConstants.DEPT_COL_OPEN_DATE);
        return OaTexts.trim(raw);
    }

    private static String cellText(List<String> row, int column) {
        String raw = OrgExcelSheetUtils.value(row, column);
        return OaTexts.hasText(raw) ? OaTexts.trim(raw) : null;
    }

    /** 岗位表头列号 (在职人数/状态列只读参考, 不进请求) */
    private record PositionColumns(int id, int name, int number, int alias, int category,
            int department, int education, int duty, int requirement, int management,
            int keyRole, int developer, int remark, int openDate) {

        static PositionColumns of(Map<String, Integer> header) {
            return new PositionColumns(
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_ID_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_NAME_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_NUMBER_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_ALIAS),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_CATEGORY_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_DEPARTMENT_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_EDUCATION),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_DUTY_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_REQUIREMENT),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_MANAGEMENT),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_KEY_ROLE),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_DEVELOPER),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_REMARK),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.POSITION_COL_OPEN_DATE));
        }
    }
}
