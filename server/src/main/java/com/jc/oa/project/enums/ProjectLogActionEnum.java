package com.jc.oa.project.enums;

/**
 * 项目留痕动作枚举: prj_change_log 的 act 与 daily_report_log 的 action 共用值域单点
 * (act 直存前端 act 逐字)。detail 一律复合现算, 调用点给, 不进枚举。
 * pricing=true 的动作是读侧 logs/pricingLogs「同表异影」分流依据 (契约 §5-B)。
 * 跨域留痕动作 (SETTLE_*) 自 2026-11-07 期2包D 收编: 消费域经项目域窄写窗口留痕,
 * 动作词不再自持裸字符串 (原 SettleConstants.PROJECT_LOG_DRAFT/SUBMIT 同刀退役)。
 */
public enum ProjectLogActionEnum {

    /** 创建项目 */
    CREATE("创建项目"),

    /** 维护项目信息 */
    MAINTAIN("维护项目信息"),

    /** 状态推进 */
    ADVANCE("状态推进"),

    /** 状态逆流转 (已收款 → 执行中, 月度轮回重新执行; 2026-12-18) */
    RECYCLE("状态逆流转"),

    /** 存结算草稿 (settle /create asDraft=true 随单留痕; 期2包D 自 SettleConstants 收编进值域单点) */
    SETTLE_DRAFT("存结算草稿"),

    /** 发起结算申请 (settle /create asDraft=false 随单留痕) */
    SETTLE_SUBMIT("发起结算申请"),

    /** 终止项目 */
    TERMINATE("终止项目"),

    /** 删除项目 (V327 主数据删除审批通过留痕; 原因入 detail) */
    DELETE("删除项目"),

    /** 添加成员 */
    MEMBER_ADD("添加成员"),

    /** 催办 (target=供应商编号, urges 读侧现算依据) */
    URGE("催办"),

    /** 填写日报 (daily_report_log 与 change_log 双写同码) */
    DAILY("填写日报"),

    /** 删除日报 (按天物理删, 2026-11-11; 只走 change_log —— 行已删, daily_report_log 视图按 live 行出, 写了永不可见) */
    DAILY_DEL("删除日报"),

    /** 维护计价明细 (logs 面, 不进 pricingLogs) */
    PRICING_MAINTAIN("维护计价明细"),

    /** 新增供应商 (logs 面; 其价格文本在 detail, act 不分流 pricingLogs) */
    SUPPLIER_ADD("新增供应商"),

    /** 移除供应商挂载 (ADR-0014: 只删计价行, 档案与业务记录保留; 原因入 detail) */
    SUPPLIER_REMOVE("移除供应商"),

    /** 新增供应商价格条目 (价格类) */
    PRICE_ENTRY_ADD("新增供应商价格条目", true),

    /** 新增价格区间 (价格类) */
    PRICE_RANGE_ADD("新增价格区间", true),

    /** 编辑价格区间 (价格类) */
    PRICE_RANGE_EDIT("编辑价格区间", true),

    /** 删除价格区间 (价格类) */
    PRICE_RANGE_DEL("删除价格区间", true),

    /** 挂载基地 (logs 面) */
    BASE_MOUNT("挂载基地"),

    /** 取消挂载基地 (logs 面) */
    BASE_UNMOUNT("取消挂载基地"),

    /** 维护基地执行参考价 (价格类) */
    BASE_PRICE_CHANGE("维护基地执行参考价", true);

    private final String code;
    private final boolean pricing;

    ProjectLogActionEnum(String code) {
        this(code, false);
    }

    ProjectLogActionEnum(String code, boolean pricing) {
        this.code = code;
        this.pricing = pricing;
    }

    public String code() {
        return code;
    }

    /** DB 行 action 反查: 是否价格类动作 (pricingLogs 分流; 未知码 false, 脏数据容忍) */
    public static boolean isPricing(String code) {
        for (ProjectLogActionEnum action : values()) {
            if (action.pricing && action.code.equals(code)) {
                return true;
            }
        }
        return false;
    }
}
