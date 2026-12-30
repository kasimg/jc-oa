package com.jc.oa.hros.payroll.enums;

import com.jc.oa.common.base.OaTexts;
import java.util.Arrays;
import java.util.List;

/**
 * 工资项目计算类型枚举 = 组件类型能力表单源 (2026-11-09 薪酬项目组件化刀; V120 value_kind 起,
 * V230 扩到 8 类, V232 加 10 入职折算扣款, V234 加 9 超量绩效, V248 加 11 比例×基数,
 * V250 加 12 计时工资, V268 加 13 统计(合计); V283 退役老规则 2 考勤折算; V284 加 14 旷工扣除 / 15 离职折算扣款;
 * V287 加 16 日报扣款并撤类型 7 手填位)。手填位随类型 7 收口退役 (V287)。
 * 一个项目 = 一个组件实例, 类型背后 = 一个计算引擎 (PayrollItemEngine 实现,
 * PayrollEngineCatalog 按本码分派); 计算主流程只读本表的能力位, 不认具体类型:
 * <ul>
 * <li>{@code stage}: 0 不计算 (吃快照值, 手填) / 1 列引擎 (只读固定值列 + 事实, 互不依赖);
 *     1b 刀个税引擎退役后 stage 2 已无类型 (税列改手填, 走 stage 0);</li>
 * <li>{@code lockedCategory}: 方向锁 (审批控件 requiredLocked 对应物), null = 应发/扣项自选;</li>
 * <li>{@code needsAttendance}: 吃考勤月报 (V271 起恒生效; 落档闸判据);</li>
 * <li>{@code selfCreatable}: 写侧自建项目可选 (个税只由播种指定, 防伪冒);</li>
 * <li>{@code config}: 项目配置位 (审批「假种绑定」对应物, 存 hros_sal_item.calc_config)。</li>
 * </ul>
 */
public enum PayrollItemValueKindEnum {

    FIXED_VALUE(1, "固定配置值", 0, null, false, true, ConfigSlot.NONE),
    TAX(3, "个税手填", 0, PayrollItemCategoryEnum.DEDUCTION, false, false, ConfigSlot.NONE),
    SENIORITY(4, "工龄工资", 1, PayrollItemCategoryEnum.GROSS, false, true, ConfigSlot.NONE),
    PERSONAL_LEAVE(5, "事假扣除", 1, PayrollItemCategoryEnum.DEDUCTION, true, true,
            ConfigSlot.DAY_WAGE_BASE),
    SICK_LEAVE(6, "病假扣除", 1, PayrollItemCategoryEnum.DEDUCTION, true, true,
            ConfigSlot.DAY_WAGE_BASE),
    LATE_EARLY(7, "全勤奖扣除", 1, PayrollItemCategoryEnum.DEDUCTION, true, true,
            ConfigSlot.FULL_ATTENDANCE),
    OVERTIME(8, "加班补助", 1, PayrollItemCategoryEnum.GROSS, true, true, ConfigSlot.NONE),
    /** D 刀 V234: 超量绩效 (乙类事实引擎, 计划 §7.1): Σ(各单位超量值 × 单位单价); 事实源 = 任务量结
     *  (定稿闸 SAL-1120), 配置位走 calc_config.projectId + unitPrices (非 ConfigSlot 槽, 形状见 PayrollItemCalcConfig) */
    OVER_QTY(9, "超量绩效", 1, PayrollItemCategoryEnum.GROSS, false, true, ConfigSlot.NONE),
    /** C 刀 V232: 月中入职折算以扣减行表达 (基准列全额入单, 计划 §7.4); 吃考勤日历不吃月报开关, 零参数 */
    HIRE_PRORATE(10, "入职折算扣款", 1, PayrollItemCategoryEnum.DEDUCTION, false, true,
            ConfigSlot.NONE),
    /** 1a 刀 V248: 比例×基数 —— 个人扣缴/单位成本两用。比例住项目配置 (可按组覆写), 基数 = 所绑
     *  固定值基数项的列值 (逐人住薪资档案, 空/0 = 未参保); 单位成本侧由生成链聚合落 hros_soc_record。 */
    RATE_BASE(11, "比例×基数", 1, null, false, true, ConfigSlot.RATE_BASE),
    /** 1c 刀 V250: 计时方案收编 —— 时薪住档案 (绑一个固定值基数项), 金额 = 时薪列值 × 月计薪工时
     *  (组 custom_days × 日工时 8); 原 hros_sal_time_plan 整表退役。 */
    TIMED_WAGE(12, "计时工资", 1, PayrollItemCategoryEnum.GROSS, false, true,
            ConfigSlot.HOUR_WAGE_BASE),
    /** V268: 统计(合计) —— 行级统计列, 求和 calc_config.statSourceItemIds 指定源项目 (禁嵌套);
     *  stage 2 只读派生列, 四布尔写侧恒 false = 纯展示列, 不进任何合计口径。 */
    STAT(13, "统计(合计)", 2, null, false, true, ConfigSlot.STAT_SOURCES),
    /** 扣款补项刀 V284: 旷工扣除 = 已落档月报缺勤天数 (整数) × D3 日工资 (同事假基数式);
     *  吃考勤、全勤奖照旧清零 (与 kind 7 并存不互斥)。 */
    ABSENT_DEDUCT(14, "旷工扣除", 1, PayrollItemCategoryEnum.DEDUCTION, true, true,
            ConfigSlot.DAY_WAGE_BASE),
    /** 扣款补项刀 V284: 离职折算扣款 = 固定应发合计 × (入职后到月末应出勤 − 实际在职应出勤) ÷ 全月应出勤;
     *  纯日历口径不吃月报, 零参数 (照入职折算形状)。 */
    LEAVE_PRORATE(15, "离职折算扣款", 1, PayrollItemCategoryEnum.DEDUCTION, false, true,
            ConfigSlot.NONE),
    /** V287 日报扣款 (D24): 金额 = 该人当月已确认日报结算合计 (迟交/漏交阶梯 + 人事微调);
     *  不吃考勤月报 (结算域已判定), 方向锁扣项, 自建可选 (挂模板才生效, 不自动建不自动挂)。 */
    DAILY_REPORT_DEDUCT(16, "日报扣款", 1, PayrollItemCategoryEnum.DEDUCTION, false, true,
            ConfigSlot.NONE),
    /** V463 基地项目绩效 (ticket 07 占位只读项, ticket 08 接按日/按月产量绩效规则计算):
     *  只读引擎项 (monthlyEditable=false), 仅基地初始化播种, 不可自建或手改。 */
    BASE_PROJECT_PERF(17, "基地项目绩效", 1, PayrollItemCategoryEnum.GROSS, false, false,
            ConfigSlot.NONE);

    /** 项目配置位 (嵌套值域; 配置 JSON 形状见 PayrollItemCalcConfig) */
    public enum ConfigSlot {
        /** 无配置 */
        NONE,
        /** 日工资基数项 (多选固定值项目; D3 分子 = 所绑项目列值合计) */
        DAY_WAGE_BASE,
        /** 全勤奖项 (单选固定值项目; D2 全勤基数 = 所绑项目列值) */
        FULL_ATTENDANCE,
        /** 比例×基数 (基数项目单选 + 单位/个人比例 + 按组覆写) */
        RATE_BASE,
        /** 时薪基数项 (单选固定值项目; 计时工资 = 时薪列值 × 月计薪工时) */
        HOUR_WAGE_BASE,
        /** 统计源项目 (多选; 统计(合计)列求和指定源, 禁嵌套) */
        STAT_SOURCES
    }

    private final int code;
    private final String text;
    private final int stage;
    private final PayrollItemCategoryEnum lockedCategory;
    private final boolean needsAttendance;
    private final boolean selfCreatable;
    private final ConfigSlot config;

    PayrollItemValueKindEnum(int code, String text, int stage, PayrollItemCategoryEnum lockedCategory,
            boolean needsAttendance, boolean selfCreatable, ConfigSlot config) {
        this.code = code;
        this.text = text;
        this.stage = stage;
        this.lockedCategory = lockedCategory;
        this.needsAttendance = needsAttendance;
        this.selfCreatable = selfCreatable;
        this.config = config;
    }

    public int code() {
        return code;
    }

    public String text() {
        return text;
    }

    public int stage() {
        return stage;
    }

    /** 方向锁 (可空 = 自选) */
    public PayrollItemCategoryEnum lockedCategory() {
        return lockedCategory;
    }

    public boolean needsAttendance() {
        return needsAttendance;
    }

    public boolean selfCreatable() {
        return selfCreatable;
    }

    public ConfigSlot config() {
        return config;
    }

    /** 引擎类型 (stage ≥ 1; 固定值吃快照不计算) */
    public boolean computed() {
        return stage > 0;
    }

    /** 可空语义方法 (红线 10「查无」口径): null = 非码值 */
    public static PayrollItemValueKindEnum ofCode(Integer code) {
        if (code == null) {
            return null;
        }
        for (PayrollItemValueKindEnum value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return null;
    }

    /** 视图词面 (脏码折空串不炸列表, 同 PayrollItemCategoryEnum.textOf 口径) */
    public static String textOf(Integer code) {
        PayrollItemValueKindEnum value = ofCode(code);
        return value == null ? OaTexts.text("") : value.text();
    }

    /** 月度单可人工改值 (C-2 贴片刀扩容; V287 手填位退役后收敛): 固定值列 (stage 0) 改持久金额 /
     *  引擎列 (stage 1) 写覆盖贴片; 统计等派生列 (stage 2) 与基地项目绩效只读 SAL-1045 —— 写侧闸与读面 editable 同源 */
    public boolean monthlyEditable() {
        return (!computed() || stage == 1) && this != BASE_PROJECT_PERF;
    }

    /** 写侧自建可选类型 (项目弹窗下拉单源) */
    public static List<PayrollItemValueKindEnum> selfCreatableKinds() {
        return Arrays.stream(values()).filter(PayrollItemValueKindEnum::selfCreatable).toList();
    }
}
