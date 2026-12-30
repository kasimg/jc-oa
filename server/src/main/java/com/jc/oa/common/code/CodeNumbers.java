package com.jc.oa.common.code;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import java.util.Collection;
import com.jc.oa.common.code.CodeConstants;

/**
 * 「前缀 + 零填充序号」型业务单号的唯一算法 (OPT-B2)。
 *
 * <p>搬进来之前 SA-YYMM-NNN / UG-NNN / AR-yymm-NN / 销项发票号 四处各抄一遍同一套
 * 「扫前缀 → 取序号尾巴最大值 → +1 → 补零」，抄写会漂 (宽度与脏档判定各写各的)。
 * 现在四处都调本类，只保留各域自己的前缀与查询。</p>
 *
 * <p>口径 (与 SRC {@code RowsController.leadingInt} 同，0924-01 第 19 条；
 * 相比本类初版的「后缀必须全是数字」是行为变更，不是纯搬移):</p>
 * <ul>
 * <li>尾巴取<b>前导数字</b>、最多 9 位 —— {@code 001 → 1}、{@code 012-B → 12}；
 * 非数字起头 (含空尾巴) 当 0。整段判「全是数字」会把带后缀的派生号当 0 算，
 * SRC 撞号缺陷的形状是：某月只有补结算单 {@code SB-2612-001-B} 时又发出
 * {@code SB-2612-001}，前端补上 {@code -B} 正好撞上那张已存在的单；</li>
 * <li>无命中 → 1；9 位上限既是脏档护栏，也让 {@code parseInt} 撑不爆 (发号不许 500)；</li>
 * <li>本类不碰数据库：已用号由调用方按前缀查出来传进来 (同 OPT-09/OPT-13 定的
 * 「biz/纯函数 + 数据由调用方注入」分层，可脱离 Spring 单测)。</li>
 * </ul>
 */
public final class CodeNumbers {

    private CodeNumbers() {
    }

    /**
     * 前缀下的下一个号。
     *
     * @param prefix 完整前缀 (含结尾分隔符，如 {@code SA-2609-}、{@code 25********})
     * @param width 序号零填充宽度 (1 = 不补零)
     * @param used 该前缀下已用的号，由调用方从库里扫
     */
    public static String next(String prefix, int width, Collection<String> used) {
        return prefix + OaTexts.pad(maxSuffix(prefix, used) + 1, width);
    }

    /** 前缀命中号的最大序号尾巴前导数字 (最多 9 位); 尾巴非数字起头或没有尾巴都算 0 */
    public static int maxSuffix(String prefix, Collection<String> used) {
        int max = 0;
        for (String code : used) {
            if (code == null || !code.startsWith(prefix)) {
                continue;
            }
            String tail = code.substring(prefix.length());
            int digits = 0;
            while (digits < tail.length() && digits < 9 && Character.isDigit(tail.charAt(digits))) {
                digits++;
            }
            if (digits > 0) {
                max = Math.max(max, Integer.parseInt(tail.substring(0, digits)));
            }
        }
        return max;
    }

    /**
     * "2026-09" / "202609" → 后 4 位 {@code 2609} (月内前缀用)。
     * 不足 4 位原样返回、null 归空串 —— 坏月份不该把发号打崩。
     */
    public static String monthCode(String month) {
        String raw = month == null ? EMPTY : month.replace(CodeConstants.SEP_DASH, EMPTY);
        return raw.length() >= 4 ? raw.substring(raw.length() - 4) : raw;
    }
}
