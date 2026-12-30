package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgExcelConstants;
import com.jc.oa.hros.org.dto.OrgExportView;
import com.jc.oa.hros.org.entity.OrgCompanyEntity;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.enums.OrgDepartmentStatusEnum;
import com.jc.oa.hros.org.enums.OrgPositionStatusEnum;
import com.jc.oa.hros.org.mapper.OrgCompanyMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.util.OrgExcelFileStore;
import com.jc.oa.hros.org.util.OrgExcelSheetUtils;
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
 * 组织域 xlsx 导出 (POST /api/org/department/export、/api/org/position/export):
 * 同步生成文件落本域受控目录, 返回下载 url; 行集复用既有读服务/mapper, 不新开查询口径。
 * 状态列只是展示参考, 导入侧不改状态 (停启用走专门端点)。
 */
@Service
@RequiredArgsConstructor
public class OrgExcelExportService {

    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgPositionMapper positionMapper;
    private final OrgJobCategoryQueryService categoryQueryService;
    private final OrgTypeQueryService typeQueryService;
    private final OrgHeadcountQuery headcountQuery;
    private final OrgCompanyMapper companyMapper;
    private final OrgExcelFileStore fileStore;

    /** 部门导出: 全量未删行 (含停用), 上级部门出名称, 末列出斜杠全路径供回导定位 */
    @Transactional(readOnly = true)
    public OrgExportView exportDepartments() {
        List<OrgDepartmentEntity> rows = departmentQueryService.allSorted();
        Map<Long, String> fullPaths = departmentQueryService.fullNameById();
        Map<Long, String> names = departmentQueryService.nameById();
        Map<Integer, String> typeNames = typeQueryService.nameByKey();
        List<List<String>> lines = new ArrayList<>();
        for (OrgDepartmentEntity row : rows) {
            lines.add(deptLine(row, names, fullPaths, typeNames));
        }
        return store(OrgExcelConstants.SHEET_DEPT, OrgExcelConstants.DEPT_HEADERS, lines,
                OrgExcelConstants.DEPT_EXPORT_NAME);
    }

    /** 岗位导出: 全量未删行, 类别/部门出全路径, 在职人数按 1/2/3 现算 (不用手填统计列) */
    @Transactional(readOnly = true)
    public OrgExportView exportPositions() {
        List<OrgPositionEntity> rows = positionMapper.selectList(
                Wrappers.<OrgPositionEntity>lambdaQuery()
                        .orderByAsc(OrgPositionEntity::getName)
                        .orderByAsc(OrgPositionEntity::getId));
        Map<Long, String> categories = categoryQueryService.fullNameById();
        Map<Long, String> departments = departmentQueryService.fullNameById();
        Map<Long, Long> activeCounts = activeCountsByPosition();
        List<List<String>> lines = new ArrayList<>();
        for (OrgPositionEntity row : rows) {
            lines.add(positionLine(row, categories, departments, activeCounts));
        }
        return store(OrgExcelConstants.SHEET_POSITION, OrgExcelConstants.POSITION_HEADERS, lines,
                OrgExcelConstants.POSITION_EXPORT_NAME);
    }

    private static List<String> deptLine(OrgDepartmentEntity row, Map<Long, String> names,
            Map<Long, String> fullPaths, Map<Integer, String> typeNames) {
        String parentName = row.getParentId() == null
                ? OaConstants.EMPTY : names.getOrDefault(row.getParentId(), OaConstants.EMPTY);
        return List.of(
                numberText(row.getId()),
                OaTexts.text(row.getName()),
                OaTexts.text(row.getSerialNo()),
                typeNames.getOrDefault(row.getCategory(), OaConstants.EMPTY),
                OrgDepartmentStatusEnum.textOf(row.getStatus()),
                dateText(row.getOpenDate()),
                dateText(row.getCloseDate()),
                OaTexts.text(row.getShortName()),
                OaTexts.text(row.getAbility()),
                OaTexts.text(row.getDescription()),
                OaTexts.text(row.getRemark()),
                yesNo(row.getIsVirtual()),
                OaTexts.text(row.getLeaderName()),
                OaTexts.text(row.getBranchLeaderName()),
                numberText(row.getSort()),
                parentName,
                fullPaths.getOrDefault(row.getId(), OaTexts.text(row.getName())));
    }

    private static List<String> positionLine(OrgPositionEntity row,
            Map<Long, String> categories, Map<Long, String> departments,
            Map<Long, Long> activeCounts) {
        return List.of(
                numberText(row.getId()),
                OaTexts.text(row.getName()),
                OaTexts.text(row.getJobTitleNumber()),
                OaTexts.text(row.getAlias()),
                categories.getOrDefault(row.getJobTitleGroupId(), OaConstants.EMPTY),
                departments.getOrDefault(row.getDepartmentId(), OaConstants.EMPTY),
                OaTexts.text(row.getEducationRequirement()),
                OaTexts.text(row.getDuty()),
                OaTexts.text(row.getJobTitleRequirement()),
                yesNo(row.getIsManagement()),
                yesNo(row.getIsKeyRole()),
                yesNo(row.getIsDeveloper()),
                numberText(activeCounts.get(row.getId())),
                OrgPositionStatusEnum.textOf(row.getStatus()),
                dateText(row.getOpenDate()),
                dateText(row.getCloseDate()),
                OaTexts.text(row.getRemark()));
    }

    /** 岗位在职人数 (试用/正式/待离职), 一次分组查询 */
    private Map<Long, Long> activeCountsByPosition() {
        Map<Long, Long> out = new LinkedHashMap<>();
        for (OrgHeadcountQuery.PositionStatusRow row : headcountQuery.positionStatusCounts()) {
            if (isActive(row.workStatus())) {
                out.merge(row.positionId(), row.cnt(), Long::sum);
            }
        }
        return out;
    }

    private static boolean isActive(int workStatus) {
        return workStatus == 1 || workStatus == 2 || workStatus == 3;
    }

    private OrgExportView store(String sheet, String[] headers, List<List<String>> lines,
            String nameTemplate) {
        byte[] bytes = OrgExcelSheetUtils.write(sheet, headers, lines);
        String displayName = String.format(nameTemplate, companyName(),
                OaTime.DATE.format(OaTime.today()));
        String relPath = fileStore.storeExport(displayName, bytes);
        String url = String.format(OrgExcelConstants.EXPORT_URL_TEMPLATE,
                URLEncoder.encode(relPath, StandardCharsets.UTF_8));
        return new OrgExportView(url);
    }

    /** 公司名单例 (无行/空名回「公司」) */
    private String companyName() {
        OrgCompanyEntity company = companyMapper.selectById(OrgExcelConstants.COMPANY_ID);
        return company == null || !OaTexts.hasText(company.getName())
                ? OrgExcelConstants.COMPANY_FALLBACK : company.getName();
    }

    private static String numberText(Long value) {
        return value == null ? OaConstants.EMPTY : String.valueOf(value);
    }

    private static String numberText(Integer value) {
        return value == null ? OaConstants.EMPTY : String.valueOf(value);
    }

    private static String dateText(LocalDate date) {
        return date == null ? OaConstants.EMPTY : OaTime.DATE.format(date);
    }

    private static String yesNo(Boolean value) {
        return Boolean.TRUE.equals(value) ? OrgExcelConstants.YES : OrgExcelConstants.NO;
    }
}
