package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.CsvUtils;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollArchiveGridReadResult.GridCell;
import com.jc.oa.hros.payroll.dto.PayrollArchiveGridReadResult.GridColumn;
import com.jc.oa.hros.payroll.dto.PayrollArchiveGridReadResult.GridRow;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollTemplateItemSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪资档案基准值表格读服务 (2026-11-27 基准表格刀; 方案 §2.1、§2.6、D2、D4、D9、D41):
 * 行 = 配置绑定考勤组的在册成员 ∩ 操作人数据范围 (V291 合组刀); 列 = 配置模板 item_ids 序里启用「固定值 + 基准值」项目;
 * 格取值与月度单同口径 —— 取「生效日 ≤ 月 1 号最新一版, 无则最早一版」, 版本里无该项回退项目统一金额
 * (unified 标记); csvText = 全量行导出 (不受分页)。只读投影, 不写不闸。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollArchiveGridQueryService {

    /** 表格读口装配 (rows = 当页行, columns = 动态列, monthLocked = 所选月本组任一单已锁定, csvText = 全量) */
    public record GridPage(PageView<GridRow> rows, List<GridColumn> columns, Boolean monthLocked,
            String csvText) {
    }

    private final PayrollQueryService queryService;
    private final PayrollArchiveGridValidator gridValidator;
    private final PayrollArchiveMapper archiveMapper;
    private final PayrollItemMapper itemMapper;
    private final PayrollTemplateMapper templateMapper;
    private final PayrollMonthlyMapper monthlyMapper;
    private final OrgDataScopeService dataScope;
    private final PayrollZoneValidator zoneValidator;

    /** 基准值表格 (groupId 必填 SAL-1020; year/month 值域走 validator SAL-1126; keyword 姓名模糊 /
     * departmentId 直接所属部门等值, 空 = 不过滤, 后者同时给取交集; 分页照档案台账口径) */
    public GridPage gridPage(Long groupId, Integer year, Integer month, String keyword,
            Long departmentId, long page, long size) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(groupId));
        zoneValidator.assertAttendanceGroupInCurrentZone(group.getAttGroupId());
        YearMonth ym = gridValidator.requirePeriod(year, month);
        List<PayrollItemEntity> items = gridItems(group.getTemplateId());
        List<GridRow> rows = gridRows(group, ym, items, keyword, departmentId);
        return new GridPage(paginate(rows, page, size), columnsOf(items), monthLocked(group, ym),
                csvText(items, rows));
    }

    /** 组模板列展开: item_ids 数组序, 只留启用 + 固定值 + 基准值 (模板查无 = 空列) */
    private List<PayrollItemEntity> gridItems(Long templateId) {
        return PayrollTemplateItemSupport.enabledItems(templateId, templateMapper, itemMapper,
                PayrollArchiveGridQueryService::isBaseValueItem);
    }

    /** 行装配: 绑定考勤组成员 id 序 ∩ 在册 (work_status≠4) ∩ 数据范围 (受限空集 = 空表) ∩ 姓名/部门筛选 */
    private List<GridRow> gridRows(PayrollGroupEntity group, YearMonth ym, List<PayrollItemEntity> items,
            String keyword, Long departmentId) {
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        String name = OaTexts.trim(keyword);
        Map<Long, PayrollEmployeeRefMapper.EmployeeRow> employees = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(PayrollEmployeeRefMapper.EmployeeRow::employeeId,
                        e -> e, (a, b) -> a));
        List<Long> memberIds = queryService.memberIdsOfAttGroup(group.getAttGroupId()).stream()
                .filter(id -> activeAndVisible(employees.get(id), visible))
                .filter(id -> nameMatches(employees.get(id), name))
                .filter(id -> departmentMatches(employees.get(id), departmentId))
                .toList();
        Map<Long, List<PayrollArchiveEntity>> versions = versionsOf(memberIds);
        List<GridRow> rows = new ArrayList<>();
        for (Long memberId : memberIds) {
            PayrollArchiveEntity version = pickVersion(
                    versions.getOrDefault(memberId, List.of()), ym.atDay(1));
            rows.add(new GridRow(memberId,
                    OaTexts.text(employees.get(memberId).empName()), cellsOf(items, version)));
        }
        return rows;
    }

    /** 版本一次批查 (员工 id 集; enableDate/id 升序, 每人末位即「≤月 1 号最新」候选) */
    private Map<Long, List<PayrollArchiveEntity>> versionsOf(List<Long> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        return archiveMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                        .in(PayrollArchiveEntity::getEmployeeId, employeeIds)
                        .orderByAsc(PayrollArchiveEntity::getEnableDate)
                        .orderByAsc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollArchiveEntity::getEmployeeId,
                        LinkedHashMap::new, Collectors.toList()));
    }

    /** 取版本: 生效日 ≤ 月 1 号最新; 无则最早一版 (未来生效, 与月度单取数同口径) */
    static PayrollArchiveEntity pickVersion(List<PayrollArchiveEntity> versions, LocalDate monthStart) {
        PayrollArchiveEntity picked = null;
        for (PayrollArchiveEntity version : versions) {
            if (!version.getEnableDate().isAfter(monthStart)) {
                picked = version;
            }
        }
        return picked != null ? picked : (versions.isEmpty() ? null : versions.get(0));
    }

    /** 逐列格: 版本有 → 个人值; 否 → 项目统一金额 (unified=true); 都没有 → 空 */
    static List<GridCell> cellsOf(List<PayrollItemEntity> items, PayrollArchiveEntity version) {
        Map<Long, BigDecimal> personal = new LinkedHashMap<>();
        if (version != null) {
            for (PayrollCalcSupport.ArchiveItem item : PayrollCalcSupport.readArchiveItems(version.getItemValues())) {
                personal.put(item.itemId(), item.amount());
            }
        }
        List<GridCell> cells = new ArrayList<>();
        for (PayrollItemEntity item : items) {
            BigDecimal amount = personal.get(item.getId());
            if (amount != null) {
                cells.add(new GridCell(item.getId(), amount, false));
            } else if (item.getDefaultAmount() != null) {
                cells.add(new GridCell(item.getId(), item.getDefaultAmount(), true));
            } else {
                cells.add(new GridCell(item.getId(), null, false));
            }
        }
        return cells;
    }

    /** 月单锁定标志: 本组 × 年月任一单据已确认锁定 (D35 只给提示不拦保存) */
    Boolean monthLocked(PayrollGroupEntity group, YearMonth ym) {
        long locked = monthlyMapper.selectCount(PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                .eq(PayrollMonthlyEntity::getGroupId, group.getId())
                .eq(PayrollMonthlyEntity::getStatYear, ym.getYear())
                .eq(PayrollMonthlyEntity::getStatMonth, ym.getMonthValue())
                .eq(PayrollMonthlyEntity::getStatus, PayrollMonthlyStatusEnum.LOCKED.code()),
                PayrollMonthlyEntity::getZone));
        return locked > 0;
    }

    /** 全量行 CSV (员工ID + 员工名 + 各基准列; 空金额出空串, 带 BOM 照月度单导出) */
    static String csvText(List<PayrollItemEntity> items, List<GridRow> rows) {
        List<String> header = new ArrayList<>();
        header.add(PayrollConstants.CSV_EMPLOYEE_ID_HEADER);
        header.add(PayrollConstants.CSV_EMPLOYEE_HEADER);
        for (PayrollItemEntity item : items) {
            header.add(OaTexts.text(item.getName()));
        }
        List<List<String>> lines = new ArrayList<>();
        for (GridRow row : rows) {
            List<String> line = new ArrayList<>();
            line.add(String.valueOf(row.employeeId()));
            line.add(OaTexts.text(row.employeeName()));
            for (GridCell cell : row.cells()) {
                line.add(cell.amount() == null ? OaConstants.EMPTY : cell.amount().toPlainString());
            }
            lines.add(line);
        }
        return CsvUtils.renderCsv(header, lines);
    }

    /** 列视图 (DTO 形状) */
    static List<GridColumn> columnsOf(List<PayrollItemEntity> items) {
        return items.stream().map(i -> new GridColumn(i.getId(), OaTexts.text(i.getName()))).toList();
    }

    /** 内存分页 (演示量级全量算行后切页, 同 PayrollArchiveQueryService.paginate 口径) */
    private static PageView<GridRow> paginate(List<GridRow> rows, long page, long size) {
        long pageClamped = PageSupport.clampPage(page);
        long sizeClamped = PageSupport.clampSize(size);
        int from = (int) Math.min((pageClamped - 1) * sizeClamped, rows.size());
        int to = (int) Math.min(from + sizeClamped, rows.size());
        return PageView.of(rows.size(), pageClamped, sizeClamped, rows.subList(from, to));
    }

    /** 在册 (work_status≠4) 且数据范围可见 (员工档案查无 = 不可见) */
    private static boolean activeAndVisible(PayrollEmployeeRefMapper.EmployeeRow employee, Set<Long> visible) {
        return employee != null && employee.workStatus() != PayrollConstants.EMPLOYEE_STATUS_LEFT
                && (visible == null || visible.contains(employee.employeeId()));
    }

    /** 姓名筛选: 关键词去首尾空白后空 = 不过滤; 否则员工姓名包含即命中 (花名册同口径) */
    private static boolean nameMatches(PayrollEmployeeRefMapper.EmployeeRow employee, String keyword) {
        return !OaTexts.hasText(keyword) || OaTexts.text(employee.empName()).contains(keyword);
    }

    /** 部门筛选: null = 不过滤; 只认员工直接所属部门 (下级部门不展开) */
    private static boolean departmentMatches(PayrollEmployeeRefMapper.EmployeeRow employee,
            Long departmentId) {
        return departmentId == null || departmentId.equals(employee.departmentId());
    }

    /** 固定值 + 基准值 (fixedValueMode 空归基准值: 迁移前存量行口径) */
    static boolean isBaseValueItem(PayrollItemEntity item) {
        PayrollItemFixedModeEnum mode = PayrollItemFixedModeEnum.ofCode(item.getFixedValueMode());
        return item.getValueKind() != null
                && item.getValueKind().intValue() == PayrollItemValueKindEnum.FIXED_VALUE.code()
                && (mode == null || mode == PayrollItemFixedModeEnum.BASE);
    }
}
