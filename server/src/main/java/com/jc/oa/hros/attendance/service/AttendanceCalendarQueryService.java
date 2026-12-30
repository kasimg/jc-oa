package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointView;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiView;
import com.jc.oa.hros.attendance.dto.AttendanceHolidayListView;
import com.jc.oa.hros.attendance.dto.AttendanceHolidayView;
import com.jc.oa.hros.attendance.dto.AttendanceShiftView;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDayListView;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDayView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaListView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeListView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeView;
import com.jc.oa.hros.attendance.entity.AttendanceCardPointEntity;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupSpecialDayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceHolidayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceCardPointMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceCardWifiMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupSpecialDayMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceHolidayMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveSchemaMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceLeaveMapping;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.service.support.AttendanceQueryPageSupport;
import com.jc.oa.hros.attendance.util.AttendanceSchemaTierParser;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤日历侧读服务 (V144 刀1): 班次分页 / 节假日按年列表 / 打卡地点·WiFi 分页 / 组特殊日期列表。
 * 与 {@link AttendanceQueryService} 同律 (readAcl=["*"] 一期无行级差异, 人话见类注释);
 * 班次列表给组弹窗下拉复用 (size 上限同 OaConstants.PAGE_MAX_SIZE)。
 */
@Transactional(readOnly = true)
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceCalendarQueryService {

    private final AttendanceShiftMapper shiftMapper;
    private final AttendanceHolidayMapper holidayMapper;
    private final AttendanceCardPointMapper pointMapper;
    private final AttendanceCardWifiMapper wifiMapper;
    private final AttendanceGroupSpecialDayMapper specialDayMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceLeaveSchemaMapper leaveSchemaMapper;
    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 班次分页 (兼容无表头筛选参数旧调用)。 */
    public PageView<AttendanceShiftView> shiftPage(String keyword, long page, long size) {
        return shiftPage(keyword, null, null, null, page, size);
    }

    /** 班次分页: 支持表头列筛选与三态排序。 */
    public PageView<AttendanceShiftView> shiftPage(String keyword, String colFilters,
            String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.shifts();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_SHIFTS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.shiftPredicates(keyword, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "s.id",
                AttendanceFilterRegistry.SHIFT_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.SHIFT_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendanceShiftEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), shiftMapper.selectBatchIds(idPage.rows()), AttendanceShiftEntity::getId);
        List<AttendanceShiftView> rows = records.stream()
                .map(AttendanceMapping::shiftView)
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 班次交叉分面聚合。 */
    public TableFacetResult shiftFacets(String keyword, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.shifts();
        tableFilterGate.validateFacetCol(AttendanceConstants.KEY_SHIFTS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_SHIFTS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.shiftPredicates(keyword, baseParams);
        return tableFilterGate.queryFacets(AttendanceConstants.KEY_SHIFTS, registry, parsed,
                facetCol, facetKw, limit, AttendanceFilterRegistry.SHIFT_FROM, basePredicates, baseParams);
    }

    /**
     * 节假日按年列表 (日期升序; 分页不做〔自研定案: 年 ≤ 366 行演示量级〕)。
     * year 非法折当年 (读侧「筛选非法同未筛选」口径, 降级留痕 log.warn)。
     */
    public AttendanceHolidayListView holidayList(String rawYear) {
        int year = resolveYear(rawYear);
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        List<AttendanceHolidayView> rows = holidayMapper.selectList(
                        Wrappers.<AttendanceHolidayEntity>lambdaQuery()
                                .ge(AttendanceHolidayEntity::getHolidayDate, from)
                                .le(AttendanceHolidayEntity::getHolidayDate, to)
                                .orderByAsc(AttendanceHolidayEntity::getHolidayDate))
                .stream().map(AttendanceMapping::holidayView).toList();
        return new AttendanceHolidayListView(year, rows);
    }

    /** 年份读侧解析 (非法折当年 + warn 留痕, 不裸吞) */
    private int resolveYear(String rawYear) {
        String text = OaTexts.trim(OaTexts.text(rawYear));
        if (!OaTexts.hasText(text)) {
            return OaTime.today().getYear();
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            log.warn(AttendanceConstants.LOG_HOLIDAY_YEAR_INVALID, text);
            return OaTime.today().getYear();
        }
    }

    /** 打卡地点分页 (兼容无表头筛选参数旧调用)。 */
    public PageView<AttendanceCardPointView> cardPointPage(String keyword, long page, long size) {
        return cardPointPage(keyword, null, null, null, page, size);
    }

    /** 打卡地点分页: 支持表头列筛选与三态排序。 */
    public PageView<AttendanceCardPointView> cardPointPage(String keyword, String colFilters,
            String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.cardPoints();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_CARD_POINTS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.cardPointPredicates(keyword, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "cp.id",
                AttendanceFilterRegistry.CARD_POINT_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.CARD_POINT_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendanceCardPointEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), pointMapper.selectBatchIds(idPage.rows()), AttendanceCardPointEntity::getId);
        List<AttendanceCardPointView> rows = records.stream()
                .map(AttendanceMapping::cardPointView)
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 打卡地点交叉分面聚合。 */
    public TableFacetResult cardPointFacets(String keyword, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.cardPoints();
        tableFilterGate.validateFacetCol(AttendanceConstants.KEY_CARD_POINTS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_CARD_POINTS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.cardPointPredicates(keyword, baseParams);
        return tableFilterGate.queryFacets(AttendanceConstants.KEY_CARD_POINTS, registry, parsed,
                facetCol, facetKw, limit, AttendanceFilterRegistry.CARD_POINT_FROM, basePredicates, baseParams);
    }

    /** 打卡 WiFi 分页 (兼容无表头筛选参数旧调用)。 */
    public PageView<AttendanceCardWifiView> cardWifiPage(String keyword, long page, long size) {
        return cardWifiPage(keyword, null, null, null, page, size);
    }

    /** 打卡 WiFi 分页: 支持表头列筛选与三态排序。 */
    public PageView<AttendanceCardWifiView> cardWifiPage(String keyword, String colFilters,
            String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.cardWifis();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_CARD_WIFIS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.cardWifiPredicates(keyword, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "cw.id",
                AttendanceFilterRegistry.CARD_WIFI_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.CARD_WIFI_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendanceCardWifiEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), wifiMapper.selectBatchIds(idPage.rows()), AttendanceCardWifiEntity::getId);
        List<AttendanceCardWifiView> rows = records.stream()
                .map(AttendanceMapping::cardWifiView)
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 打卡 WiFi 交叉分面聚合。 */
    public TableFacetResult cardWifiFacets(String keyword, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.cardWifis();
        tableFilterGate.validateFacetCol(AttendanceConstants.KEY_CARD_WIFIS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_CARD_WIFIS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.cardWifiPredicates(keyword, baseParams);
        return tableFilterGate.queryFacets(AttendanceConstants.KEY_CARD_WIFIS, registry, parsed,
                facetCol, facetKw, limit, AttendanceFilterRegistry.CARD_WIFI_FROM, basePredicates, baseParams);
    }

    /** 组级特殊日期列表 (日期升序; 按组分页不做〔自研定案: 单组日期行演示量级〕) */
    public AttendanceSpecialDayListView specialDays(Long groupId) {
        List<AttendanceSpecialDayView> rows = specialDayMapper.selectList(
                        Wrappers.<AttendanceGroupSpecialDayEntity>lambdaQuery()
                                .eq(groupId != null, AttendanceGroupSpecialDayEntity::getGroupId, groupId)
                                .orderByAsc(AttendanceGroupSpecialDayEntity::getSpecialDate))
                .stream().map(AttendanceMapping::specialDayView).toList();
        return new AttendanceSpecialDayListView(groupId, rows);
    }

    /** 假种字典列表 (V146; sortOrder 升序) */
    public AttendanceLeaveTypeListView leaveTypes() {
        List<AttendanceLeaveTypeView> rows = leaveTypeMapper.selectList(
                        Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                                .orderByAsc(AttendanceLeaveTypeEntity::getSortOrder)
                                .orderByAsc(AttendanceLeaveTypeEntity::getCode))
                .stream().map(AttendanceLeaveMapping::leaveTypeView).toList();
        return new AttendanceLeaveTypeListView(rows);
    }

/** 假期方案列表 (V146; priority 升序; 非年假员工/日期/年度天数 + 年假适用范围; 假种词面按现字典) */
    public AttendanceLeaveSchemaListView leaveSchemas() {
        Map<Integer, String> typeTexts = leaveTypeMapper.selectList(
                        Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()).stream()
                .collect(Collectors.toMap(AttendanceLeaveTypeEntity::getCode,
                        AttendanceLeaveTypeEntity::getName, (a, b) -> a));
        Map<Long, String> employeeNames = employeeNamesById();
        List<AttendanceLeaveSchemaView> rows = leaveSchemaMapper.selectList(
                        Wrappers.<AttendanceLeaveSchemaEntity>lambdaQuery()
                                .orderByAsc(AttendanceLeaveSchemaEntity::getPriority)
                                .orderByAsc(AttendanceLeaveSchemaEntity::getId))
                .stream().map(s -> AttendanceLeaveMapping.leaveSchemaView(s,
                        AttendanceSchemaTierParser.parse(s.getSeniorityTiers()),
                        employeeNames,
                        AttendanceLeaveMapping.leaveTypeTextOf(s.getLeaveType(), typeTexts)))
                .toList();
        return new AttendanceLeaveSchemaListView(rows);
    }

    private Map<Long, String> employeeNamesById() {
        return employeeSource.activeEmployees().stream().collect(
                Collectors.toMap(r -> r.employeeId(), r -> r.empName(), (a, b) -> a));
    }
}
