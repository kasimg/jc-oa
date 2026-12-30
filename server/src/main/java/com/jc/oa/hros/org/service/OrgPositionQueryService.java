package com.jc.oa.hros.org.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.dto.OrgPositionOptionView;
import com.jc.oa.hros.org.dto.PositionStatsView;
import com.jc.oa.hros.org.dto.PositionValidNameRequest;
import com.jc.oa.hros.org.dto.PositionValidNameView;
import com.jc.oa.hros.org.dto.PositionView;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import com.jc.oa.hros.org.enums.OrgPositionEmpStatEnum;
import com.jc.oa.hros.org.mapper.OrgPostRoleRefMapper;
import com.jc.oa.hros.org.mapper.OrgPositionMapper;
import com.jc.oa.hros.org.mapping.OrgPositionMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 岗位读服务: 分页列表 (关键字模糊名称/编号/别名 + 类别/部门精确筛选 + 表头筛选/排序/分面, id 倒序稳定)。
 * 原站 paged_list 的在职口径统计列一次分组反查员工表现算 (OrgHeadcountQuery 端口,
 * 2026-11-07 数据域清欠期② K 型收编: 员工在岗计数口径归人事域, 经咨询端口取数);
 * 维名 (类别/部门) 一次反查后 Java 拼列。
 * 统计口径见 OrgPositionEmpStatEnum 注释 (原站标签只观测到 4 个, 其余沙箱自定)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class OrgPositionQueryService {

    private final OrgPositionMapper positionMapper;
    private final OrgJobCategoryQueryService categoryQueryService;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgHeadcountQuery headcountQuery;
    private final OrgPostRoleRefMapper postRoleRefMapper;
    private final OrgPositionFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 分页 (向后兼容 5 参重载)。 */
    public PageView<PositionView> page(String keyword, Long categoryId, Long departmentId,
            long page, long size) {
        return page(keyword, categoryId, departmentId, null, null, null, page, size);
    }

    /** 分页: page 1 起; size 夹在 [1, OaConstants.PAGE_MAX_SIZE], 支持表头筛选与单列三态排序。 */
    public PageView<PositionView> page(String keyword, Long categoryId, Long departmentId,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.registry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                OrgConstants.KEY_POSITIONS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = OrgPositionSqlSupport.buildBasePredicates(
                keyword, categoryId, departmentId, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, "p.id", OrgPositionSqlSupport.FROM_SQL,
                basePredicates, baseParams, OrgPositionSqlSupport.DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                toViews(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), positionMapper.selectBatchIds(idPage.rows()),
                        OrgPositionEntity::getId)));
    }

    /** 岗位列表列交叉分面懒加载聚合 (跳过目标列自身条件, 共享顶栏筛选与字段 ACL)。 */
    public TableFacetResult facets(String keyword, Long categoryId, Long departmentId,
            String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.registry();
        tableFilterGate.validateFacetCol(OrgConstants.KEY_POSITIONS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                OrgConstants.KEY_POSITIONS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = OrgPositionSqlSupport.buildBasePredicates(
                keyword, categoryId, departmentId, baseParams);
        return tableFilterGate.queryFacets(
                OrgConstants.KEY_POSITIONS, registry, parsed, facetCol, facetKw, limit,
                OrgPositionSqlSupport.FROM_SQL, basePredicates, baseParams);
    }

    /** 单行 (可空语义方法: null = 不存在/已删) */
    public OrgPositionEntity findOrNull(Long id) {
        return id == null ? null : positionMapper.selectById(id);
    }

    /** 岗位名 (存在性校验合一: 查无抛 POSITION_NOT_FOUND。2026-11-07 从严刀跨域窄窗口 ——
     *  岗位对应角色维护迁 personnel 后 org 不出 entity, 校验仍压在映射写库前) */
    @Transactional(readOnly = true)
    public String requireName(Long id) {
        return OrgErrorCode.POSITION_NOT_FOUND.require(findOrNull(id)).getName();
    }

    /** 单行视图 by id (同上跨域窄窗口: 保存映射后回读带 postRoleName 的行视图, 查无同折 POSITION_NOT_FOUND) */
    @Transactional(readOnly = true)
    public PositionView viewById(Long id) {
        return toView(OrgErrorCode.POSITION_NOT_FOUND.require(findOrNull(id)));
    }

    /**
     * 名称查重 (原站 POST valid_exist_name 语义): isValid=true 表示查到同名行
     * (前端据此提示重名/引导还原停用岗), false = 可用; id 非空时排除自身。
     */
    public PositionValidNameView validName(PositionValidNameRequest req) {
        String name = OaTexts.trim(req.name());
        Long selfId = OrgIdUtils.parseOrNull(req.id());
        var query = Wrappers.<OrgPositionEntity>lambdaQuery()
                .eq(OrgPositionEntity::getName, name)
                .orderByAsc(OrgPositionEntity::getId);
        if (selfId != null) {
            query.ne(OrgPositionEntity::getId, selfId);
        }
        List<PositionValidNameView.ExistObj> objs = positionMapper.selectList(query).stream()
                .map(p -> new PositionValidNameView.ExistObj(p.getId(),
                        OaTexts.text(p.getName()), p.getStatus()))
                .toList();
        return new PositionValidNameView(!objs.isEmpty(), objs);
    }

    /**
     * 岗位候选 (2026-11-07 数据源单源刀): 全站岗位下拉唯一数据源, 全量未删行窄投影
     * (含停用 —— 存量引用回显与合并目标都要选得到, 前端按场景标记/过滤), id 升序稳定;
     * 无分页 (演示量级, 前端过滤), 不做统计列与维名拼列。
     */
    public List<OrgPositionOptionView> options() {
        return positionMapper.selectList(Wrappers.<OrgPositionEntity>lambdaQuery()
                        .orderByAsc(OrgPositionEntity::getId))
                .stream().map(OrgPositionMapping::positionOptionView).toList();
    }

    /** 行集 → 视图 (统计列按员工表现算, 维名缺失折空串/未分类; 对应角色一次反查) */
    public List<PositionView> toViews(List<OrgPositionEntity> entities) {
        Map<Long, String> categoryNames = categoryQueryService.nameById();
        Map<Long, String> groupFullNames = categoryQueryService.fullNameById();
        Map<Long, String> departmentNames = departmentQueryService.nameById();
        Map<Long, Map<Integer, Long>> statusCounts = statusCountsByPosition();
        Map<Long, String> postRoleNames = postRoleNamesByPosition();
        return entities.stream()
                .map(p -> OrgPositionMapping.positionView(p,
                        stats(p, statusCounts.get(p.getId()), departmentNames, groupFullNames),
                        categoryNames.get(p.getJobTitleGroupId()),
                        postRoleNames.get(p.getId())))
                .toList();
    }

    /** 单行视图 (写端点回读) */
    public PositionView toView(OrgPositionEntity entity) {
        return toViews(List.of(entity)).get(0);
    }

    /** 单行统计列 (depSet 原站恒空, 无部门集概念) */
    private static PositionStatsView stats(OrgPositionEntity p, Map<Integer, Long> byStatus,
            Map<Long, String> departmentNames, Map<Long, String> groupFullNames) {
        Map<Integer, Long> counts = byStatus == null ? Map.of() : byStatus;
        int current = (int) OrgPositionEmpStatEnum.CURRENT.count(counts);
        String groupName = p.getJobTitleGroupId() == null
                ? OrgConstants.POSITION_GROUP_UNCATEGORIZED
                : OaTexts.firstNonBlank(groupFullNames.get(p.getJobTitleGroupId()),
                        OrgConstants.POSITION_GROUP_UNCATEGORIZED);
        return new PositionStatsView(current,
                (int) OrgPositionEmpStatEnum.FULL.count(counts),
                (int) OrgPositionEmpStatEnum.ONLEAVE.count(counts),
                (int) OrgPositionEmpStatEnum.DEPARTING.count(counts),
                (int) OrgPositionEmpStatEnum.INTENT.count(counts),
                (int) OrgPositionEmpStatEnum.SUB.count(counts),
                List.of(),
                OaTexts.text(departmentNames.get(p.getDepartmentId())), groupName);
    }

    /** 岗位 id → (work_status → 人数); 一次全量分组, 禁逐行 N+1 */
    private Map<Long, Map<Integer, Long>> statusCountsByPosition() {
        Map<Long, Map<Integer, Long>> out = new LinkedHashMap<>();
        for (OrgHeadcountQuery.PositionStatusRow row : headcountQuery.positionStatusCounts()) {
            out.computeIfAbsent(row.positionId(), key -> new LinkedHashMap<>())
                    .merge(row.workStatus(), row.cnt(), Long::sum);
        }
        return out;
    }

    /** 岗位 id → 对应角色名 (刀2 联动回显; 一次全量反查, 禁逐行 N+1) */
    private Map<Long, String> postRoleNamesByPosition() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (OrgPostRoleRefMapper.PostRoleNameRow row : postRoleRefMapper.mappedRoleNames()) {
            out.putIfAbsent(row.postId(), row.roleName());
        }
        return out;
    }
}
