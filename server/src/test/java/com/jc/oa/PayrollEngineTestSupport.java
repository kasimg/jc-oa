package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;

/**
 * 薪酬项目组件化端到端夹具 (2026-11-09 组件化刀; PayrollV7RulesFlowTest / PayrollEngineGateFlowTest 共用)。
 * 项目 = 组件实例: v7 五类用 V230 播种的系统项目, 经 item/save 绑项目配置 (日工资基数项 / 全勤奖项);
 * 月报以直 seed hros_att_monthly 行喂 (封账三态流转由 AttendanceArchiveFlowTest 钉, 本族只验薪酬侧消费)。
 * C 刀 (2026-11-10): 日工资分母 / 入职折算扣款改吃考勤域日历窗口 → 夹具员工统一挂夹具考勤组,
 * 十月应出勤用组级特殊日期逐日钉死 (特殊日期优先级最高, 不依赖库内节假日表与位图)。
 * V291 合组刀 (2026-12-01): 薪资配置挂考勤组上 —— {@code group()} = 建考勤组 + 配薪资设置 (返回
 * 配置行 id = 计薪端点 groupId), {@code bind()} = 挂配置所绑考勤组成员 (成员真值 = 考勤组成员表)。
 * 期望值口径: 基本 8000 + 岗位津贴 1000 + 房补 500 = 9500 (日工资基数), 全勤奖 300, 全月应出勤 21 天
 * (日工资 452.380952), 参数 30 / 0.4 / 50 (V228 缺省); 全勤奖单扣 (计划 §四-1)。
 */
abstract class PayrollEngineTestSupport extends PayrollSealTestSupport {

    protected static final String SENIORITY = "工龄工资";
    protected static final String PERSONAL = "事假扣除";
    protected static final String SICK = "病假扣除";
    protected static final String LATE = "日报及迟到早退扣款";
    protected static final String OT = "加班补助";
    protected static final String FULL_ATT = "全勤奖";
    protected static final AtomicInteger SEQ = new AtomicInteger();

    protected long baseId;
    protected long postId;
    protected long houseId;
    protected long fullId;
    /** v7 薪资配置行 id (= hros_sal_group.id; 计薪端点 groupId 口径) */
    protected long v7GroupId;
    /** v7 配置绑定的考勤组 id (成员真值 = hros_att_group_member) */
    protected long attGroupId;

    /** 配置行 id → 绑定考勤组 id (本类自建组内存对位, 查无回落库) */
    private final Map<Long, Long> attGroupOfConfig = new HashMap<>();
    private long shiftId;

    @BeforeEach
    void engineFixtures() {
        jdbc.update("delete from hros_att_monthly where stat_year = ? and stat_month = ?", YEAR, MONTH);
        jdbc.update("delete from hros_sal_monthly where stat_year = ? and stat_month = ?", YEAR, MONTH);
        baseId = ensureFixed("基本工资", new BigDecimal("8000"));
        postId = ensureFixed("岗位津贴", new BigDecimal("1000"));
        houseId = ensureFixed("房补", new BigDecimal("500"));
        fullId = ensureFixed(FULL_ATT, new BigDecimal("300"));
        List<String> dayWageBase = List.of(String.valueOf(baseId), String.valueOf(postId), String.valueOf(houseId));
        bindConfig(PERSONAL, 2, Map.of("dayWageBaseItemIds", dayWageBase));
        bindConfig(SICK, 2, Map.of("dayWageBaseItemIds", dayWageBase));
        bindConfig(LATE, 2, Map.of("fullAttendanceItemId", String.valueOf(fullId)));
        long template = template(List.of(baseId, postId, houseId, fullId, itemId(SENIORITY), itemId(PERSONAL),
                itemId(SICK), itemId(LATE), itemId(OT)));
        shiftId = stdShift();
        attGroupId = attGroupWithOctoberDays();
        v7GroupId = saveGroupConfig(attGroupId, template);
    }

    protected static String uniq() {
        return "V7-" + Long.toString(System.nanoTime() % 1_000_000L, 36) + SEQ.incrementAndGet();
    }

    /** 建员工挂 v7 考勤组 (薪资配置绑定组; 全月应出勤 21 天), 返回 id */
    protected long member(int hireYear, int hireMonth, int hireDay) {
        long id = onboard(uniq(), "v7测试员" + SEQ.incrementAndGet(), 0, LocalDate.of(hireYear, hireMonth, hireDay));
        assertThat(code(post("/api/attendance/member/bind", Map.of("groupId", String.valueOf(attGroupId),
                "employeeIds", List.of(String.valueOf(id)))))).isEqualTo("OK");
        return id;
    }

    /**
     * 标准班 (09:00–18:00 午休 12:00–13:30, 宽限 0), 返回班次 id (夹具各考勤组共用)。
     */
    private long stdShift() {
        String shiftName = "SHIFT-" + uniq();
        String shift = post("/api/attendance/shift/save", Map.of("name", shiftName, "shiftType", 1,
                "workStart", "09:00", "workEnd", "18:00", "restStart", "12:00", "restEnd", "13:30",
                "graceMinutes", 0));
        assertThat(code(shift)).as(shift).isEqualTo("OK");
        return jdbc.queryForObject("select id from hros_att_shift where name = ? and deleted = false",
                Long.class, shiftName);
    }

    /**
     * 夹具考勤组 (C 刀: 全月应出勤走考勤域日历窗口): 标准班固定制组, 十月逐日挂组级特殊日期 ——
     * 10-05 ~ 10-25 共 21 天需打卡 (出勤), 其余 10 天无需打卡 (休), 特殊日期优先级压过节假日与位图,
     * 全月应出勤恒 21 天 (与 seed 月报 should_days=21、日工资 9500 ÷ 21 的期望口径对齐)。
     */
    private long attGroupWithOctoberDays() {
        String groupName = "ATT-" + uniq();
        String group = post("/api/attendance/group/save", Map.of("name", groupName,
                "shiftId", String.valueOf(shiftId), "attendanceType", 1,
                "workdays", List.of(1, 2, 3, 4, 5), "enabled", true));
        assertThat(code(group)).as(group).isEqualTo("OK");
        long groupId = jdbc.queryForObject("select id from hros_att_group where name = ? and deleted = false",
                Long.class, groupName);
        jdbc.update("""
                insert into hros_att_group_special_day (group_id, special_date, day_type)
                select ?, d::date, case when extract(day from d) between 5 and 25 then 2 else 1 end
                from generate_series(make_date(?, ?, 1), make_date(?, ?, 31), interval '1 day') d
                """, groupId, YEAR, MONTH, YEAR, MONTH);
        return groupId;
    }

    /** 建一个普通考勤组 (标准班/周一至五, 不带特殊日期), 返回考勤组 id */
    protected long attGroup() {
        String groupName = "ATT-" + uniq();
        String resp = post("/api/attendance/group/save", Map.of("name", groupName,
                "shiftId", String.valueOf(shiftId), "attendanceType", 1,
                "workdays", List.of(1, 2, 3, 4, 5), "enabled", true));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return jdbc.queryForObject("select id from hros_att_group where name = ? and deleted = false",
                Long.class, groupName);
    }

    /**
     * 挂组员: 入参 groupId = 薪资配置行 id → 绑定配置的考勤组 (V291 起成员真值 = 考勤组成员;
     * 组内对位查内存表, 查无回落 hros_sal_group.att_group_id)。
     */
    protected void bind(long groupId, long employeeId) {
        Long attGroup = attGroupOf(groupId);
        assertThat(code(post("/api/attendance/member/bind", Map.of("groupId", String.valueOf(attGroup),
                "employeeIds", List.of(String.valueOf(employeeId)))))).isEqualTo("OK");
    }

    /** 薪资配置行 id → 绑定考勤组 id (内存对位, 查无回落 hros_sal_group.att_group_id) */
    protected long attGroupOf(long configId) {
        Long attGroup = attGroupOfConfig.get(configId);
        return attGroup != null ? attGroup
                : jdbc.queryForObject("select att_group_id from hros_sal_group "
                        + "where id = ? and deleted = false", Long.class, configId);
    }

    /** seed 月报行 (attend=should 整月全勤口径; 确认恒 1; archive_status 列 V292 停用不再种) */
    protected void seed(long employeeId, int shouldDays, int lateCount, int absentDays,
            String personalDays, String sickDays, int otPayMinutes) {
        jdbc.update("""
                insert into hros_att_monthly (employee_id, stat_year, stat_month, should_days,
                    attend_days, late_count, absent_days, confirm_status,
                    personal_leave_days, sick_leave_days, overtime_pay_minutes)
                values (?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?)
                """, employeeId, YEAR, MONTH, shouldDays, shouldDays, lateCount, absentDays,
                new BigDecimal(personalDays), new BigDecimal(sickDays), otPayMinutes);
    }

    protected long monthlyIdOf(long employeeId) {
        return jdbc.queryForObject("select id from hros_sal_monthly where employee_id = ? and stat_year = ? "
                + "and stat_month = ? and deleted = false", Long.class, employeeId, YEAR, MONTH);
    }

    protected int statusOf(long employeeId) {
        return jdbc.queryForObject("select status from hros_sal_monthly where id = ?", Integer.class,
                monthlyIdOf(employeeId));
    }

    protected BigDecimal netOf(long employeeId) {
        return jdbc.queryForObject("select net_amount from hros_sal_monthly where id = ?", BigDecimal.class,
                monthlyIdOf(employeeId));
    }

    protected String nameOf(long employeeId) {
        return jdbc.queryForObject("select emp_name from hros_employee where id = ?", String.class, employeeId);
    }

    /** 详情读面列 (列名 → 金额) */
    protected Map<String, BigDecimal> columnsOf(long employeeId) {
        Map<String, BigDecimal> out = new HashMap<>();
        for (Map<?, ?> col : detailColumns(employeeId)) {
            Object amount = col.get("amount");
            out.put(String.valueOf(col.get("itemName")),
                    amount == null ? BigDecimal.ZERO : new BigDecimal(String.valueOf(amount)));
        }
        return out;
    }

    /** 详情读面列的计算依据 */
    protected String basisOf(long employeeId, String itemName) {
        for (Map<?, ?> col : detailColumns(employeeId)) {
            if (itemName.equals(col.get("itemName"))) {
                return String.valueOf(col.get("basis"));
            }
        }
        return "";
    }

    private List<Map<?, ?>> detailColumns(long employeeId) {
        String resp = get("/api/payroll/monthly?id=" + monthlyIdOf(employeeId));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return JsonPath.read(resp, "$.data.rows.columns");
    }

    protected long itemId(String name) {
        return jdbc.queryForObject("select id from hros_sal_item where name = ? and zone = 0 and deleted = false",
                Long.class, name);
    }

    /** 固定值应发项目按名 ensure (V119 基本工资复用; 新建带配置值), 返回 id */
    private long ensureFixed(String name, BigDecimal amount) {
        List<Long> hit = jdbc.queryForList("select id from hros_sal_item where name = ? and zone = 0 and deleted = false",
                Long.class, name);
        if (!hit.isEmpty()) {
            return hit.get(0);
        }
        String resp = saveItem(null, name, 1, Map.of("defaultAmount", amount));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "id"));
    }

    /** 系统项目绑项目配置 (类型锁定不传, 配置可改) */
    private void bindConfig(String name, int category, Map<String, Object> config) {
        String resp = saveItem(String.valueOf(itemId(name)), name, category, config);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
    }

    /** item/save (extra = 计算类型/配置/配置值等可选字段) */
    protected String saveItem(String id, String name, int category, Map<String, Object> extra) {
        Map<String, Object> body = new LinkedHashMap<>(extra);
        body.put("name", name);
        body.put("category", category);
        if (id != null) {
            body.put("id", id);
        }
        return post("/api/payroll/item/save", body);
    }

    /** 自建统计(合计)项目 (kind 13, 源 = 指定项目), 返回 id */
    protected long statItem(String name, List<Long> sourceIds) {
        String resp = saveItem(null, name, 1, Map.of("valueKind", 13,
                "statSourceItemIds", sourceIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "id"));
    }

    protected long template(List<Long> itemIds) {
        String resp = post("/api/payroll/template/save", Map.of("name", "T-" + uniq(),
                "itemIds", itemIds.stream().map(String::valueOf).toList()));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "id"));
    }

    /** 组 (新建考勤组 + 绑定考勤组的薪资配置), 返回配置行 id (= 计薪端点 groupId 口径) */
    protected long group(long templateId) {
        return saveGroupConfig(attGroup(), templateId);
    }

    /** 组 (新考勤组 + 薪资配置, extra 透传 customDays 等可选字段), 返回配置行 id */
    protected long group(long templateId, Map<String, Object> extra) {
        return saveGroupConfig(attGroup(), templateId, extra);
    }

    /** 按考勤组建薪资配置 (payDay 10), 返回配置行 id (配置行 id 与考勤组 id 对位入内存表) */
    private long saveGroupConfig(long attendanceGroupId, long templateId) {
        return saveGroupConfig(attendanceGroupId, templateId, Map.of());
    }

    private long saveGroupConfig(long attendanceGroupId, long templateId, Map<String, Object> extra) {
        Map<String, Object> body = new HashMap<>(extra);
        body.put("attendanceGroupId", String.valueOf(attendanceGroupId));
        body.put("payDay", 10);
        body.put("templateId", String.valueOf(templateId));
        String resp = post("/api/payroll/group/save", body);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        long id = Long.parseLong(dataValue(resp, "group.id"));
        attGroupOfConfig.put(id, attendanceGroupId);
        return id;
    }
}
