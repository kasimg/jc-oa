package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.service.AttendanceFilterRegistry;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 考勤表头筛选基础谓词与 ID 回表保序共用支撑 (防止各 QueryService 重复装配 SQL 谓词)。
 */
public final class AttendanceQueryPageSupport {

    public static final String GROUP_DEFAULT_ORDER = "g.id DESC";
    public static final String PUNCH_DEFAULT_ORDER = "p.punched_at DESC, p.id DESC";
    public static final String DAILY_DEFAULT_ORDER = "d.work_date DESC, d.employee_id ASC";
    public static final String MONTHLY_DEFAULT_ORDER = "m.stat_year DESC, m.stat_month DESC, m.employee_id ASC";
    public static final String SHIFT_DEFAULT_ORDER = "s.id DESC";
    public static final String CARD_POINT_DEFAULT_ORDER = "cp.id DESC";
    public static final String CARD_WIFI_DEFAULT_ORDER = "cw.id DESC";

    private static final String P_VISIBLE = "base_scope_ids";
    private static final String P_KW = "base_kw";
    private static final String P_FROM = "base_from";
    private static final String P_TO = "base_to";
    private static final String P_EMP = "base_emp_id";
    private static final String COL_M_EMP = "m.employee_id";

    private AttendanceQueryPageSupport() {
    }

    /** 考勤组基础谓词 (总部 baseId == null, 基地 baseId != null)。 */
    public static List<String> groupPredicates(Long baseId, String keyword, Boolean enabled,
            Map<String, Object> params) {
        List<String> p = new ArrayList<>();
        p.add("g.deleted = false");
        AttendanceFilterRegistrySupport.appendEq(p, params, "g.base_id", "base_id", baseId);
        AttendanceFilterRegistrySupport.appendLikeOr(p, params, P_KW, keyword, "g.name");
        AttendanceFilterRegistrySupport.appendEq(p, params, "g.enabled", "base_enabled", enabled);
        return p;
    }

    /** 打卡流水基础谓词。 */
    public static List<String> punchPredicates(Long employeeId, String from, String to,
            Collection<Long> visible, Map<String, Object> params) {
        List<String> p = new ArrayList<>();
        p.add("p.deleted = false");
        AttendanceFilterRegistrySupport.appendEq(p, params, "p.employee_id", P_EMP, employeeId);
        AttendanceFilterRegistrySupport.appendScope(p, params, "p.employee_id", P_VISIBLE, visible);
        appendDateBounds(p, params, "p.work_date", OaTime.parseDate(from), OaTime.parseDate(to));
        return p;
    }

    /** 日汇总基础谓词。 */
    public static List<String> dailyPredicates(Long employeeId, Long status, String from, String to,
            Collection<Long> visible, Map<String, Object> params) {
        List<String> p = new ArrayList<>();
        p.add("d.deleted = false");
        AttendanceFilterRegistrySupport.appendEq(p, params, "d.employee_id", P_EMP, employeeId);
        AttendanceFilterRegistrySupport.appendScope(p, params, "d.employee_id", P_VISIBLE, visible);
        AttendanceFilterRegistrySupport.appendEq(p, params, "d.status", "base_status", status);
        appendDateBounds(p, params, "d.work_date", OaTime.parseDate(from), OaTime.parseDate(to));
        return p;
    }

    /** 总部月报基础谓词。 */
    public static List<String> hqMonthlyPredicates(Long year, Long month, Long empId,
            List<Long> deptScope, List<Long> groupScope, Collection<Long> visible,
            Boolean hasException, Map<String, Object> params) {
        List<String> p = new ArrayList<>();
        p.add("m.deleted = false");
        AttendanceFilterRegistrySupport.appendEq(p, params, "m.stat_year", "base_year", year);
        AttendanceFilterRegistrySupport.appendEq(p, params, "m.stat_month", "base_month", month);
        AttendanceFilterRegistrySupport.appendEq(p, params, COL_M_EMP, P_EMP, empId);
        AttendanceFilterRegistrySupport.appendScope(p, params, COL_M_EMP, "base_dept_emps", deptScope);
        AttendanceFilterRegistrySupport.appendScope(p, params, COL_M_EMP, "base_grp_emps", groupScope);
        AttendanceFilterRegistrySupport.appendScope(p, params, COL_M_EMP, P_VISIBLE, visible);
        appendHasException(p, hasException);
        return p;
    }

    /** 基地月报基础谓词 (包含 base_sealed_base_id 供 FROM_SQL 封账子查询绑定)。 */
    public static List<String> baseMonthlyPredicates(long baseId, Integer year, Integer month,
            Collection<Long> scopeEmps, Boolean hasException, Map<String, Object> params) {
        params.put("base_sealed_base_id", baseId);
        List<String> p = new ArrayList<>();
        p.add("m.deleted = false");
        AttendanceFilterRegistrySupport.appendEq(p, params, "m.stat_year", "base_year", year);
        AttendanceFilterRegistrySupport.appendEq(p, params, "m.stat_month", "base_month", month);
        AttendanceFilterRegistrySupport.appendScope(p, params, COL_M_EMP, P_VISIBLE, scopeEmps);
        appendHasException(p, hasException);
        return p;
    }

    /** 班次基础谓词。 */
    public static List<String> shiftPredicates(String keyword, Map<String, Object> params) {
        List<String> p = new ArrayList<>();
        p.add("s.deleted = false");
        AttendanceFilterRegistrySupport.appendLikeOr(p, params, P_KW, keyword, "s.name");
        return p;
    }

    /** 打卡地点基础谓词。 */
    public static List<String> cardPointPredicates(String keyword, Map<String, Object> params) {
        List<String> p = new ArrayList<>();
        p.add("cp.deleted = false");
        AttendanceFilterRegistrySupport.appendLikeOr(p, params, P_KW, keyword, "cp.name", "cp.address_name");
        return p;
    }

    /** 打卡 WiFi 基础谓词。 */
    public static List<String> cardWifiPredicates(String keyword, Map<String, Object> params) {
        List<String> p = new ArrayList<>();
        p.add("cw.deleted = false");
        AttendanceFilterRegistrySupport.appendLikeOr(p, params, P_KW, keyword, "cw.ssid");
        return p;
    }

    /** 检查是否匹配 FROM 常量引用的参数化条件。 */
    public static String monthlyFrom(boolean baseMode) {
        return baseMode ? AttendanceFilterRegistry.BASE_MONTHLY_FROM : AttendanceFilterRegistry.HQ_MONTHLY_FROM;
    }

    private static void appendDateBounds(List<String> p, Map<String, Object> params,
            String col, LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null) {
            p.add(col + " >= :" + P_FROM);
            params.put(P_FROM, fromDate);
        }
        if (toDate != null) {
            p.add(col + " <= :" + P_TO);
            params.put(P_TO, toDate);
        }
    }

    private static void appendHasException(List<String> p, Boolean hasException) {
        if (Boolean.TRUE.equals(hasException)) {
            p.add("(COALESCE(m.late_count, 0) > 0 OR COALESCE(m.early_count, 0) > 0"
                    + " OR COALESCE(m.miss_card_count, 0) > 0 OR COALESCE(m.absent_days, 0) > 0)");
        }
    }
}
