package com.jc.oa.kbfile.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.kbfile.dto.KbDirView;
import com.jc.oa.kbfile.entity.KbDirEntity;
import com.jc.oa.kbfile.entity.KbDirFileEntity;
import com.jc.oa.kbfile.mapper.KbDirFileMapper;
import com.jc.oa.kbfile.mapper.KbDirMapper;
import com.jc.oa.kbfile.mapper.KbFileUserRefMapper;
import com.jc.oa.kbfile.mapping.KbDirMapping;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 公司资料树读服务 (GET /api/kbfiletree 单源, 任务计划 2026-12-16 S1): 全量目录行含 files 装配。
 * 写端点的写后回读也走本类, 保证返回体与读键逐字同形 (照 ExpQueryService 先例)。
 * 分页不设 —— 域读端点全量行出壳、前端翻页是本仓惯例; 行裁/fieldAcl 归 ReadGate, 本服务不叠权限判定。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class KbTreeQueryService {

    private final KbDirMapper dirMapper;
    private final KbDirFileMapper fileMapper;
    private final KbDirLockService lockService;
    private final KbFileUserRefMapper userRefMapper;

    /** 整树行集: 目录 id asc (创建序), 文件按 dirId 分组挂所属目录 (S2 文件链已接, live 行真查);
     *  2026-12-17 追加: 锁态 (KbDirLockService 单源, locked 目录 files 截断空数组) + 创建人/上传人姓名 */
    public List<KbDirView> treeViews() {
        List<KbDirEntity> dirs = dirMapper.selectAll();
        List<KbDirFileEntity> files = fileMapper.selectList(
                Wrappers.<KbDirFileEntity>lambdaQuery().orderByAsc(KbDirFileEntity::getId));
        KbDirMapping.LockIndex locks = lockService.lockStates(dirs);
        return KbDirMapping.tree(dirs, files, userNameMap(), locks);
    }

    /** 全量用户显示名 (id → 姓名; 目录创建人/文件上传人展示, 所有登录用户可见, 非 admin-only 账号表) */
    private Map<Long, String> userNameMap() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (KbFileUserRefMapper.NameRow row : userRefMapper.activeUserNames()) {
            if (row.userId() != null && row.name() != null) {
                out.put(row.userId(), row.name());
            }
        }
        return out;
    }

    /**
     * BFS 收集子树 id 集 (含自身, 发现序稳定): 目录删除闸口与物理删共用。
     * parent_id 自然树 (API 无移动语义不产生环); seen 集兜脏数据环不致死循环。
     */
    public List<Long> subtreeIds(long rootId) {
        Map<Long, List<Long>> childrenOf = new LinkedHashMap<>();
        for (KbDirEntity d : dirMapper.selectAll()) {
            if (d.getParentId() != null) {
                childrenOf.computeIfAbsent(d.getParentId(), k -> new ArrayList<>()).add(d.getId());
            }
        }
        Set<Long> seen = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            Long id = queue.poll();
            if (seen.add(id)) {
                queue.addAll(childrenOf.getOrDefault(id, List.of()));
            }
        }
        return List.copyOf(seen);
    }
}