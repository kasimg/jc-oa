package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.fin.ExpErrorCode;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.fin.dto.ExpHookStateView;
import com.jc.oa.fin.dto.ExpNoteMapView;
import com.jc.oa.fin.dto.ExpHookSaveRequest;
import com.jc.oa.fin.dto.ExpMapRemoveRequest;
import com.jc.oa.fin.dto.ExpMapSaveRequest;
import com.jc.oa.fin.entity.CostHookEntity;
import com.jc.oa.fin.entity.ExpNoteMapEntity;
import com.jc.oa.fin.mapper.CostHookLogMapper;
import com.jc.oa.fin.mapper.CostHookMapper;
import com.jc.oa.fin.mapper.ExpNoteMapMapper;
import com.jc.oa.fin.entity.ExpNodeEntity;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.fin.factory.ExpFactory;

/**
 * 支出分类配置写服务 —— /exptree 页另两处写链:
 * 备注映射增删改 与 单据分类挂点保存。
 *
 * <p>映射: 校验五句照前端 {@code checkExpMap} 逐字同句 (备注必填 / 节点必选 / 节点已不在树里 /
 * 只能指末级〔末级按 E 编码判, 见 {@link ExpNodeCodes}〕 / 同备注查重), 备注重复的库侧判据是 uk_exp_note。行 id 用 M+主键 形态,
 * 与 expMap 读键同源。删除无引用闸口 —— 删掉只是少一条补认建议, 不动任何存量行。</p>
 *
 * <p>挂点: 只有 settle / salary 两枚 (V18 ck_cost_hook_key), 指向的节点必须存在且启用。
 * <b>只写差异</b> (前端 {@code hookChanges} 同款: 没变化不提交, 空留痕会被后人当成真口径变更去追);
 * 每改一枚落一行 cost_hook_log (hook_key / from_code / to_code 是 V18 的列形状, 与前端 mock
 * 把两枚并成一行 unshift 略有差, 见契约 §6)。调整只对新计入生效 —— 本服务不碰 cost 存量行
 * (BR-EXP-10)。</p>
 */
@Service
@RequiredArgsConstructor
public class ExpConfigWriteService {

    /** 挂点登记表: key = cost_hook.hook_key, title = 给人看的那半句话 (与前端 COST_HOOKS.t 同字) */
    private record HookDef(String key, String title) {
    }

    private static final List<HookDef> HOOKS = List.of(
            new HookDef(FinConstants.HOOK_SETTLE, FinConstants.HOOK_SETTLE_TITLE),
            new HookDef(FinConstants.HOOK_SALARY, FinConstants.HOOK_SALARY_TITLE));

    private final ExpNoteMapMapper noteMapMapper;
    private final CostHookMapper hookMapper;
    private final CostHookLogMapper hookLogMapper;
    private final SecuritySessionService sessionService;
    private final ExpQueryService query;
    private final ExpFactory factory;

    // ---------- 备注映射 ----------

    /** 新增/编辑合一: id 空 = 新增; 返回整表 (与 expMap 读键同形) */
    @Transactional
    public List<ExpNoteMapView> saveMap(ExpMapSaveRequest req) {
        String note = blankToNull(req.note());
        if (note == null) {
            throw ExpErrorCode.MAP_NOTE_EMPTY.of();
        }
        ExpNodeEntity node = requireMapNode(req.node());
        Long pk = requireMapId(req.id());
        requireFreeNote(note, pk);
        ExpNoteMapEntity row = factory.noteMap(note, node.getId());
        if (pk == null) {
            noteMapMapper.insert(row);
        } else {
            row.setId(pk);
            noteMapMapper.updateById(row);
        }
        return query.noteMapViews();
    }

    /** 删一行映射 (物理删, exp_note_map 无 deleted 列); 编号空或对不上都是「行不在」 */
    @Transactional
    public List<ExpNoteMapView> removeMap(ExpMapRemoveRequest req) {
        Long pk = ExpErrorCode.MAP_NOT_FOUND.require(requireMapId(req.id()));
        noteMapMapper.deleteById(pk);
        return query.noteMapViews();
    }

    /** 映射目标: 必选 → 在树里 → 是末级 (三句逐字照前端) */
    private ExpNodeEntity requireMapNode(String code) {
        String target = blankToNull(code);
        if (target == null) {
            throw ExpErrorCode.MAP_NODE_EMPTY.of();
        }
        ExpNodeEntity node = ExpErrorCode.MAP_NODE_GONE.require(query.byCode(target));
        if (!query.isLeaf(ExpNodeCodes.code(node))) {
            throw ExpErrorCode.MAP_NODE_NOT_LEAF.of(text(node.getName()));
        }
        return node;
    }

    /** 行编号 M1 → 主键; 给了但对不上 = 行不在 (前端拿着别处删掉的 M1 再保存一次不该悄悄建单) */
    private Long requireMapId(String id) {
        String code = blankToNull(id);
        if (code == null) {
            return null;
        }
        Long pk = ExpQueryService.noteMapId(code);
        if (pk == null || noteMapMapper.selectById(pk) == null) {
            throw ExpErrorCode.MAP_NOT_FOUND.of();
        }
        return pk;
    }

    /** 同备注查重 (编辑豁免自身; 库侧 uk_exp_note 兜底) */
    private void requireFreeNote(String note, Long exceptId) {
        LambdaQueryWrapper<ExpNoteMapEntity> wrapper = Wrappers.<ExpNoteMapEntity>lambdaQuery()
                .eq(ExpNoteMapEntity::getNote, note);
        if (exceptId != null) {
            wrapper.ne(ExpNoteMapEntity::getId, exceptId);
        }
        if (noteMapMapper.selectCount(wrapper) > 0) {
            throw ExpErrorCode.MAP_NOTE_DUP.of(note);
        }
    }

    // ---------- 单据分类挂点 ----------

    /** 保存两枚挂点: 先整体校验再写, 只落差异行 + 留痕 (无差异即空操作, 当前状态原样回) */
    @Transactional
    public ExpHookStateView saveHooks(ExpHookSaveRequest req) {
        Map<String, String> next = Map.of(FinConstants.HOOK_SETTLE, text(req.settle()), FinConstants.HOOK_SALARY, text(req.salary()));
        Map<String, ExpNodeEntity> targetOf = new LinkedHashMap<>();
        for (HookDef hook : HOOKS) {
            targetOf.put(hook.key(), requireHookNode(hook, next.get(hook.key())));
        }
        Map<String, String> current = hookCodes();
        String who = operator();
        for (HookDef hook : HOOKS) {
            String from = current.getOrDefault(hook.key(), EMPTY);
            String to = trim(next.get(hook.key()));
            if (to == null || to.equals(from)) {
                continue;
            }
            writeHook(hook, targetOf.get(hook.key()));
            hookLog(hook, from, to, who);
        }
        return query.hookStateView();
    }

    /** 挂点只能指向真实存在且启用的节点 (两句照前端 checkHooks) */
    private ExpNodeEntity requireHookNode(HookDef hook, String code) {
        String target = blankToNull(code);
        if (target == null) {
            throw ExpErrorCode.HOOK_NODE_GONE.of(hook.title(), FinConstants.HOOK_EMPTY);
        }
        ExpNodeEntity node = query.byCode(target);
        if (node == null) {
            throw ExpErrorCode.HOOK_NODE_GONE.of(hook.title(), target);
        }
        if (Boolean.FALSE.equals(node.getEnabled())) {
            throw ExpErrorCode.HOOK_NODE_DISABLED.of(text(node.getName()), hook.title());
        }
        return node;
    }

    /** 挂点当前值: hook_key → E 编码 (库里缺行 → 空串, 由调用方按「从无到有」处理) */
    private Map<String, String> hookCodes() {
        Map<Long, String> codes = query.codesById(query.nodes());
        Map<String, String> out = new LinkedHashMap<>();
        for (HookDef hook : HOOKS) {
            CostHookEntity row = hookMapper.selectById(hook.key());
            out.put(hook.key(), row == null || row.getNodeId() == null
                    ? EMPTY : codes.getOrDefault(row.getNodeId(), EMPTY));
        }
        return out;
    }

    /** 挂点行 upsert (V18 seed 已灌两行, 缺行时补一行) */
    private void writeHook(HookDef hook, ExpNodeEntity target) {
        CostHookEntity existing = hookMapper.selectById(hook.key());
        if (existing == null) {
            hookMapper.insert(factory.costHook(hook.key(), target.getId()));
            return;
        }
        hookMapper.updateById(factory.costHookPatch(hook.key(), target.getId()));
    }

    /** 一行留痕: what = 「结算挂点：全路径 → 全路径」 (与前端 hookChanges 同句) */
    private void hookLog(HookDef hook, String fromCode, String toCode, String who) {
        String what = String.format(FinConstants.FMT_HOOK_LOG, hook.title(), query.pathText(fromCode), query.pathText(toCode));
        hookLogMapper.insert(factory.hookLog(hook.key(), fromCode, toCode, what, who));
    }

    /** 操作人显示名 (会话 nickname, 无会话兜底「系统」保 NOT NULL; BankWriteService 同款口径) */
    private String operator() {
        LoginPrincipal principal = sessionService.current();
        return principal == null ? OaConstants.SYSTEM_NAME : text(principal.nickname());
    }
}
