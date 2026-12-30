package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.common.web.ErrorCode;
import com.jc.oa.fin.ExpErrorCode;
import com.jc.oa.fin.dto.ExpNodeView;
import com.jc.oa.fin.dto.ExpNodeAddRequest;
import com.jc.oa.fin.dto.ExpNodeRemoveRequest;
import com.jc.oa.fin.dto.ExpNodeRenameRequest;
import com.jc.oa.fin.mapper.ExpRefMapper;
import com.jc.oa.fin.entity.ExpNodeEntity;
import com.jc.oa.fin.mapper.ExpNodeMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.text;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.fin.factory.ExpFactory;

/**
 * 支出分类树写服务 —— /exptree 页「加子项 / 改名 / 删除」三处落库。
 *
 * <p>四条口径: ① <b>E 编码由服务端发号</b> —— 编码是前端消费的主键 (报销定档 node、流水细目、
 * 台账 code 三处同源), 不能让前端自造 (mock 轨的 EX… 只活在本地数组, 换水即对不上); 规则照 V18
 * 灌入样式: 一级 = E + (现存最大一级号 + 1), 子级 = 父编码 + '-' + (同父最大尾号 + 1)。
 * ② 层级与「有没有子节点」一律按 E 编码算 (见 {@link ExpNodeCodes}),
 * 删除闸口其余三查走库 (备注映射 / 银行流水 / 报销单), 判据与顺序照前端 {@code expDeleteBlock}, 拦截语逐字同句; 成本台账 cost 不单独设闸 (理由见 {@link ExpRefMapper})。
 * ③ exp_node 无 deleted 列 → 删除即物理摘行, 与前端「只有空叶子才能删」同语义。
 * ④ 写后返回<b>整棵新树</b> (与 expTree 读键逐键同形) —— 一次新增会牵动派生视图
 * (REIM_EXP_TREE / EXP_TOP_NODES) 的全路径文本, 前端整键原地覆写比拼单行更不易漂。</p>
 */
@Service
@RequiredArgsConstructor
public class ExpTreeWriteService {

    private final ExpNodeMapper nodeMapper;
    private final ExpRefMapper refMapper;
    private final ExpQueryService query;
    private final ExpFactory factory;

    /** 新增节点 (pid 空 = 一级); 同层重名拒 EXP-0003, 并发窗撞库侧唯一折同句 (DUP_UKS) */
    @Transactional
    public List<ExpNodeView> add(ExpNodeAddRequest req) {
        String name = requireName(req.name());
        ExpNodeEntity parent = requireParent(req.pid());
        String parentCode = parent == null ? EMPTY : ExpNodeCodes.code(parent);
        requireFreeSibling(parentCode, name, EMPTY);
        DupKeyGuard.guard(() -> nodeMapper.insert(factory.node(nextCode(parentCode),
                parent == null ? null : parent.getId(), name)), ExpErrorCode.DUP_UKS);
        return query.treeViews();
    }

    /** 改名 (E 编码不变): sys 条目拒 EXP-0004, 同层重名拒 EXP-0003, 并发窗撞库侧唯一折同句 */
    @Transactional
    public List<ExpNodeView> rename(ExpNodeRenameRequest req) {
        ExpNodeEntity node = requireNode(req.id());
        requireNotSystem(node);
        String name = requireName(req.name());
        requireFreeSibling(ExpNodeCodes.parentOf(ExpNodeCodes.code(node)), name, ExpNodeCodes.code(node));
        DupKeyGuard.guard(() -> nodeMapper.updateById(factory.nodePatch(node.getId(), name)),
                ExpErrorCode.DUP_UKS);
        return query.treeViews();
    }

    /** 删除空叶: 引用闸口逐条拦 (EXP-0004/0005/0006/0007/0008), 干净叶物理摘行 */
    @Transactional
    public List<ExpNodeView> remove(ExpNodeRemoveRequest req) {
        ExpNodeEntity node = requireNode(req.id());
        ErrorCode block = removeBlock(node);
        if (block == ExpErrorCode.SYS_LOCKED) {
            throw ExpErrorCode.SYS_LOCKED.of(text(node.getName()));
        }
        if (block != null) {
            throw new BizException(block);
        }
        nodeMapper.deleteById(node.getId());
        return query.treeViews();
    }

    // ---------- 闸口 ----------

    /** 返回拦得住的那枚错误码, null = 放行 (顺序照前端 expDeleteBlock) */
    private ErrorCode removeBlock(ExpNodeEntity node) {
        if (Boolean.TRUE.equals(node.getIsSystem())) {
            return ExpErrorCode.SYS_LOCKED;
        }
        if (!query.isLeaf(ExpNodeCodes.code(node))) {
            return ExpErrorCode.HAS_CHILDREN;
        }
        long id = node.getId();
        if (refMapper.countNoteMap(id) > 0) {
            return ExpErrorCode.MAPPED;
        }
        if (refMapper.countFlow(id) > 0) {
            return ExpErrorCode.FLOW_USED;
        }
        if (refMapper.existsReim(id)) {
            return ExpErrorCode.REIM_USED;
        }
        return null;
    }

    private ExpNodeEntity requireNode(String code) {
        return ExpErrorCode.NODE_NOT_FOUND.require(query.byCode(code));
    }

    private ExpNodeEntity requireParent(String pid) {
        String parentCode = blankToNull(pid);
        if (parentCode == null) {
            return null;
        }
        return requireNode(parentCode);
    }

    private void requireNotSystem(ExpNodeEntity node) {
        if (Boolean.TRUE.equals(node.getIsSystem())) {
            throw ExpErrorCode.SYS_LOCKED.of(text(node.getName()));
        }
    }

    private String requireName(String raw) {
        String name = blankToNull(raw);
        if (name == null) {
            throw ExpErrorCode.NAME_EMPTY.of();
        }
        return name;
    }

    /** 同层重名 (判据按 E 编码的父编码, 与库侧 uk_exp_node_sibling 同义但在编码空间算) */
    private void requireFreeSibling(String parentCode, String name, String exceptCode) {
        for (ExpNodeEntity sib : query.directChildren(parentCode)) {
            String code = ExpNodeCodes.code(sib);
            if (name.equals(text(sib.getName())) && !code.equals(exceptCode)) {
                throw ExpErrorCode.SIBLING_DUP.of();
            }
        }
    }

    // ---------- 发号 ----------

    /** 新编码: 一级取 max(E 尾号) + 1; 子级取父编码末段 +1 (E3 下的 E3-2-1 是孙级, 不占 E3 的号) */
    private String nextCode(String parentCode) {
        int max = 0;
        for (ExpNodeEntity child : query.directChildren(parentCode)) {
            max = Math.max(max, tailOf(ExpNodeCodes.code(child)));
        }
        return parentCode.isEmpty() ? FinConstants.NODE_PREFIX + (max + 1) : parentCode + FinConstants.SEP_DASH + (max + 1);
    }

    /** 编码末段数字 (E3-2-1 → 1, E9 → 9, 非数字 → 0) */
    private static int tailOf(String code) {
        String tail = code.contains(FinConstants.SEP_DASH) ? code.substring(code.lastIndexOf(FinConstants.SEP_DASH) + 1) : code;
        String digits = tail.startsWith(FinConstants.NODE_PREFIX) ? tail.substring(1) : tail;
        return OaTexts.intOr(digits, 0);
    }
}
