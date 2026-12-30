package com.jc.oa.hros.personnel;

/**
 * 人事异动台账文案单源 (红线 C21): 数据资产列 / 导出表头与文件名。
 * 列口径照目标形态 (p22~p24): 四页签各一套表头, 导出与列表同构。
 */
public final class PersonnelLedgerTexts {

    // ==== 数据资产列 (离职页签; 行政资产在用计数, 只读联动) ====
    public static final String ASSET_COUNT_FMT = "%d 项资产";
    public static final String ASSET_NONE = "无资产";

    // ==== 导出表头 (四页签) ====
    public static final String COL_NAME = "姓名";
    public static final String COL_OPERATOR = "操作者";
    public static final String COL_LEADER = "直属上级";

    public static final String[] ENTRY_HEADERS = {COL_NAME, "确认入职日期", "入职时部门", "入职时职位",
        "入职时职级", COL_LEADER, COL_OPERATOR};
    public static final String[] FORMAL_HEADERS = {COL_NAME, "转正日期", "试用期", "转正时部门",
        "转正时职位", "转正时职级", COL_LEADER, "转正备注", COL_OPERATOR};
    public static final String[] CHANGE_HEADERS = {COL_NAME, "调动类型", "生效日期", "调动后部门",
        "调动前部门", "调动后职位", "调动前职位", "调动后职级", "调动前职级", "调动后上级"};
    public static final String[] LEAVE_HEADERS = {COL_NAME, "离职日期", "离职类型", "离职原因",
        "离职备注", "离职时部门", "离职时职位", "离职时职级", COL_LEADER, "数据资产"};

    // ==== 导出文件名 / 页签名 ====
    public static final String EXPORT_NAME = "%s企业-异动记录导出_%s.xlsx";
    public static final String SHEET_ENTRY = "入职记录";
    public static final String SHEET_FORMAL = "转正记录";
    public static final String SHEET_CHANGE = "调动记录";
    public static final String SHEET_LEAVE = "离职记录";

    private PersonnelLedgerTexts() {
    }
}
