package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.fin.ExpErrorCode;
import com.jc.oa.fin.entity.ExpNodeEntity;
import java.util.Comparator;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.common.base.OaTexts;

/**
 * 支出分类 E 编码的层级代数 —— 本域父子关系的<b>唯一判据</b>。
 *
 * <p>为什么不用 exp_node.parent_id: V18 灌入孙级那一句写成
 * {@code ('E3-2-1', (SELECT id FROM exp_node WHERE code='E3-2'), '电费')}, 而同一 INSERT 语句内的子查询
 * 只看得到语句开始时的快照, 取不到同语句刚插入的 E3-2 → 库里<b>电费 / 水费的 parent_id 是空的</b>
 * (谁读 parent_id 就把它们当一级节点, 水电还像是末级)。E 编码本身已经把层级写全了
 * (父编码 = 去掉末段), 前端 mock、服务端发号、报销定档与流水分类也都是按编码在用, 所以读写两侧统一按编码算;
 * parent_id 只在新增/移动时照旧写入。历史孤儿行已由 V224 按 code 挂回 E3-2 (2026-11-07 拍板),
 * 库侧 uk_exp_node_sibling 仍按 parent_id 判组, 与编码判据的错位窗口由 {@link ExpErrorCode#DUP_UKS}
 * 折成 EXP-0003 同句人话兜底。</p>
 */
public final class ExpNodeCodes {

    /** 同层排序: 按编码逐段取数值 (E9 在 E5 之后、E10 在 E9 之后 —— 字面序会把 E10 甩到 E5 前面) */
    public static final Comparator<ExpNodeEntity> BY_CODE =
            (a, b) -> compare(code(a), code(b));

    private ExpNodeCodes() {
    }

    /** 行的 E 编码 (null 安全, 去空白) */
    public static String code(ExpNodeEntity node) {
        return node == null || node.getCode() == null ? EMPTY : OaTexts.trim(node.getCode());
    }

    /** 父编码 = 去掉末段 (E3-2-1 → E3-2; E3 / E9 → 空串即一级) */
    public static String parentOf(String code) {
        String trimmed = code == null ? EMPTY : OaTexts.trim(code);
        int cut = trimmed.lastIndexOf('-');
        return cut < 0 ? EMPTY : trimmed.substring(0, cut);
    }

    /** 编码逐段比; 段内是数字的按数值比, 脏编码退回字面序, 前缀相同者短的在前 */
    public static int compare(String a, String b) {
        String[] xs = a.split(FinConstants.SEP_DASH);
        String[] ys = b.split(FinConstants.SEP_DASH);
        for (int i = 0; i < Math.min(xs.length, ys.length); i++) {
            int c = compareSegment(xs[i], ys[i]);
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(xs.length, ys.length);
    }

    private static int compareSegment(String x, String y) {
        Long nx = numericTail(x);
        Long ny = numericTail(y);
        return nx != null && ny != null ? Long.compare(nx, ny) : x.compareTo(y);
    }

    /** 去掉段首 E 后是纯数字 → 数值; 否则 null (走字面序) */
    private static Long numericTail(String segment) {
        String digits = segment.startsWith(FinConstants.NODE_PREFIX) ? segment.substring(1) : segment;
        return OaTexts.longOr(digits, null);
    }
}
