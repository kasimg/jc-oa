package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.ReportErrorCode;
import com.jc.oa.report.dto.WorkReportAccessView;
import com.jc.oa.report.dto.WorkReportContextView;
import com.jc.oa.report.dto.WorkReportRowView;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.entity.WorkReportReceiverCfgEntity;
import com.jc.oa.report.factory.ReportFactory;
import com.jc.oa.report.mapper.ReportSysConfigRefMapper;
import com.jc.oa.report.mapper.ReportUserRefMapper;
import com.jc.oa.report.mapper.WorkReportMapper;
import com.jc.oa.report.mapper.WorkReportReceiverCfgMapper;
import com.jc.oa.report.mapping.ReportMapping;
import com.jc.oa.report.service.support.ReportPeriodSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作汇报读服务: 五视图一个端点 (tab=mine|received|today|dept|all; 旧 stats 已下线)。
 * 部门/全员分页与交叉分面委托 {@link WorkReportPagedQueryService}。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class WorkReportQueryService {

    private final WorkReportMapper workReportMapper;
    private final WorkReportReceiverCfgMapper cfgMapper;
    private final ReportSysConfigRefMapper sysConfigRefMapper;
    private final ReportUserRefMapper userRefMapper;
    private final ReportComposeWindowQuery composeWindowQuery;
    private final WorkReportAdminValidator adminValidator;
    private final RoleViewSource roles;
    private final WorkReportPagedQueryService pagedQueryService;

    /** 一屏数据 (行集 + 填报上下文 + 当前会话能力旗标; 仅 tab=today 有 context) */
    public record WorkReportPage(Object rows, WorkReportContextView context,
            WorkReportAccessView access) {
    }

    /** 当前会话能力旗标 (随任意读响应下发, 前端据此显隐全员/部门签与管理入口) */
    public WorkReportAccessView access() {
        ActorUtils.require();
        RoleView view = roles.current();
        boolean canViewAll = adminValidator.viewAllAllowed();
        boolean canViewDept = adminValidator.viewDeptAllowed();
        boolean deptAll = PermissionConstants.ADMIN.equals(view.base());
        List<String> deptIds = canViewDept && !deptAll ? view.reportDeptIds() : List.of();
        return new WorkReportAccessView(canViewAll, canViewDept,
                adminValidator.whitelistManageAllowed(), deptAll, deptIds);
    }

    /** 视图路由 (向后兼容 7 参重载)。 */
    public WorkReportPage page(String tab, String startDate, String endDate, String keyword,
            String departmentId, long page, long size) {
        return page(tab, startDate, endDate, keyword, departmentId, null, null, null, page, size);
    }

    /** 视图路由 (缺省 = mine; dept/all 支持表头筛选/排序与分页)。 */
    public WorkReportPage page(String tab, String startDate, String endDate, String keyword,
            String departmentId, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        String view = viewOf(tab);
        WorkReportAccessView access = access();
        if (ReportConstants.TAB_RECEIVED.equals(view)) {
            return new WorkReportPage(received(), null, access);
        }
        if (ReportConstants.TAB_TODAY.equals(view)) {
            WorkReportPage today = today();
            return new WorkReportPage(today.rows(), today.context(), access);
        }
        if (ReportConstants.TAB_DEPT.equals(view) || ReportConstants.TAB_ALL.equals(view)) {
            return new WorkReportPage(pagedQueryService.page(view, access,
                    startDate, endDate, keyword, departmentId, colFilters, sortKey, sortDir,
                    page, size), null, access);
        }
        return new WorkReportPage(mine(), null, access);
    }

    /** 部门/全员汇报交叉分面懒加载聚合 (跳过目标列自身条件, 共享部门子树与字段 ACL)。 */
    public TableFacetResult facets(String tab, String startDate, String endDate, String keyword,
            String departmentId, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        String view = viewOf(tab);
        WorkReportAccessView access = access();
        return pagedQueryService.facets(view, access, startDate, endDate, keyword, departmentId,
                colFilters, sortKey, sortDir, facetCol, facetKw, limit);
    }

    /** 人档反查 (汇报对象校验与姓名快照同源; 缺行 = 已删账号) */
    public List<ReportUserRefMapper.PersonRow> people(List<Long> ids) {
        return ids.isEmpty() ? List.of() : userRefMapper.people(ReportFactory.csv(ids));
    }

    /** 周期起点单源 (sys_config → LocalTime; 缺行回落默认, 形状非法炸 REPORT-1009) */
    public LocalTime periodStart() {
        return ReportPeriodSupport.startTime(
                sysConfigRefMapper.valueByKey(ReportConstants.PERIOD_START_KEY));
    }

    private List<WorkReportRowView> mine() {
        long userId = ActorUtils.require().userId();
        List<WorkReportEntity> rows = workReportMapper.selectList(
                Wrappers.<WorkReportEntity>lambdaQuery()
                        .eq(WorkReportEntity::getReporterUserId, userId)
                        .orderByDesc(WorkReportEntity::getPeriodDate));
        return ReportMapping.rows(limit(rows));
    }

    private List<WorkReportRowView> received() {
        long userId = ActorUtils.require().userId();
        return ReportMapping.rows(workReportMapper.receivedList(userId, ReportConstants.LIST_LIMIT));
    }

    private WorkReportPage today() {
        long userId = ActorUtils.require().userId();
        LocalDateTime now = OaTime.now();
        LocalTime start = periodStart();
        LocalDate period = ReportPeriodSupport.currentPeriodDate(now, start);
        WorkReportEntity current = findMine(userId, period);
        WorkReportReceiverCfgEntity cfg = cfgMapper.selectOne(
                Wrappers.<WorkReportReceiverCfgEntity>lambdaQuery()
                        .eq(WorkReportReceiverCfgEntity::getUserId, userId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        ReportComposeWindowQuery.WindowState window = composeWindowQuery.stateOf(userId, now);
        String cfgJson = cfg == null ? null : cfg.getReceivers();
        List<Long> cfgIds = ReportFactory.receiverUserIds(cfgJson);
        List<ReportUserRefMapper.PersonRow> cfgPeople = people(cfgIds);
        Set<Long> validIds = new HashSet<>();
        for (ReportUserRefMapper.PersonRow row : cfgPeople) {
            validIds.add(row.userId());
        }
        List<Long> keptIds = cfgIds.stream().filter(validIds::contains).toList();
        String keptJson = cfgJson == null ? null : ReportFactory.receiversJson(keptIds, cfgPeople);
        WorkReportContextView context = ReportMapping.context(period, start, current != null,
                keptJson, keptIds.size() != cfgIds.size(), window.dueDateText(),
                window.deadlineText(), window.windowState());
        List<WorkReportRowView> rows = current == null
                ? List.of() : List.of(ReportMapping.row(current));
        return new WorkReportPage(rows, context, null);
    }

    /** 当前周期我的行 (提交覆盖判定复用; 同包写侧同域直调) */
    public WorkReportEntity findMine(long userId, LocalDate period) {
        return workReportMapper.selectOne(Wrappers.<WorkReportEntity>lambdaQuery()
                .eq(WorkReportEntity::getReporterUserId, userId)
                .eq(WorkReportEntity::getPeriodDate, period)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    private List<WorkReportEntity> limit(List<WorkReportEntity> rows) {
        return rows.size() > ReportConstants.LIST_LIMIT
                ? rows.subList(0, ReportConstants.LIST_LIMIT) : rows;
    }

    private static String viewOf(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null) {
            return ReportConstants.TAB_MINE;
        }
        if (ReportConstants.TAB_MINE.equals(value) || ReportConstants.TAB_RECEIVED.equals(value)
                || ReportConstants.TAB_TODAY.equals(value) || ReportConstants.TAB_DEPT.equals(value)
                || ReportConstants.TAB_ALL.equals(value)) {
            return value;
        }
        throw ReportErrorCode.FILTER_BAD.of();
    }
}
