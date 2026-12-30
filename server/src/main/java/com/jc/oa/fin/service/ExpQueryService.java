package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.fin.dto.ExpHookLogView;
import com.jc.oa.fin.dto.ExpHookStateView;
import com.jc.oa.fin.dto.ExpNodeView;
import com.jc.oa.fin.dto.ExpNoteMapView;
import com.jc.oa.fin.entity.CostHookLogEntity;
import com.jc.oa.fin.entity.CostHookEntity;
import com.jc.oa.fin.entity.ExpNoteMapEntity;
import com.jc.oa.fin.mapper.CostHookLogMapper;
import com.jc.oa.fin.mapper.CostHookMapper;
import com.jc.oa.fin.mapper.ExpNoteMapMapper;
import com.jc.oa.fin.entity.ExpNodeEntity;
import com.jc.oa.fin.mapper.ExpNodeMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.common.base.OaTexts.text;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.fin.mapping.FinMapping;
import com.jc.oa.common.base.OaTexts;

/**
 * 支出分类读服务 —— bootstrap 三读键 expTree / expMap / costHook 的唯一生产者
 * (契约 docs/api-contracts/fin.md §1), 写端点的写后回读也走本类, 保证返回体与读键逐键同形。
 *
 * <p>形状三条: ① expTree 的 id/pid 用 <b>E 编码</b> (前端 EXP_TREE 就以编码为主键, 报销定档、
 * 流水细目、台账 code 三处同源), 数组按<b>深度优先</b>出 —— 与前端 mock 与派生视图
 * REIM_EXP_TREE 的顺序逐字同, 报销定档下拉不因换水而换序; ② expMap 的 node 同样给编码;
 * ③ costHook 是「状态 + 留痕」的复合键 (不是数组), 挂点只有 settle / salary 两枚。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ExpQueryService {

    /** 挂点留痕时间显示格式 (与前端 mock 的 toISOString.slice(0,16) 同宽) */

    /** 留痕最多回灌条数 (前端只展示前 6 条, 全表倒序取 20 足够且不撑快照) */
    private static final int LOG_LIMIT = 20;

    private final ExpNodeMapper nodeMapper;
    private final ExpNoteMapMapper noteMapMapper;
    private final CostHookMapper hookMapper;
    private final CostHookLogMapper hookLogMapper;

    // ---------- 键 1: expTree ----------

    /**
     * bootstrap 用: 分类树全量, <b>深度优先</b> (先父后子, 同层按 E 编码末段数字升序) ——
     * 展平后的数组序与前端 mock 及派生视图 REIM_EXP_TREE 逐字同, 报销定档下拉不因换水换序。
     * 层级判据见 {@link ExpNodeCodes} (按编码算父级, 不读 parent_id)。
     */
    public List<Map<String, Object>> tree() {
        return treeViews().stream().map(FinMapping::toMap).toList();
    }

    /** 分类树展平数组 (单一事实源; tree 的 Map 版只做 bootstrap 同形桥) */
    public List<ExpNodeView> treeViews() {
        List<ExpNodeEntity> all = nodes();
        Map<String, ExpNodeEntity> byCode = new LinkedHashMap<>();
        for (ExpNodeEntity n : all) {
            byCode.put(ExpNodeCodes.code(n), n);
        }
        Map<String, List<ExpNodeEntity>> childOf = new LinkedHashMap<>();
        List<ExpNodeEntity> roots = new ArrayList<>();
        for (ExpNodeEntity n : all) {
            String parent = ExpNodeCodes.parentOf(ExpNodeCodes.code(n));
            // 编码指不到父节点的 (一级, 或脏编码) 作一级出, 不静默丢行
            if (parent.isEmpty() || !byCode.containsKey(parent)) {
                roots.add(n);
            } else {
                childOf.computeIfAbsent(parent, k -> new ArrayList<>()).add(n);
            }
        }
        roots.sort(ExpNodeCodes.BY_CODE);
        childOf.values().forEach(branch -> branch.sort(ExpNodeCodes.BY_CODE));
        List<ExpNodeView> out = new ArrayList<>();
        for (ExpNodeEntity r : roots) {
            appendBranch(out, r, EMPTY, childOf);
        }
        return out;
    }

    /** 一支的递归出桩 (编码层级天然无环: 父编码总比子编码短; guard 只兜脏数据) */
    private void appendBranch(List<ExpNodeView> out, ExpNodeEntity n, String parentCode,
            Map<String, List<ExpNodeEntity>> childOf) {
        if (out.size() > 500) {
            return;
        }
        String code = ExpNodeCodes.code(n);
        out.add(nodeRow(n, code, parentCode));
        for (ExpNodeEntity c : childOf.getOrDefault(code, List.of())) {
            appendBranch(out, c, code, childOf);
        }
    }

    /** 单行节点组装 (写端点回读共用): sys/enabled 恒出布尔 */
    public ExpNodeView nodeRow(ExpNodeEntity n, String code, String parentCode) {
        return new ExpNodeView(code, text(parentCode), text(n.getName()),
                Boolean.TRUE.equals(n.getIsSystem()), !Boolean.FALSE.equals(n.getEnabled()));
    }

    // ---------- 键 2: expMap ----------

    /**
     * bootstrap 用: 备注映射全量, id ASC。行序只保证「按主键稳定」—— V18 的 seed 是 VALUES
     * JOIN exp_node 灌出来的, 落库序不由本仓保证, 故 M1 不等于「工资」那条; 前端只按 note 定位,
     * 编号仅用于编辑与删除的回传。
     */
    public List<Map<String, Object>> noteMap() {
        return noteMapViews().stream().map(FinMapping::toMap).toList();
    }

    /** 备注映射全量 (单一事实源; noteMap 的 Map 版只做 bootstrap 同形桥) */
    public List<ExpNoteMapView> noteMapViews() {
        Map<Long, String> codes = codesById(nodes());
        return noteMapMapper.selectList(Wrappers.<ExpNoteMapEntity>lambdaQuery()
                        .orderByAsc(ExpNoteMapEntity::getId))
                .stream().map(m -> noteMapRow(m, codes)).toList();
    }

    /** 单行映射组装 (写端点回读共用): id 给 M+主键 形态, node 给 E 编码 */
    public ExpNoteMapView noteMapRow(ExpNoteMapEntity m, Map<Long, String> codes) {
        return new ExpNoteMapView(noteMapCode(m.getId()), text(m.getNote()),
                m.getNodeId() == null ? EMPTY : codes.getOrDefault(m.getNodeId(), EMPTY));
    }

    // ---------- 键 3: costHook ----------

    /**
     * bootstrap 用: 挂点状态 + 调整留痕 (复合键)。两枚挂点恒出键, 库里缺行出空串
     * (前端 {@code costHooks} 对空值回落默认挂点, 未重放 seed 也不塌)。
     */
    /** 挂点状态 record 版 (单一事实源; saveHooks 写端点回读共用) */
    public ExpHookStateView hookStateView() {
        Map<Long, String> codes = codesById(nodes());
        String settle = hookCodeOf(codes, FinConstants.HOOK_SETTLE);
        String salary = hookCodeOf(codes, FinConstants.HOOK_SALARY);
        return new ExpHookStateView(settle, salary, hookLogs());
    }

    /** costHook bootstrap 键 (hookStateView 的 Map 版同形桥, 与 tree/noteMap 同列) */
    public Map<String, Object> hookState() {
        return FinMapping.toMap(hookStateView());
    }

    /** 挂点键值 (缺行/未挂出空串, 前端 costHooks 对空值回落默认挂点) */
    private String hookCodeOf(Map<Long, String> codes, String key) {
        CostHookEntity row = hookMapper.selectById(key);
        return row == null || row.getNodeId() == null ? EMPTY : codes.getOrDefault(row.getNodeId(), EMPTY);
    }

    /** 留痕倒序 (新在前), 单条 {what, at, who} —— 与前端 ExpHookLog 逐键同 */
    private List<ExpHookLogView> hookLogs() {
        return hookLogMapper.selectList(Wrappers.<CostHookLogEntity>lambdaQuery()
                        .orderByDesc(CostHookLogEntity::getId).last(OaConstants.SQL_LIMIT + LOG_LIMIT))
                .stream().map(l -> new ExpHookLogView(text(l.getWhat()),
                        l.getCreatedAt() == null ? EMPTY : OaTime.MINUTE.format(l.getCreatedAt()),
                        text(l.getOperatorName())))
                .toList();
    }

    // ---------- 共用件 (写服务亦消费) ----------

    /** 全量节点, id ASC (= V18 灌入序: 六个一级在前, 子级按父序在后) */
    public List<ExpNodeEntity> nodes() {
        return nodeMapper.selectList(Wrappers.<ExpNodeEntity>lambdaQuery().orderByAsc(ExpNodeEntity::getId));
    }

    /** 按 E 编码取节点 (对不上出 null, 由调用方决定拒绝文案) */
    public ExpNodeEntity byCode(String code) {
        String trimmed = OaTexts.trim(code);
        if (trimmed.isEmpty()) {
            return null;
        }
        return nodeMapper.selectOne(Wrappers.<ExpNodeEntity>lambdaQuery()
                .eq(ExpNodeEntity::getCode, trimmed).orderByAsc(ExpNodeEntity::getId).last(OaConstants.SQL_LIMIT_ONE));
    }

    /** id → E 编码索引 */
    public Map<Long, String> codesById(List<ExpNodeEntity> all) {
        Map<Long, String> out = new LinkedHashMap<>();
        for (ExpNodeEntity n : all) {
            out.put(n.getId(), text(n.getCode()));
        }
        return out;
    }

    /**
     * 某编码下的<b>直接</b>子节点 (parentCode 传空串 = 取一级节点)。
     * 末级判定、同层重名判定、发号三处共用, 别再另写一份按 parent_id 的判据。
     */
    public List<ExpNodeEntity> directChildren(String parentCode) {
        String key = OaTexts.trim(parentCode);
        List<ExpNodeEntity> out = new ArrayList<>();
        for (ExpNodeEntity n : nodes()) {
            if (key.equals(ExpNodeCodes.parentOf(ExpNodeCodes.code(n)))) {
                out.add(n);
            }
        }
        return out;
    }

    /** 是不是末级 (没有以它为父编码的节点) */
    public boolean isLeaf(String code) {
        return directChildren(code).isEmpty();
    }

    /** E 编码 → 全路径文本 (「生产成本-管理成本 / 水电 / 电费」); 取不到回「—」 (前端 expPathText 同口径) */
    public String pathText(String code) {
        Map<String, ExpNodeEntity> byCode = new LinkedHashMap<>();
        for (ExpNodeEntity n : nodes()) {
            byCode.put(ExpNodeCodes.code(n), n);
        }
        List<String> names = new ArrayList<>();
        String cursor = OaTexts.trim(code);
        int guard = 0;
        while (!cursor.isEmpty() && guard++ < 20) {
            ExpNodeEntity node = byCode.get(cursor);
            if (node == null) {
                break;
            }
            names.add(0, text(node.getName()));
            cursor = ExpNodeCodes.parentOf(cursor);
        }
        return names.isEmpty() ? OaConstants.DASH : String.join(FinConstants.SEP_SLASH, names);
    }

    /** exp_note_map.id → 前端行编号 M1 形态 (与 mock 种子 M1…M10 同形) */
    public static String noteMapCode(long id) {
        return FinConstants.ROW_PREFIX_NOTE_MAP + id;
    }

    /** 前端行编号 M1 → 主键 (非 M 前缀/非数字一律 null, 由调用方判「不存在」) */
    public static Long noteMapId(String code) {
        String trimmed = OaTexts.trim(code);
        if (!trimmed.startsWith(FinConstants.ROW_PREFIX_NOTE_MAP)) {
            return null;
        }
        return OaTexts.longOr(trimmed.substring(1), null);
    }
}
