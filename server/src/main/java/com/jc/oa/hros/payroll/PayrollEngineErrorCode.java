package com.jc.oa.hros.payroll;

import com.jc.oa.common.web.ErrorCode;

/**
 * 薪酬项目组件化刀错误码 (SAL-1113~1123, 2026-11-09; 1120 任务量定稿闸 D 刀追加,
 * 1122 统计列生成闸 薪资统计列刀 V268 追加, 1123 固定值分类闸 基准表格刀;
 * 1128/1129/1130 日报结算闸与锁定前核对 V287 追加): 项目计算类型与配置 / 模板同类型拒重 /
 * 引擎登记缺失。从 PayrollErrorCode 另立独立枚举保 300 行线 (SiErrorCode 拆分先例),
 * 码位顺延参保域 1112。
 */
public enum PayrollEngineErrorCode implements ErrorCode {

    // SAL-1113 (考勤落档闸) 随 V292 整组封账刀退役: 逐人 archive_status 闸由「考勤组×月已封账」
    // 批级前置替代, 码位保留不复用。

    /** 自建项目计算类型不可选 (非码值 / 个税只由系统播种; V283 起考勤折算已退役) */
    ITEM_KIND_INVALID("SAL-1114", "计算类型 {} 不能选（自己建的项目只能选固定值、甲方 v7 细则的五种、超量绩效、入职折算、比例×基数、计时工资或统计(合计)）"),

    /** 系统项目计算类型锁定 (类型 = 系统项目语义本身, 改类型等于换项目) */
    ITEM_KIND_LOCKED("SAL-1115", "系统项目「{}」的计算类型不能改"),

    /** 方向锁 (能力表 lockedCategory; 审批控件 requiredLocked 对应物) */
    ITEM_CATEGORY_LOCKED("SAL-1116", "「{}」类型的项目只能是{}"),

    /** 项目配置不合法 (必绑未选 / 绑定项目不存在 / 不是启用中的固定值应发项目 / 绑了自己) */
    ITEM_CONFIG_INVALID("SAL-1117", "计算配置不对：{}"),

    /** 模板同一引擎类型至多一列 (防同算法重复记账, 如两列事假扣除双扣) */
    TEMPLATE_KIND_DUPLICATE("SAL-1118", "一张工资表里「{}」类型的项目只能放一个，现在有：{}"),

    /** 计算类型无引擎登记 (程序性错误; PayrollEngineRegistryGuardTest 在测试期先拦) */
    CALC_ENGINE_MISSING("SAL-1119", "计算类型「{}」还没接入计算引擎"),

    /** 任务量定稿闸 (D 刀 §6.4): 绑定 kind 9 项目的薪资组, 绑定项目下全部未终止任务当月未点结整批拒 */
    CALC_TASK_NOT_SETTLED("SAL-1120", "{}，先到基地任务点结量"),

    /** 统计列生成闸: 统计项选的源项目不在当月模板列 (或已删) —— 生成期硬拦 (模板保存不拦,
     *  照停用不拦快照现状) */
    STAT_SOURCE_MISSING("SAL-1122",
            "「{}」统计的源项目「{}」不在本月工资表里了（模板里删了或项目已删），请先改模板或调整这个统计项的源项目"),

    /** 固定值分类闸 (D39): 带「按项目带出」配置的固定值项目不能归每月手填 */
    ITEM_FIXED_MODE_INVALID("SAL-1123", "固定值项目「{}」配了按项目带出，不能归「每月手填」"),

    /** 固定值分类码值闸: 只收 1 基准值 / 2 每月手填 */
    ITEM_FIXED_MODE_CODE_INVALID("SAL-1127", "固定值分类 {} 不合法（1 基准值/2 每月手填）"),

    /** 日报结算闸 (V287): 起算月及以后挂 kind 16 列, 该月日报结算未确认整批拒 (列批行名单) */
    CALC_DAILY_SETTLE_UNCONFIRMED("SAL-1128",
            "日报结算还没确认，不能算工资：{}。请先在「考勤 → 日报结算」确认该月结算"),

    /** 日报结算锁定前核对 (V287): 日报扣款列实际值 (覆盖取 origAmount) 与已确认结算合计不一致 */
    MONTHLY_DAILY_SETTLE_MISMATCH("SAL-1129", "日报扣款与已确认的日报结算不一致：{}。请先重算月度单"),

    /** 日报结算锁定前核对 (V287): 该月日报结算未确认 */
    MONTHLY_DAILY_SETTLE_UNCONFIRMED("SAL-1130", "该月日报结算未确认，请先确认日报结算后再锁定");

    private final String code;
    private final String message;

    PayrollEngineErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
