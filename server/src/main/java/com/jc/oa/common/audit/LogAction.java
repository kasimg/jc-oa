package com.jc.oa.common.audit;

import static com.jc.oa.common.base.OaConstants.LOG_ACTION_NO_TEXT;

/**
 * 留痕「动作码 + 文案」配对单源 (收编 ar×3/reim/settle/project 六域同形枚举的
 * code/text/format 样板): 各域枚举 implements 本接口, 文案模板与动态段仍留在域内
 * (与列注释契约逐字, 不上收)。配套 Writer 各写各表, 不在本接口射程。
 */
public interface LogAction {

    /** 动作码 (DB 列值域) */
    String code();

    /** 文案模板 (静态文案零参即原句; null = 无模板, detail 复合现算走域 Writer addRaw) */
    String text();

    /** 文案模板填充 (String.format 语义); 无模板即不支持 format, 防御分支走兜底 500 */
    default String format(Object... args) {
        String tpl = text();
        if (tpl == null) {
            throw new UnsupportedOperationException(
                    String.format(LOG_ACTION_NO_TEXT, this));
        }
        return String.format(tpl, args);
    }
}
