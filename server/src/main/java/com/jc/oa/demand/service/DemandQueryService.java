package com.jc.oa.demand.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.DemandErrorCode;
import com.jc.oa.demand.dto.DemandDetailView;
import com.jc.oa.demand.dto.DemandView;
import com.jc.oa.demand.entity.DemandCommentEntity;
import com.jc.oa.demand.entity.DemandLogEntity;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.mapper.DemandCommentMapper;
import com.jc.oa.demand.mapper.DemandDictRefMapper;
import com.jc.oa.demand.mapper.DemandLogMapper;
import com.jc.oa.demand.mapper.DemandMainMapper;
import com.jc.oa.demand.mapping.DemandMapping;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求管理读服务: 列表 (mine=提交人 / assigned=受理人 / all=全部) + 详情 (含流水/留言) + 交叉分面。
 *
 * <p>读侧裁行全部在本类做 (读键 scope=serverFiltered, 收窄链不再裁行): mine/assigned 是
 * 当前会话人的身份谓词面, 不收人参数; all 必须先过管理点 {@link DemandConstants#MANAGE_POINT}
 * (默认只授 admin), 否则 DEMAND-1011 —— 读键只管「键发不发」, 谁看全部是功能点的事
 * (照任务中心「全部任务」先例)。详情只认提交人/受理人/admin, 无关人按「不可见 = 不存在」
 * 折 COMMON-0002, 不泄露单是否存在。</p>
 *
 * <p>逾期未验收与时间文案只走 {@link DemandMapping}, 本类不拿 finished_at 比时间。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class DemandQueryService {

    private final DemandMainMapper mainMapper;
    private final DemandLogMapper logMapper;
    private final DemandCommentMapper commentMapper;
    private final DemandDictRefMapper dictRefMapper;
    private final PointGate points;
    private final DemandFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    private record QueryContext(Long submitterId, Long handlerId, String cat) {
    }

    /** 列表分页 (向后兼容重载): 视图 × 状态 × 分类 × 关键字 */
    public PageView<DemandView> page(String tab, Integer status, String category, String keyword,
            long page, long size) {
        return page(tab, status, category, keyword, null, null, null, page, size);
    }

    /** 列表分页: 视图 × 状态 × 分类 × 关键字 × 表头列筛选 × 单列三态排序 */
    public PageView<DemandView> page(String tab, Integer status, String category, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        QueryContext ctx = resolveContext(tab, category);
        TableFilterRegistry registry = filterRegistry.registry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                DemandConstants.READ_KEY, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = DemandSqlSupport.buildBasePredicates(
                ctx.submitterId(), ctx.handlerId(), status, ctx.cat(), keyword, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, "d.id", DemandSqlSupport.FROM_SQL,
                basePredicates, baseParams, DemandSqlSupport.DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                DemandMapping.rows(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), mainMapper.selectBatchIds(idPage.rows()),
                        DemandMainEntity::getId), OaTime.now()));
    }

    /** 需求列表列交叉分面懒加载聚合 (跳过目标列自身条件, 共享可见范围与字段 ACL)。 */
    public TableFacetResult facets(String tab, Integer status, String category, String keyword,
            String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        QueryContext ctx = resolveContext(tab, category);
        TableFilterRegistry registry = filterRegistry.registry();
        tableFilterGate.validateFacetCol(DemandConstants.READ_KEY, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                DemandConstants.READ_KEY, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = DemandSqlSupport.buildBasePredicates(
                ctx.submitterId(), ctx.handlerId(), status, ctx.cat(), keyword, baseParams);
        return tableFilterGate.queryFacets(
                DemandConstants.READ_KEY, registry, parsed, facetCol, facetKw, limit,
                DemandSqlSupport.FROM_SQL, basePredicates, baseParams);
    }

    private QueryContext resolveContext(String tab, String category) {
        LoginPrincipal actor = ActorUtils.require();
        String view = viewOf(tab);
        if (DemandConstants.TAB_ALL.equals(view) && !points.holds(DemandConstants.MANAGE_POINT)) throw DemandErrorCode.MANAGE_DENIED.of();
        Long submitterId = DemandConstants.TAB_MINE.equals(view) ? actor.userId() : null;
        Long handlerId = DemandConstants.TAB_ASSIGNED.equals(view) ? actor.userId() : null;
        return new QueryContext(submitterId, handlerId, categoryOf(category));
    }

    /** 详情: 提交人/受理人/admin 可读; 流水与留言按 id 正序随行下发 */
    public DemandDetailView detail(Long id) {
        LoginPrincipal actor = ActorUtils.require();
        DemandMainEntity entity = CommonErrorCode.NOT_FOUND.require(
                id == null ? null : mainMapper.selectById(id));
        if (!visible(entity, actor)) throw CommonErrorCode.NOT_FOUND.of();
        return detailOf(entity);
    }

    /** 按单号查详情 (AI 跟踪消费): 同当事人/管理点闸; 不存在或不可见统一空 */
    public Optional<DemandDetailView> detailByCode(String code) {
        LoginPrincipal actor = ActorUtils.require();
        String key = OaTexts.trim(code);
        DemandMainEntity entity = key.isEmpty() ? null : mainMapper.selectOne(
                Wrappers.<DemandMainEntity>lambdaQuery()
                        .eq(DemandMainEntity::getCode, key).last("limit 1"));
        if (entity == null || !visible(entity, actor)) {
            return Optional.empty();
        }
        return Optional.of(detailOf(entity));
    }

    private DemandDetailView detailOf(DemandMainEntity entity) {
        List<DemandLogEntity> logs = logMapper.selectList(Wrappers.<DemandLogEntity>lambdaQuery()
                .eq(DemandLogEntity::getDemandId, entity.getId())
                .orderByAsc(DemandLogEntity::getId));
        List<DemandCommentEntity> comments = commentMapper.selectList(
                Wrappers.<DemandCommentEntity>lambdaQuery()
                        .eq(DemandCommentEntity::getDemandId, entity.getId())
                        .orderByAsc(DemandCommentEntity::getId));
        return DemandMapping.detail(entity, logs, comments, OaTime.now());
    }

    /** 当事人或管理点旁路判据 */
    private boolean visible(DemandMainEntity entity, LoginPrincipal actor) {
        return participant(entity, actor) || points.holds(DemandConstants.MANAGE_POINT);
    }

    /** 当事人判据 (提交人或受理人; admin 由管理点旁路, 不在本方法) */
    private static boolean participant(DemandMainEntity e, LoginPrincipal actor) {
        return actor.userId().equals(e.getSubmitterUserId())
                || actor.userId().equals(e.getHandlerUserId());
    }

    /** 分类筛选值域闸: 空 = 不筛; 不在 demandCat 启用集 = DEMAND-1008 (字典停用项不收) */
    private String categoryOf(String category) {
        String cat = OaTexts.blankToNull(OaTexts.trim(category));
        if (cat != null && !dictRefMapper.values(DemandConstants.DICT_CAT).contains(cat)) throw DemandErrorCode.CATEGORY_BAD.of();
        return cat;
    }

    /** 视图码归依: 省略 = 我提交的; 不认识的值 COMMON-0001 (不静默回落到某个视图) */
    private static String viewOf(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null) {
            return DemandConstants.TAB_MINE;
        }
        if (DemandConstants.TAB_MINE.equals(value) || DemandConstants.TAB_ASSIGNED.equals(value)
                || DemandConstants.TAB_ALL.equals(value)) {
            return value;
        }
        throw CommonErrorCode.VALIDATION_FAILED.of();
    }
}