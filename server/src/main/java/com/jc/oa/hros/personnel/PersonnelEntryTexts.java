package com.jc.oa.hros.personnel;

/**
 * 入职入口层文案单源 (红线 C21): 待入职池批量动作 tips 与逐行错误。
 */
public final class PersonnelEntryTexts {

    /** 放弃入职 tips */
    public static final String TIP_GIVE_UP = "放弃入职完成";

    /** 待入职记录删除 tips */
    public static final String TIP_INTENT_DELETE = "待入职记录已删除";

    /** 批量确认入职全失败时的 tips */
    public static final String TIP_BULK_CONFIRM_EMPTY = "没有可确认入职的待入职记录";

    private PersonnelEntryTexts() {
    }
}
