package com.jc.oa.hros.org.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgExcelConstants;
import com.jc.oa.hros.org.dto.DepartmentSaveRequest;
import com.jc.oa.hros.org.dto.OrgImportRequest;
import com.jc.oa.hros.org.dto.OrgImportResultView;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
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
 * 部门 Excel 导入 (新增 / 更新两轨同一解析器):
 * 表头按中文列名识别, 缺「部门名称」列整批拒; 数据行逐行独立事务, 坏行只记错误 Excel。
 * 更新行按「部门ID」或「组织编码」定位, 空单元格 = 保留原值 (不因导入把字段清空);
 * 「状态 / 停用日期」列只读参考, 导入不改停启用 (走专门端点)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrgDepartmentExcelImportService {

    private final OrgExcelImportSupport support;
    private final OrgExcelImportRowWriter rowWriter;
    private final OrgExcelImportCatalog lookup;
    private final OrgDepartmentQueryService departmentQueryService;

    /** 导入数据行 (update=true 定位不到目标即该行失败) */
    public OrgImportResultView importDepartments(OrgImportRequest req, boolean update) {
        List<List<String>> rows = support.readRows(req.filePath());
        DeptColumns columns = DeptColumns.of(OrgExcelSheetUtils.headerIndex(rows.get(0)));
        if (columns.name() < 0) {
            throw OrgErrorCode.IMPORT_HEADER_MISSING.of(OrgExcelConstants.DEPT_COL_NAME);
        }
        OrgExcelImportCatalog.DepartmentSnapshot snapshot = lookup.departments();
        Map<String, Integer> typeKeys = lookup.typeKeys();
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
                rowWriter.writeDepartment(build(row, columns, update, snapshot, typeKeys));
                success++;
                if (!update) {
                    // 新增后重建快照, 后续行可以挂到刚建好的部门下面
                    snapshot = lookup.departments();
                }
            } catch (BizException e) {
                log.warn(OrgExcelConstants.LOG_ROW_FAILED, line, e);
                errors.add(List.of(String.valueOf(line), e.getMessage()));
            }
        }
        if (!hasData) {
            throw OrgErrorCode.IMPORT_SHEET_EMPTY.of();
        }
        return support.result(success, errors, OrgExcelConstants.SHEET_DEPT);
    }

    private DepartmentSaveRequest build(List<String> row, DeptColumns columns, boolean update,
            OrgExcelImportCatalog.DepartmentSnapshot snapshot, Map<String, Integer> typeKeys) {
        OrgDepartmentEntity current = update ? locate(row, columns) : null;
        String rawName = OrgExcelSheetUtils.value(row, columns.name());
        String name = resolveName(rawName, current);
        return new DepartmentSaveRequest(
                current == null ? null : String.valueOf(current.getId()),
                resolveParent(row, columns, current, snapshot),
                name,
                textOrCurrent(row, columns.code(),
                        current == null ? null : current.getSerialNo()),
                resolveCategory(row, columns, current, typeKeys),
                textOrCurrent(row, columns.shortName(),
                        current == null ? null : current.getShortName()),
                textOrCurrent(row, columns.ability(),
                        current == null ? null : current.getAbility()),
                textOrCurrent(row, columns.description(),
                        current == null ? null : current.getDescription()),
                textOrCurrent(row, columns.remark(),
                        current == null ? null : current.getRemark()),
                OrgExcelCellUtils.bool(OrgExcelSheetUtils.value(row, columns.virtual()),
                        OrgExcelConstants.DEPT_COL_VIRTUAL),
                resolveOpenDate(row, columns),
                textOrCurrent(row, columns.leader(),
                        current == null ? null : current.getLeaderName()),
                textOrCurrent(row, columns.branchLeader(),
                        current == null ? null : current.getBranchLeaderName()),
                OrgExcelCellUtils.integer(OrgExcelSheetUtils.value(row, columns.sort()),
                        OrgExcelConstants.DEPT_COL_SORT));
    }

    /** 更新定位: 部门ID 优先, 其次组织编码; 两者都空/查无即该行失败 */
    private OrgDepartmentEntity locate(List<String> row, DeptColumns columns) {
        String rawId = OrgExcelSheetUtils.value(row, columns.id());
        if (OaTexts.hasText(rawId)) {
            Long id = OrgIdUtils.parseOrNull(rawId);
            OrgDepartmentEntity found = departmentQueryService.findOrNull(id);
            if (found == null) {
                throw OrgExcelCellUtils.rowError(
                        String.format(OrgExcelConstants.MSG_DEPT_NOT_FOUND_BY_ID, rawId));
            }
            return found;
        }
        String rawCode = OrgExcelSheetUtils.value(row, columns.code());
        if (!OaTexts.hasText(rawCode)) {
            throw OrgExcelCellUtils.rowError(OrgExcelConstants.MSG_DEPT_ID_OR_CODE_REQUIRED);
        }
        OrgDepartmentEntity found = departmentQueryService.findBySerialNo(rawCode);
        if (found == null) {
            throw OrgExcelCellUtils.rowError(
                    String.format(OrgExcelConstants.MSG_DEPT_NOT_FOUND_BY_CODE, rawCode));
        }
        return found;
    }

    /** 名称: 新增必填, 更新空 = 保留原值; 长度带与 save 端点同口径 */
    private static String resolveName(String rawName, OrgDepartmentEntity current) {
        if (!OaTexts.hasText(rawName)) {
            if (current == null) {
                throw OrgExcelCellUtils.rowError(OrgExcelConstants.MSG_DEPT_NAME_REQUIRED);
            }
            return OaTexts.text(current.getName());
        }
        return OrgExcelCellUtils.name(rawName, OrgConstants.DEPT_NAME_MIN_LEN,
                OrgConstants.DEPT_NAME_MAX_LEN, OrgExcelConstants.MSG_DEPT_NAME_LENGTH);
    }

    /** 上级部门: 空 = 新增挂根/更新保持原父; 有值按名称或全路径定位启用部门 */
    private String resolveParent(List<String> row, DeptColumns columns, OrgDepartmentEntity current,
            OrgExcelImportCatalog.DepartmentSnapshot snapshot) {
        String raw = OrgExcelSheetUtils.value(row, columns.parent());
        if (!OaTexts.hasText(raw)
                || OrgExcelConstants.ROOT_PARENT_MARKERS.contains(OaTexts.trim(raw))) {
            Long parentId = current == null ? null : current.getParentId();
            return parentId == null ? null : String.valueOf(parentId);
        }
        return String.valueOf(lookup.resolveParentId(raw, snapshot));
    }

    /** 组织类型: 空 = 新增用默认部门类型/更新保持原类型; 有值按字典名定位 */
    private Integer resolveCategory(List<String> row, DeptColumns columns,
            OrgDepartmentEntity current, Map<String, Integer> typeKeys) {
        String raw = OrgExcelSheetUtils.value(row, columns.type());
        if (!OaTexts.hasText(raw)) {
            return current == null ? null : current.getCategory();
        }
        return lookup.resolveTypeKey(raw, typeKeys);
    }

    /** 启用日期: 空 = 新增落今天/更新保留; 有值先校验格式 (服务层再解析一次) */
    private static String resolveOpenDate(List<String> row, DeptColumns columns) {
        String raw = OrgExcelSheetUtils.value(row, columns.openDate());
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        OrgExcelCellUtils.date(raw, OrgExcelConstants.DEPT_COL_OPEN_DATE);
        return OaTexts.trim(raw);
    }

    /** 文本列: 导入空 = 更新保留原值 / 新增留空 (不能因空单元格把已有文本清空) */
    private static String textOrCurrent(List<String> row, int column, String fallback) {
        String raw = OrgExcelSheetUtils.value(row, column);
        return OaTexts.hasText(raw) ? OaTexts.trim(raw) : fallback;
    }

    /** 部门表头列号 (只取导入用到的列; 状态/停用日期不出现在请求里) */
    private record DeptColumns(int id, int name, int code, int type, int parent, int shortName,
            int ability, int description, int remark, int virtual, int leader,
            int branchLeader, int sort, int openDate) {

        static DeptColumns of(Map<String, Integer> header) {
            return new DeptColumns(
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_ID_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_NAME_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_CODE_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_TYPE_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_PARENT_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_SHORT_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_ABILITY_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_DESCRIPTION_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_COL_REMARK),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_VIRTUAL_ALIASES),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_COL_LEADER),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_COL_BRANCH_LEADER),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_COL_SORT),
                    OrgExcelSheetUtils.column(header, OrgExcelConstants.DEPT_COL_OPEN_DATE));
        }
    }
}
