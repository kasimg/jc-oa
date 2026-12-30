package com.jc.oa.settle.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleCustomerCycleView;
import com.jc.oa.settle.dto.SettleCustomerSnapshotView;
import com.jc.oa.settle.entity.SettleProjectCycleEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 客户结算期/周期口径单源 (ticket 03): 归属快照读出、待核实标注、客户结算周期文案与当期待核项判定。
 */
public final class SettleCustomerPeriodMapping {

    public static final String CYCLE_MONTHLY = "monthly";
    public static final String CYCLE_CUSTOM = "custom";
    public static final String CYCLE_MANUAL = "manual";

    public static final String SOURCE_CURRENT = "CURRENT";
    public static final String SOURCE_LEGACY = "LEGACY";

    /** 录入模式 (V381): 按客户计价行明细 / 直接登记含税总额 */
    public static final String MODE_DETAIL = "detail";
    public static final String MODE_GROSS = "gross";
    public static final String MODE_GROSS_ALIAS = "grosstotal";
    public static final String MODE_LINES_ALIAS = "lines";
    public static final String MODE_TOTAL_ALIAS = "total";
    public static final String MODE_LABEL_DETAIL = "明细";
    public static final String MODE_LABEL_GROSS = "含税总额";

    public static final String VERIFY_START = "startOn";
    public static final String VERIFY_END = "endOn";
    public static final String VERIFY_OWNER = "owner";
    public static final String VERIFY_CUSTOMER = "customer";
    public static final String VERIFY_PROJECT = "project";
    public static final String VERIFY_INDUSTRY = "industry";
    public static final String VERIFY_TAGS = "tags";

    private SettleCustomerPeriodMapping() {
    }

    /** 存量仅月份记录或缺失起止日期: true = 待核实 */
    public static boolean legacy(SettleCustomerEntity row) {
        return SOURCE_LEGACY.equalsIgnoreCase(OaTexts.trim(row.getSource()))
                || row.getStartOn() == null || row.getEndOn() == null;
    }

    /** 库内录入模式归一 (存量空值/未知 → detail) */
    public static String modeOf(String raw) {
        return MODE_GROSS.equalsIgnoreCase(OaTexts.trim(raw)) ? MODE_GROSS : MODE_DETAIL;
    }

    /** 是否含税总额模式 */
    public static boolean isGross(String mode) {
        return MODE_GROSS.equals(modeOf(mode));
    }

    /** 请求录入方式归一: 空 → "" (沿用原记录/默认明细); 词表外 → STL-0059 */
    public static String normalizeMode(String raw) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty()) {
            return EMPTY;
        }
        boolean gross = MODE_GROSS.equalsIgnoreCase(value) || MODE_GROSS_ALIAS.equalsIgnoreCase(value)
                || "gross_total".equalsIgnoreCase(value) || MODE_TOTAL_ALIAS.equalsIgnoreCase(value);
        if (gross) {
            return MODE_GROSS;
        }
        if (MODE_DETAIL.equalsIgnoreCase(value) || MODE_LINES_ALIAS.equalsIgnoreCase(value)) {
            return MODE_DETAIL;
        }
        throw SettleErrorCode.CUSTOMER_MODE_INVALID.of();
    }

    /** 录入方式展示文案 (时间线/说明用) */
    public static String modeLabel(String mode) {
        return isGross(mode) ? MODE_LABEL_GROSS : MODE_LABEL_DETAIL;
    }

    /** 待核实项字段键列表 (起止日期缺失 / 历史归属缺失; 存量不按当前主档或当前人员回填) */
    public static List<String> pendingVerify(SettleCustomerEntity row) {
        List<String> out = new ArrayList<>();
        addIf(out, row.getStartOn() == null, VERIFY_START);
        addIf(out, row.getEndOn() == null, VERIFY_END);
        addIf(out, missingOwner(row), VERIFY_OWNER);
        if (legacy(row)) {
            appendLegacyPending(row, out);
        }
        return out;
    }

    private static boolean missingOwner(SettleCustomerEntity row) {
        return !OaTexts.hasText(row.getSnapshotOwner())
                && OaJsonb.readStrList(row.getSnapshotOwners()).isEmpty();
    }

    private static void appendLegacyPending(SettleCustomerEntity row, List<String> out) {
        addIf(out, !OaTexts.hasText(row.getSnapshotCustomerName()), VERIFY_CUSTOMER);
        addIf(out, !OaTexts.hasText(row.getSnapshotProjectCode()), VERIFY_PROJECT);
        addIf(out, !OaTexts.hasText(row.getSnapshotIndustry()), VERIFY_INDUSTRY);
        addIf(out, OaJsonb.readStrList(row.getSnapshotTags()).isEmpty(), VERIFY_TAGS);
    }

    private static void addIf(List<String> out, boolean condition, String field) {
        if (condition) {
            out.add(field);
        }
    }

    /** 业务发生时归属快照视图 (存量缺失留空) */
    public static SettleCustomerSnapshotView snapshot(SettleCustomerEntity row) {
        List<String> tags = OaJsonb.readStrList(row.getSnapshotTags());
        List<String> owners = OaJsonb.readStrList(row.getSnapshotOwners());
        return new SettleCustomerSnapshotView(
                row.getSnapshotCustomerId() == null ? EMPTY : String.valueOf(row.getSnapshotCustomerId()),
                OaTexts.text(row.getSnapshotCustomerName()), OaTexts.text(row.getSnapshotCustomerShort()),
                OaTexts.text(row.getSnapshotProjectCode()), OaTexts.text(row.getSnapshotProjectName()),
                OaTexts.text(row.getSnapshotIndustry()), tags, OaTexts.text(row.getSnapshotOwner()),
                owners, OaTexts.text(row.getSnapshotPm()),
                row.getSnapshotAt() == null ? EMPTY
                        : com.jc.oa.settle.mapping.SettleMapping.minute(row.getSnapshotAt()));
    }

    /** 负责人名单归一: JSONB 数组优先, 单值兼容格补首位; 空名不入列 */
    public static List<String> ownersOf(String ownersJson, String legacyOwner) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String name : OaJsonb.readStrList(ownersJson)) {
            String clean = OaTexts.trim(name);
            if (!clean.isEmpty()) {
                out.add(clean);
            }
        }
        String single = OaTexts.trim(legacyOwner);
        if (!single.isEmpty()) {
            out.add(single);
        }
        return new ArrayList<>(out);
    }

    /** 主负责人: 名单首位 (空串 = 未配置, 待核实) */
    public static String primaryOwner(List<String> owners) {
        return owners == null || owners.isEmpty() ? EMPTY : owners.get(0);
    }

    /** 周期类型归一: 仅自然月/跨月/手动指定, 词表外一律回落自然月结 */
    public static String cycleType(String raw) {
        String value = OaTexts.trim(raw);
        if (CYCLE_MONTHLY.equals(value) || CYCLE_CUSTOM.equals(value) || CYCLE_MANUAL.equals(value)) {
            return value;
        }
        return CYCLE_MONTHLY;
    }

    /** 客户结算周期展示文案 */
    public static String cycleLabel(String type, Integer startDay, Integer endDay) {
        String kind = cycleType(type);
        if (CYCLE_MANUAL.equals(kind)) {
            return "手动指定";
        }
        if (!CYCLE_CUSTOM.equals(kind)) {
            return "自然月结";
        }
        if (startDay == null || endDay == null) {
            return "自定义区间";
        }
        if (startDay.equals(endDay)) {
            return "每月" + startDay + "日";
        }
        return endDay < startDay ? "每月" + startDay + "日至次月" + endDay + "日"
                : "每月" + startDay + "日至" + endDay + "日";
    }

    /** 项目周期下某归属月的默认起止期间 (自然月=当月首末日; 跨月按起止日环绕上月/当月; 手动指定返回 null 不预填) */
    public static String[] cyclePeriod(String type, Integer startDay, Integer endDay, String month) {
        String kind = cycleType(type);
        if (CYCLE_MANUAL.equals(kind) || !OaTexts.hasText(month)) {
            return null;
        }
        YearMonth ym = parsePreviewMonth(month);
        if (ym == null) {
            return null;
        }
        if (!CYCLE_CUSTOM.equals(kind)) {
            return new String[]{ym.atDay(1).toString(), ym.atEndOfMonth().toString()};
        }
        return customPeriod(startDay, endDay, ym);
    }

    private static YearMonth parsePreviewMonth(String month) {
        try {
            return YearMonth.parse(OaTexts.trim(month));
        } catch (DateTimeParseException ignore) { // swallow-ok: 非法归属月不伪造预览期间
            return null;
        }
    }

    private static String[] customPeriod(Integer startDay, Integer endDay, YearMonth ym) {
        int start = startDay == null ? 21 : startDay;
        int end = endDay == null ? 20 : endDay;
        if (start < 1 || start > 31 || end < 1 || end > 31) {
            return null;
        }
        YearMonth startMonth = end < start ? ym.minusMonths(1) : ym;
        int startDate = Math.min(start, startMonth.lengthOfMonth());
        int endDate = Math.min(end, ym.lengthOfMonth());
        return new String[]{startMonth.atDay(startDate).toString(), ym.atDay(endDate).toString()};
    }

    /** 项目结算周期视图 (无记录 → 默认自然月结) */
    public static SettleCustomerCycleView cycleView(Long projectId, String projectName,
            SettleProjectCycleEntity row) {
        String type = cycleType(row == null ? null : row.getCycleType());
        Integer startDay = row == null ? null : row.getStartDay();
        Integer endDay = row == null ? null : row.getEndDay();
        return new SettleCustomerCycleView(projectId == null ? EMPTY : String.valueOf(projectId),
                OaTexts.text(projectName), type, cycleLabel(type, startDay, endDay), startDay, endDay);
    }

    /** 标签文本列表归一 (项目 tags JSONB) */
    public static List<String> tagsOf(String tagsJson) {
        List<String> out = new ArrayList<>();
        for (String tag : OaJsonb.readStrList(tagsJson)) {
            String clean = OaTexts.trim(tag);
            if (!clean.isEmpty()) {
                out.add(clean);
            }
        }
        return out;
    }
}
