package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyColumnView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyDetailView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyRowView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyStatsView;
import com.jc.oa.hros.payroll.dto.PayrollSelfMonthlyView;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttMonthlyRow;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyKeywordSupport;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/** 月度计薪单读服务: 分页列表 + 单人详情逐列明细; 零 Map 出参 record 壳; 人名/组名批查, 考勤状态只读反查。 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollMonthlyQueryService {

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollArchiveMapper archiveMapper;
    private final PayrollItemMapper itemMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollSlipRowMapper slipRowMapper;
    private final PayrollQueryService queryService;
    private final OrgDataScopeService dataScope;
    private final PayrollZoneValidator zoneValidator;

    /** 计薪单分页: groupId/year/month/status 等值过滤 (非法折未筛选) + keyword 员工姓名模糊; id 倒序 */
    public PageView<PayrollMonthlyRowView> monthliesPage(String rawGroupId, String rawYear,
            String rawMonth, String rawStatus, String rawKeyword, long page, long size) {
        Long groupId = OrgIdUtils.parseOrNull(rawGroupId);
        Integer year = intValue(rawYear);
        Integer month = intValue(rawMonth);
        Integer status = statusFilter(rawStatus);
        Page<PayrollMonthlyEntity> paging = PageSupport.of(page, size);
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        Set<Long> keywordIds = PayrollMonthlyKeywordSupport.matchedEmployeeIdsOrNull(queryService.allEmployeeRows(), rawKeyword);
        if (keywordIds != null && keywordIds.isEmpty()) return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        Page<PayrollMonthlyEntity> result = monthlyMapper.selectPage(paging,
                PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(groupId != null, PayrollMonthlyEntity::getGroupId, groupId)
                        .eq(year != null, PayrollMonthlyEntity::getStatYear, year)
                        .eq(month != null, PayrollMonthlyEntity::getStatMonth, month)
                        .eq(status != null, PayrollMonthlyEntity::getStatus, status)
                        .in(visible != null, PayrollMonthlyEntity::getEmployeeId, visible)
                        .in(keywordIds != null, PayrollMonthlyEntity::getEmployeeId, keywordIds)
                        .orderByDesc(PayrollMonthlyEntity::getId), PayrollMonthlyEntity::getZone));
        Map<Long, String> employeeNames = employeeNames();
        Map<Long, String> groupNames = groupNames();
        Map<Long, Boolean> attFlags = attUnconfirmedFlags(result.getRecords());
        List<PayrollMonthlyRowView> rows = result.getRecords().stream()
                .map(m -> PayrollMapping.monthlyRow(m, employeeNames.get(m.getEmployeeId()),
                        groupNames.get(m.getGroupId()), attFlags.get(m.getId()))).toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /** 有单期间集合: 组×年×月去重, 年/月/组升序 (空组最后, 对齐 PG ASC); 数据范围同 monthliesPage */
    public List<PayrollMonthlyPeriodView> periodOptions() {
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        List<PayrollMonthlyEntity> rows = monthlyMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                .select(PayrollMonthlyEntity::getGroupId, PayrollMonthlyEntity::getEmployeeId,
                        PayrollMonthlyEntity::getStatYear, PayrollMonthlyEntity::getStatMonth)
                .in(visible != null, PayrollMonthlyEntity::getEmployeeId, visible), PayrollMonthlyEntity::getZone));
        Set<PayrollMonthlyPeriodView> periods = new LinkedHashSet<>();
        for (PayrollMonthlyEntity row : rows) {
            periods.add(new PayrollMonthlyPeriodView(row.getGroupId(), row.getStatYear(), row.getStatMonth()));
        }
        return periods.stream().sorted(Comparator.comparing(PayrollMonthlyPeriodView::year)
                .thenComparing(PayrollMonthlyPeriodView::month).thenComparing(PayrollMonthlyPeriodView::groupId,
                        Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    /** 单人计薪单详情 (逐列金额明细; 查无/非数字 SAL-1044) */
    public PayrollMonthlyDetailView monthlyDetail(Long id) {
        PayrollMonthlyEntity monthly = PayrollErrorCode.MONTHLY_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(monthlyMapper, PayrollMonthlyEntity::getId, PayrollMonthlyEntity::getZone, id));
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !visible.contains(monthly.getEmployeeId())) {
            throw PayrollErrorCode.MONTHLY_NOT_FOUND.of();
        }
        Set<Long> lockedBaseItemIds = PayrollMapping.lockedBaseItemIds(queryService.allItems());
        List<PayrollMonthlyColumnView> columns = PayrollCalcSupport.readColumns(monthly.getItemValues()).stream()
                .map(c -> PayrollMapping.monthlyColumn(c, lockedBaseItemIds)).toList();
        return PayrollMapping.monthlyDetail(monthly, employeeNames().get(monthly.getEmployeeId()),
                groupName(monthly.getGroupId()), columns,
                attUnconfirmedFlags(List.of(monthly)).getOrDefault(monthly.getId(), false));
    }

    /** 实体门面 (写侧批操作共用; 可空语义方法, 红线 10) */
    public PayrollMonthlyEntity findMonthlyOrNull(Long id) {
        return PayrollZoneSqlSupport.selectById(monthlyMapper, PayrollMonthlyEntity::getId, PayrollMonthlyEntity::getZone, id);
    }

    /** 组×年月整批未删计薪单 (批操作单源; id 升序 = 生成时序) */
    public List<PayrollMonthlyEntity> batchRows(Long groupId, int statYear, int statMonth) {
        return monthlyMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                .eq(PayrollMonthlyEntity::getGroupId, groupId)
                .eq(PayrollMonthlyEntity::getStatYear, statYear)
                .eq(PayrollMonthlyEntity::getStatMonth, statMonth)
                .orderByAsc(PayrollMonthlyEntity::getId), PayrollMonthlyEntity::getZone));
    }

    /** 组×年月整批未删计薪单, 限封账名单快照内 (D29; 快照查无/配置未绑考勤组 = 空表; id 升序) */
    public List<PayrollMonthlyEntity> snapshotBatchRows(Long groupId, Long attGroupId, int statYear, int statMonth) {
        Set<Long> snapshot = attGroupId == null ? Set.of()
                : new LinkedHashSet<>(attendanceRefMapper.snapshotEmployees(attGroupId, statYear, statMonth));
        return batchRows(groupId, statYear, statMonth).stream().filter(row -> snapshot.contains(row.getEmployeeId())).toList();
    }

    /** 门户自助「我的工资条」列表 (V121): 只出已确认锁定单; 员工 id 由调用方经会话反查传入 (selfEmployeeId)。 */
    public List<PayrollSelfMonthlyView> selfMonthlies(Long employeeId) {
        List<PayrollMonthlyEntity> rows = monthlyMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(PayrollMonthlyEntity::getEmployeeId, employeeId)
                        .eq(PayrollMonthlyEntity::getStatus, PayrollMonthlyStatusEnum.LOCKED.code())
                        .orderByDesc(PayrollMonthlyEntity::getStatYear)
                        .orderByDesc(PayrollMonthlyEntity::getStatMonth)
                        .orderByDesc(PayrollMonthlyEntity::getId), PayrollMonthlyEntity::getZone));
        List<List<Column>> snapshots = rows.stream().map(m -> PayrollCalcSupport.readColumns(m.getItemValues())).toList();
        Map<Long, Integer> categories = itemCategories(snapshots);
        return IntStream.range(0, rows.size()).mapToObj(i -> PayrollMapping.selfMonthly(rows.get(i),
                snapshots.get(i).stream()
                        .map(c -> PayrollMapping.selfMonthlyColumn(c, categories.get(c.itemId())))
                        .toList())).toList();
    }

    // ==== 私有拼列 ====

    /** 项目 id → 类别现值 (分组展示列需求; 本域项目表批查, 已删项目不入 Map 折 null, 同维表拼列口径) */
    private Map<Long, Integer> itemCategories(List<List<Column>> snapshots) {
        List<Long> ids = snapshots.stream().flatMap(List::stream).map(Column::itemId).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return PayrollZoneSqlSupport.selectByIds(itemMapper, PayrollItemEntity::getId, PayrollItemEntity::getZone, ids)
                .stream().collect(Collectors.toMap(PayrollItemEntity::getId, PayrollItemEntity::getCategory, (a, b) -> a));
    }

    /** 逐单考勤现值口径标注: 有该员工当月月报且未确认 = true (按出现的年月去重批取, 演示量级) */
    private Map<Long, Boolean> attUnconfirmedFlags(List<PayrollMonthlyEntity> rows) {
        Map<Long, Boolean> flags = new LinkedHashMap<>();
        Map<PeriodKey, List<PayrollMonthlyEntity>> byPeriod = rows.stream().collect(
                Collectors.groupingBy(r -> new PeriodKey(r.getStatYear(), r.getStatMonth())));
        for (Map.Entry<PeriodKey, List<PayrollMonthlyEntity>> entry : byPeriod.entrySet()) {
            Map<Long, AttMonthlyRow> attByEmployee = attendanceRefMapper.monthlyRows(entry.getKey().year(), entry.getKey().month()).stream()
                    .collect(Collectors.toMap(AttMonthlyRow::employeeId, a -> a, (a, b) -> a));
            for (PayrollMonthlyEntity row : entry.getValue()) {
                AttMonthlyRow att = attByEmployee.get(row.getEmployeeId());
                flags.put(row.getId(), att != null && att.confirmStatus() == 0);
            }
        }
        return flags;
    }

    private Map<Long, String> employeeNames() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                PayrollEmployeeRefMapper.EmployeeRow::employeeId, PayrollEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }

    /** 配置 id → 绑定考勤组名 (V291 合组刀; 缺失不入 Map, 行视图折空串) */
    private Map<Long, String> groupNames() {
        return queryService.allGroupNameRows().stream().collect(Collectors.toMap(
                PayrollQueryService.GroupNameRow::groupId, PayrollQueryService.GroupNameRow::name, (a, b) -> a));
    }

    private String groupName(Long groupId) {
        return queryService.attGroupNameOf(groupId);
    }

    /** 年/月号数字解析 (非法折未筛选; 同域 OrgIdUtils「未筛选」口径的数值版) */
    private static Integer intValue(String raw) {
        Long parsed = OrgIdUtils.parseOrNull(raw);
        return parsed == null ? null : Math.toIntExact(parsed);
    }

    /** 状态筛选解析 (非本域值域码 = 未筛选, 同「筛选值非法」口径) */
    private static Integer statusFilter(String raw) {
        Integer code = intValue(raw);
        return code == null || PayrollMonthlyStatusEnum.ofCode(code) == null ? null : code;
    }

    /** 年月复合键 (考勤标注批取分组用, 嵌套 record 豁免目录闸) */
    private record PeriodKey(Integer year, Integer month) {}

    /** 月表统计头 (组×月: 在职组员/新入职/转正/离职计数 + 调薪人次 + 考勤未确认警示; 缺年月按月计数折 0) */
    public PayrollMonthlyStatsView monthStatistics(Long groupId, Integer year, Integer month) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(groupId));
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        Predicate<Long> inScope = id -> visible == null || visible.contains(id);
        List<PayrollEmployeeRefMapper.EmployeeRow> members = activeMemberRows(group).stream()
                .filter(e -> inScope.test(e.employeeId())).toList();
        YearMonth ym = year != null && month != null ? YearMonth.of(year, month) : null;
        long newNum = ym == null ? 0 : members.stream().filter(e -> e.hireDate() != null && ym.equals(YearMonth.from(e.hireDate()))).count();
        long formalNum = ym == null ? 0 : members.stream().filter(e -> e.formalDate() != null && ym.equals(YearMonth.from(e.formalDate()))).count();
        long leavedNum = queryService.allEmployeeRows().stream()
                .filter(e -> e.workStatus() == PayrollConstants.EMPLOYEE_STATUS_LEFT
                        && inScope.test(e.employeeId()) && zoneValidator.employeeVisibleInCurrentZone(e.employeeId())).count();
        long changeNum = changeCountThisMonth(members, ym);
        long attUnconfirmed = ym == null ? 0 : attUnconfirmedFlags(batchRows(group.getId(), year, month).stream()
                        .filter(r -> inScope.test(r.getEmployeeId())).toList())
                .values().stream().filter(Boolean::booleanValue).count();
        boolean slipSent = ym != null && !slipRowMapper.sentEmployeeIds(group.getId(), year, month,
                PayrollSlipBatchStatusEnum.SENT.code(),
                PayrollZoneSqlSupport.filterZone(), PayrollZoneSqlSupport.filterBaseId()).isEmpty();
        return new PayrollMonthlyStatsView(members.size(), newNum, formalNum, leavedNum, changeNum, templateName(group.getTemplateId()),
                slipSent, List.of(new PayrollMonthlyStatsView.StatsHint(PayrollConstants.ATT_UNCONFIRMED_TEXT, attUnconfirmed)));
    }

    /** 本月调薪人次 (可见组员的调薪档案 enable_date 落在本月; 空成员集/缺年月折 0, 空 in 不发查询) */
    private long changeCountThisMonth(List<PayrollEmployeeRefMapper.EmployeeRow> members, YearMonth ym) {
        if (ym == null || CollectionUtils.isEmpty(members)) {
            return 0;
        }
        return archiveMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                        .in(PayrollArchiveEntity::getEmployeeId,
                                members.stream().map(PayrollEmployeeRefMapper.EmployeeRow::employeeId).toList())
                        .orderByDesc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone)).stream()
                .filter(v -> v.getEnableDate() != null && ym.equals(YearMonth.from(v.getEnableDate())))
                .count();
    }

    /** 绑定考勤组在职成员行 (统计头计数口径; work_status≠4) */
    private List<PayrollEmployeeRefMapper.EmployeeRow> activeMemberRows(PayrollGroupEntity group) {
        Set<Long> memberIds = Set.copyOf(queryService.memberIdsOfAttGroup(group.getAttGroupId()));
        return queryService.allEmployeeRows().stream()
                .filter(e -> memberIds.contains(e.employeeId()) && e.workStatus() != PayrollConstants.EMPLOYEE_STATUS_LEFT
                        && zoneValidator.employeeVisibleInCurrentZone(e.employeeId()))
                .toList();
    }

    /** 模板名单行 (统计头; 查无折空串) */
    private String templateName(Long templateId) {
        if (templateId == null) {
            return OaConstants.EMPTY;
        }
        PayrollTemplateEntity template = queryService.findTemplateOrNull(templateId);
        return template == null ? OaConstants.EMPTY : OaTexts.text(template.getName());
    }

    /** 组模板启用项目展开 (导出列序; 同生成口径) */
    private List<PayrollItemEntity> enabledTemplateItems(PayrollGroupEntity group) {
        List<String> itemIds = templateItemIds(group);
        return queryService.allItems().stream().filter(i -> Boolean.TRUE.equals(i.getEnabled()))
                .filter(i -> itemIds.contains(String.valueOf(i.getId()))).toList();
    }

    /** 组挂模板列定义快照 (JSONB 字符串数组; 模板查无折空) */
    private List<String> templateItemIds(PayrollGroupEntity group) {
        PayrollTemplateEntity template = group.getTemplateId() == null ? null : queryService.findTemplateOrNull(group.getTemplateId());
        return template == null ? List.of() : OaJsonb.readStrList(template.getItemIds());
    }
}
