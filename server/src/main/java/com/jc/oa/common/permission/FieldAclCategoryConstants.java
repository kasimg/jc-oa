package com.jc.oa.common.permission;

/**
 * 字段 ACL 二级分类常量 (bootstrap退役计划 §七 Q-3, B1b 起): {@code @Masked.category()} 的
 * 全局值域 —— 纯归堆/筛选**不带权限语义**, 跨模块复用一套, 只增不改值。
 *
 * <p>一级分类 = 模块 (readKey 已是); 二级 = 模块内细分, 配置面按「模块 + 二级分类 + 搜索」筛
 * (FA5 SysFieldAclPanel 分组/下拉, 前端镜像标签 web/src/data/sysadmin.ts FIELD_CATEGORY_LABELS,
 * 两边一一对应改一处必改另一处)。</p>
 *
 * <p>SYSTEM 是 Q-1「能力不强制」唯一例外: 主键/编号/时间是渲染骨架不是业务信息 ——
 * 登记默认折算 VISIBLE (FieldAclRules) 且写侧拒绝建覆盖 (SYS-0115), 配置面灰显。</p>
 */
public final class FieldAclCategoryConstants {

    /** 金额 (amount/balance/ap/ar/price 等钱数; 登记默认态由各格注解自定, 分类不参与判定) */
    public static final String MONEY = "money";
    public static final String MONEY_LABEL = "金额";

    /** 身份 (客户/供应商真名等主体名; MASK 降级换代号的那些) */
    public static final String IDENTITY = "identity";
    public static final String IDENTITY_LABEL = "身份";

    /** 联系 (电话/联系人/地址等触达信息) */
    public static final String CONTACT = "contact";
    public static final String CONTACT_LABEL = "联系";

    /** 业务内容 (状态/条款/明细等业务语义字段) */
    public static final String BIZ = "biz";
    public static final String BIZ_LABEL = "业务内容";

    /** 备注 (note/remark 等自由文本) */
    public static final String NOTE = "note";
    public static final String NOTE_LABEL = "备注";

    /** 系统键 (主键/编号/时间戳; 登记默认 VISIBLE 且锁定, SYS-0115) */
    public static final String SYSTEM = "system";
    public static final String SYSTEM_LABEL = "系统键";

    private FieldAclCategoryConstants() {
    }
}
