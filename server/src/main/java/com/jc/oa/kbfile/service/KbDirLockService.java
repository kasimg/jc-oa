package com.jc.oa.kbfile.service;

import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.kbfile.entity.KbDirEntity;
import com.jc.oa.kbfile.mapper.KbDirFileMapper;
import com.jc.oa.kbfile.mapper.KbDirMapper;
import com.jc.oa.kbfile.mapping.KbDirMapping;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 根目录密码锁判定单源 (2026-12-17 根目录密码追加): 读视图/下载闸/写链共用一套判定 ——
 * admin (= {@code PermissionConstants.ADMIN.equals(pointGate.base())}) 与根创建人
 * (root.createdBy = 当前用户) 免密放行; 其余依赖 {@link KbDirUnlockStore} 会话解锁
 * (账号绑定 + 哈希快照比对, 换号/改清密码自动失效)。子目录继承所属根目录锁 (rootOf 沿 parent 上溯)。
 * 脏数据 (悬空父/环/目录缺失) 一律 fail-closed: 非 admin 按锁态拒。
 */
@Component
@RequiredArgsConstructor
public class KbDirLockService {

    private final KbDirMapper dirMapper;
    private final KbDirFileMapper fileMapper;
    private final KbDirUnlockStore unlockStore;
    private final PointGate gate;

    public boolean isAdmin() {
        return PermissionConstants.ADMIN.equals(gate.base());
    }

    /** 供应商基线判定 (解锁/密码管理端点拒绝用, 判据单源 PermissionConstants.BASE_SUPPLIER) */
    public boolean isSupplier() {
        return PermissionConstants.BASE_SUPPLIER.equals(gate.base());
    }

    public Long currentUserId() {
        return ActorUtils.idOrNull();
    }

    /**
     * 沿 parent 上溯到所属根目录 (自身即根返自身)。visited 集防环且不设步数上限 (盲审 P0:
     * 旧 100 跳上限会让 ≥101 层深目录停在中途无密码节点 → 整体绕过锁); 悬空父/环 → null,
     * 调用方 fail-closed 当锁态拒。
     */
    public KbDirEntity rootOf(KbDirEntity dir) {
        KbDirEntity cur = dir;
        Set<Long> seen = new HashSet<>();
        while (cur != null && cur.getParentId() != null) {
            if (!seen.add(cur.getId())) {
                return null;
            }
            KbDirEntity parent = dirMapper.selectById(cur.getParentId());
            if (parent == null) {
                return null;
            }
            cur = parent;
        }
        return cur;
    }

    /** 当前查看者是否对该根目录被锁: admin 免密; root 为 null (脏数据/目录缺失) 非 admin fail-closed */
    public boolean lockedFor(KbDirEntity root) {
        if (isAdmin()) {
            return false;
        }
        if (root == null) {
            return true;
        }
        if (root.getPasswordHash() == null) {
            return false;
        }
        Long uid = currentUserId();
        if (uid != null && uid.equals(root.getCreatedBy())) {
            return false;
        }
        return !unlockStore.isUnlocked(root);
    }

    /**
     * 读视图整树锁态一次算 (内存建 id→行 map, 免 N+1; 排序按入参序): 每目录出所属根 id、
     * 是否设密码、当前会话是否被锁 —— 根与子树行同值; 悬空/环脏数据 non-admin 判 locked。
     */
    public KbDirMapping.LockIndex lockStates(List<KbDirEntity> dirs) {
        Map<Long, KbDirEntity> byId = new LinkedHashMap<>();
        for (KbDirEntity d : dirs) {
            byId.put(d.getId(), d);
        }
        boolean admin = isAdmin();
        Long uid = currentUserId();
        Map<Long, KbDirMapping.LockState> out = new LinkedHashMap<>();
        for (KbDirEntity d : dirs) {
            KbDirEntity root = rootInMap(byId, d);
            boolean hasPwd = root == null || root.getPasswordHash() != null;
            boolean locked = root == null
                    ? !admin
                    : hasPwd && !admin && (uid == null || !uid.equals(root.getCreatedBy()))
                            && !unlockStore.isUnlocked(root);
            out.put(d.getId(), new KbDirMapping.LockState(hasPwd, locked));
        }
        return new KbDirMapping.LockIndex(out);
    }

    /**
     * 树文件 path 下载闸 (盲审 P1: 树锁对树文件一律权威, 不再依赖 kb_file 查无):
     * 返回 null = 非树文件 (交回 kb_file 分配闸轨); true/false = 树文件判定 ——
     * 锁根子树未解锁非创建人/管理员 → false; 树行在但目录缺失 (孤儿) → 非 admin 拒 (fail-closed)。
     */
    public Boolean allowTreePath(String path) {
        Long dirId = fileMapper.dirIdByPath(path);
        if (dirId == null) {
            return null;
        }
        KbDirEntity dir = dirMapper.selectById(dirId);
        return !lockedFor(rootOf(dir));
    }

    private static KbDirEntity rootInMap(Map<Long, KbDirEntity> byId, KbDirEntity dir) {
        KbDirEntity cur = dir;
        Set<Long> seen = new HashSet<>();
        while (cur != null && cur.getParentId() != null) {
            if (!seen.add(cur.getId())) {
                return null;
            }
            KbDirEntity parent = byId.get(cur.getParentId());
            if (parent == null) {
                return null;
            }
            cur = parent;
        }
        return cur;
    }
}