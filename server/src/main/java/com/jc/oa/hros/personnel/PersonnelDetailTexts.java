package com.jc.oa.hros.personnel;

/**
 * 员工明细层 (教育/工作经历/紧急联系人/家庭成员/附件) 路径、参数与默认值单源。
 * 键序与文案留给 view/enum, 本类只收路径与结构性字面量 (红线 C21)。
 */
public final class PersonnelDetailTexts {

    public static final String PATH_FULL_DETAIL = "/full-detail";
    public static final String PATH_EDUCATION_SAVE = "/education/save";
    public static final String PATH_EDUCATION_DELETE = "/education/delete";
    public static final String PATH_WORK_EXP_SAVE = "/work-exp/save";
    public static final String PATH_WORK_EXP_DELETE = "/work-exp/delete";
    public static final String PATH_EMERGENCY_SAVE = "/emergency/save";
    public static final String PATH_EMERGENCY_DELETE = "/emergency/delete";
    public static final String PATH_FAMILY_SAVE = "/family/save";
    public static final String PATH_FAMILY_DELETE = "/family/delete";
    public static final String PATH_ATTACHMENT_ADD = "/attachment/add";
    public static final String PATH_ATTACHMENT_DELETE = "/attachment/delete";
    public static final String PATH_ACCOUNT_BIND = "/account/bind";
    public static final String PATH_ACCOUNT_UNBIND = "/account/unbind";
    public static final String PATH_ACCOUNT_CANDIDATES = "/account/candidates";

    /** 候选账号一次拉取上限 (未关联账号量级演示级, 不分页) */
    public static final int ACCOUNT_CANDIDATE_LIMIT = 200;

    /** 账号反查 mapper @Param 名 */
    public static final String PARAM_LIMIT = "limit";
    public static final String PARAM_USER_ID = "userId";

    /** 附件相对路径必须落本域 FileStore 前缀, 禁借元数据表指向别域文件 */
    public static final String ATTACHMENT_PATH_PREFIX = "personnel/";

    /** 新行排序位 = 现有行数 (0 起), 保证详情按录入序展示 */
    public static final int DEFAULT_SORT_NO = 0;

    /** 详情合同摘要一次取满上限 (单员工合同数远小于此) */
    public static final long DETAIL_CONTRACT_LIMIT = 200L;

    private PersonnelDetailTexts() {
    }
}
