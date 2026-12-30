package com.jc.oa.hros.approval.enums;

import java.util.List;

/**
 * 审批业务组件注册表 (控件化重构刀1 单源): 内置 19 型 = 控件组合的预设组件, 一键一码
 * 一字段组。预设模板行 (V174, hros_approval_custom_type.preset) 只落组件键, 字段能力表
 * 在本枚举 —— 读口动态注入, 改能力表零迁移。
 *
 * <p>字段能力口径 (拍板第 5 点): 业务消费字段 (回写/域闸读的键) 名称锁死 + 必填锁死;
 * 描述性字段可改名可勾必填 (renameable = 名称白名单, requiredLocked = false 即可勾)。
 * 请假 = 仅「请假类型」可改名 (用户精修); 时长为折算展示字段 (input = false)。
 * 补卡卡类型/班段为系统按当日班次自动带出字段 (input = false, 服务端推导/覆写语义不变)。
 * 通用件 (事由/附件/审批链/抄送) 系统恒有, 不进字段表。
 *
 * <p>组件字段键 = 单据载荷实有键 (顶层列或 ext 键), 发起字段控件化刀消费同名对齐。
 */
public enum ApprovalComponentEnum {

    // ==== 人事四 ====
    HIRE("hire", 1, "录用", Group.PERSONNEL,
            fields(f(K.START_DATE, K.NAME_START_DATE, false, false))),
    REGULAR("regular", 2, "转正申请", Group.PERSONNEL,
            fields(f(K.START_DATE, K.NAME_START_DATE, false, false))),
    RESIGN("resign", 3, "离职申请", Group.PERSONNEL,
            fields(f("employeeId", "离职员工", false, true),
                    f(K.LEAVE_TYPE, "离职类型", false, false),
                    f("leaveReason", "离职原因", false, true),
                    f(K.START_DATE, K.NAME_START_DATE, false, false))),
    TRANSFER("transfer", 4, "调岗", Group.PERSONNEL,
            fields(f(K.START_DATE, K.NAME_START_DATE, false, false))),

    // ==== 假勤七 ====
    LEAVE("leave", 9, "请假", Group.ATTENDANCE,
            fields(f(K.LEAVE_TYPE, "请假类型", true, false),
                    f(K.START_DATE, "开始时间", false, false),
                    f(K.END_DATE, "结束时间", false, true),
                    f(K.DURATION, "请假时长", false, true, false))),
    OUTING("outing", 10, "外出", Group.ATTENDANCE,
            fields(f(K.START_DATE, K.NAME_START, false, true),
                    f(K.END_DATE, K.NAME_END, false, true),
                    f(K.DURATION, "外出时长", false, false, false))),
    TRIP("trip", 11, "出差", Group.ATTENDANCE,
            fields(f(K.START_DATE, K.NAME_START, false, true),
                    f(K.END_DATE, K.NAME_END, false, true),
                    f(K.DURATION, "外出时长", false, false, false))),
    OVERTIME("overtime", 12, "加班", Group.ATTENDANCE,
            fields(f(K.START_DATE, K.NAME_START, false, true),
                    f(K.END_DATE, K.NAME_END, false, true),
                    f(K.DURATION, "加班时长", false, false, false))),
    PATCH_CARD("patchCard", 13, "打卡补卡", Group.ATTENDANCE,
            fields(f("workDate", "补卡日期", false, true),
                    f("punchType", "卡类型", false, true, false),
                    f("punchedAt", "补卡时刻", false, true),
                    f("stageNo", "班段", false, false, false))),
    SHIFT_SWAP("shiftSwap", 30, "调班", Group.ATTENDANCE,
            fields(f("workDate", "调班日期", false, true),
                    f("targetShiftId", "目标班次", false, true))),
    CANCEL_LEAVE("cancelLeave", 32, "销假", Group.ATTENDANCE,
            fields(f("originFormId", "原单号", true, false),
                    f(K.START_DATE, K.NAME_START_DATE, false, false),
                    f(K.END_DATE, K.NAME_END_DATE, false, true))),

    // ==== 资产五 ====
    /** 领用 (刀5 表单改版): 内置字段族退役 (资产/用途不再内置), 表单全权 = 模板 lines 明细
     *  控件 (asset 子件 + number 数量列, V267 预设) + 可追加自定义控件; 字段能力表置空
     *  (List.of 直传 —— fields() 空参调用会撞本枚举实例方法 fields() 同名)。 */
    ASSET_ISSUE("assetIssue", 40, "物品领用", Group.ASSET,
            List.of()),
    ASSET_LOAN("assetLoan", 41, "资产租借", Group.ASSET,
            fields(f(K.ASSET, "资产", false, true),
                    f(K.USE, "用途", true, false),
                    f("dueOn", "预计归还日期", false, true))),
    ASSET_RETURN("assetReturn", 42, "资产归还", Group.ASSET,
            fields(f(K.ASSET, "资产", false, true),
                    f("note", "归还说明", true, false))),
    ASSET_REPAIR("assetRepair", 43, "物品维修", Group.ASSET,
            fields(f(K.ASSET, "资产", false, true),
                    f("fault", "故障描述", true, true),
                    f("sentOn", "送修日期", false, true),
                    f("vendor", "送修厂商", true, false),
                    f("fee", "费用预估", true, false))),
    ASSET_SCRAP("assetScrap", 44, "资产报废", Group.ASSET,
            fields(f(K.ASSET, "资产", false, true),
                    f("reason", "报废原因", true, true),
                    f("scrapOn", "报废日期", false, true))),

    // ==== 薪酬三 (发起入口在薪酬模块, 字段组仅通用起止) ====
    PAYROLL_ENROLL("payrollEnroll", 100, "入职定薪", Group.PAYROLL,
            fields(f(K.START_DATE, K.NAME_START_DATE, false, false))),
    PAYROLL_ADJUST("payrollAdjust", 101, "薪资调整", Group.PAYROLL,
            fields(f(K.START_DATE, K.NAME_START_DATE, false, false))),
    PAYROLL_PAY("payrollPay", 103, "薪资发放", Group.PAYROLL,
            fields(f(K.START_DATE, K.NAME_START_DATE, false, false)));

    /** 组件分类 (设计器控件库业务页签分组) */
    public enum Group {
        /** 假勤七 */
        ATTENDANCE("假勤"),
        /** 资产五 */
        ASSET("资产"),
        /** 薪酬三 */
        PAYROLL("薪酬"),
        /** 人事四 */
        PERSONNEL("人事");

        private final String text;

        Group(String text) {
            this.text = text;
        }

        public String text() {
            return text;
        }
    }

    /**
     * 组件字段能力条目。
     *
     * @param key            单据载荷实有键 (顶层列或 ext 键)
     * @param name           默认名 (白名单内可被类型 ext.meta 改名)
     * @param renameable     名称可改 (业务消费字段 false = 锁死)
     * @param requiredLocked true = 业务必填锁死; false = 必填可勾 (默认不必填)
     * @param input          true = 发起填写项; false = 折算/系统展示字段
     */
    public record ComponentField(String key, String name, boolean renameable,
            boolean requiredLocked, boolean input) {
    }

    /**
     * 字段 key (跨组件复用收编字面量; 嵌套接口形态 —— 枚举常量列表引用本体外静态字段
     * 属非法前向引用, 嵌套类型常量不在此限)。
     */
    private interface K {
        String START_DATE = "startDate";
        String NAME_START_DATE = "开始日期";
        String END_DATE = "endDate";
        String NAME_END_DATE = "结束日期";
        /** 时间三段式词面 (外出/出差/加班: 日期+时刻一组显示为开始/结束时间) */
        String NAME_START = "开始时间";
        String NAME_END = "结束时间";
        String LEAVE_TYPE = "leaveType";
        String ASSET = "asset";
        String USE = "use";
        String DURATION = "duration";
    }

    private static List<ComponentField> fields(ComponentField... fields) {
        return List.of(fields);
    }

    /** 锁名条目 (renameable = false, input = true) */
    private static ComponentField f(String key, String name, boolean renameable,
            boolean requiredLocked) {
        return new ComponentField(key, name, renameable, requiredLocked, true);
    }

    /** 折算/展示条目 (名锁, 无发起填写) */
    private static ComponentField f(String key, String name, boolean renameable,
            boolean requiredLocked, boolean input) {
        return new ComponentField(key, name, renameable, requiredLocked, input);
    }

    private final String key;
    private final int formType;
    private final String text;
    private final Group group;
    private final List<ComponentField> fields;

    ApprovalComponentEnum(String key, int formType, String text, Group group,
            List<ComponentField> fields) {
        this.key = key;
        this.formType = formType;
        this.text = text;
        this.group = group;
        this.fields = fields;
    }

    public String key() {
        return key;
    }

    /** 映射的内置审批类型码 (预设模板行 form_type) */
    public int formType() {
        return formType;
    }

    public String text() {
        return text;
    }

    public Group group() {
        return group;
    }

    /** 字段能力表 (存储序 = 发起表单展示序) */
    public List<ComponentField> fields() {
        return fields;
    }

    /** 组件键解析 (越界 null, 调用方闸) */
    public static ApprovalComponentEnum ofKey(String key) {
        if (key == null) {
            return null;
        }
        for (ApprovalComponentEnum c : values()) {
            if (c.key.equals(key)) {
                return c;
            }
        }
        return null;
    }

    /** 类型码解析 (内置 19 码; 其余 null) */
    public static ApprovalComponentEnum ofCode(int formType) {
        for (ApprovalComponentEnum c : values()) {
            if (c.formType == formType) {
                return c;
            }
        }
        return null;
    }
}
