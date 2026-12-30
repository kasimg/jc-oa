package com.jc.oa.fin.factory;

import com.jc.oa.fin.entity.CostHookLogEntity;
import com.jc.oa.fin.entity.CostHookEntity;
import com.jc.oa.fin.entity.ExpNoteMapEntity;
import com.jc.oa.fin.entity.ExpNodeEntity;
import org.springframework.stereotype.Component;

/**
 * 支出分类域实体初始化出口): 备注映射/成本挂点/树节点的「造行」单点 (含 patch 载体)。
 * 纯 setter 填充, 无依赖; 发号 (E 编码) 依赖树查询链, 留在 ExpTreeWriteService。
 */
@Component
public class ExpFactory {

    /** 备注映射行 (新增插入与编辑整表覆盖共用) */
    public ExpNoteMapEntity noteMap(String note, long nodeId) {
        ExpNoteMapEntity row = new ExpNoteMapEntity();
        row.setNote(note);
        row.setNodeId(nodeId);
        return row;
    }

    /** 成本挂点行 (V18 seed 缺行时补) */
    public CostHookEntity costHook(String hookKey, long nodeId) {
        CostHookEntity row = new CostHookEntity();
        row.setHookKey(hookKey);
        row.setNodeId(nodeId);
        return row;
    }

    /** 成本挂点覆写 patch (hook_key 即主键) */
    public CostHookEntity costHookPatch(String hookKey, long nodeId) {
        CostHookEntity patch = new CostHookEntity();
        patch.setHookKey(hookKey);
        patch.setNodeId(nodeId);
        return patch;
    }

    /** 挂点留痕一行: what = 「结算挂点：全路径 → 全路径」 (与前端 hookChanges 同句) */
    public CostHookLogEntity hookLog(String hookKey, String fromCode, String toCode, String what, String who) {
        CostHookLogEntity log = new CostHookLogEntity();
        log.setHookKey(hookKey);
        log.setFromCode(fromCode);
        log.setToCode(toCode);
        log.setWhat(what);
        log.setOperatorName(who);
        return log;
    }

    /** 树节点新行: E 编码服务端发号, 新节点启用非系统 */
    public ExpNodeEntity node(String code, Long parentId, String name) {
        ExpNodeEntity row = new ExpNodeEntity();
        row.setCode(code);
        row.setParentId(parentId);
        row.setName(name);
        row.setEnabled(true);
        row.setIsSystem(false);
        return row;
    }

    /** 节点改名 patch (E 编码不变) */
    public ExpNodeEntity nodePatch(long id, String name) {
        ExpNodeEntity patch = new ExpNodeEntity();
        patch.setId(id);
        patch.setName(name);
        return patch;
    }
}
