package com.jc.oa.kbfile.service;

import com.jc.oa.common.file.FileStore;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.kbfile.KbFileErrorCode;
import com.jc.oa.kbfile.dto.KbDirAddRequest;
import com.jc.oa.kbfile.dto.KbDirClearPwdRequest;
import com.jc.oa.kbfile.dto.KbDirFileAddRequest;
import com.jc.oa.kbfile.dto.KbDirFileRemoveRequest;
import com.jc.oa.kbfile.dto.KbDirRemoveRequest;
import com.jc.oa.kbfile.dto.KbDirRenameRequest;
import com.jc.oa.kbfile.dto.KbDirSetPwdRequest;
import com.jc.oa.kbfile.dto.KbDirUnlockRequest;
import com.jc.oa.kbfile.dto.KbDirView;
import com.jc.oa.kbfile.dto.KbFileItemView;
import com.jc.oa.kbfile.entity.KbDirEntity;
import com.jc.oa.kbfile.entity.KbDirFileEntity;
import com.jc.oa.kbfile.factory.KbDirFactory;
import com.jc.oa.kbfile.mapper.KbDirFileMapper;
import com.jc.oa.kbfile.mapper.KbDirMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 公司资料树写服务 (任务计划 2026-12-16 S1 目录三写 + S2 文件两写) —— /kbfiletree 页
 * 「新增目录/子目录、重命名、删除目录、登记文件、删除文件」五处落库 (照 ExpTreeWriteService 先例)。
 *
 * <p>三条口径: ① 同层重名应用层先拦 (KBF-0008), 并发窗撞库侧唯一 uk_kb_dir_sibling 由
 * {@link DupKeyGuard} 折同句人话, 不冒 SYS-500; ② kb_dir 无 deleted 列 (exp_node 形状) →
 * 删除即物理摘行, 子树内有文件拒删带数量 (KBF-0010, 零副作用), 子树全空才连带物理删 (用户拍板);
 * ③ 写后返回<b>整棵新树</b> (与 kbfiletree 读键逐字同形) —— 前端整键原地覆写比拼单行更不易漂。</p>
 *
 * <p>文件链 (S2): tree-file-add 只收上传通道落盘后的元数据 (上传本体归 FileController 既有通道,
 * biz=kbfile 复用), 一文件一行 kb_dir_file; tree-file-remove 双语义物理删 (删自己无需点 /
 * 删他人要 kbfile.deleteAny, 照 KbFileWriteService.remove 先例), 行 + 落盘文件双删,
 * 盘失败 {@link FileStore#delete} 内记 log 不阻断。</p>
 *
 * <p>多行业务规则全外置 {@link KbTreeValidator} (红线 I-24), 本类只留「取行 + 委托校验 + 业务动作」。</p>
 */
@Service
@RequiredArgsConstructor
public class KbDirWriteService {

    private final KbDirMapper dirMapper;
    private final KbDirFileMapper fileMapper;
    private final KbTreeQueryService query;
    private final KbTreeValidator validator;
    private final KbDirFactory factory;
    private final FileStore store;
    private final KbDirLockService lockService;
    private final KbDirUnlockStore unlockStore;
    private final PasswordEncoder passwordEncoder;

    /** 新增目录 (parentId 空 = 根); 父存在校验 + 同层重名拒, 并发窗撞库侧唯一折同句 */
    @Transactional
    public List<KbDirView> dirAdd(KbDirAddRequest req) {
        String name = validator.requireName(req.name());
        Long parentId = validator.requireParentId(req.parentId());
        validator.requireFreeSibling(parentId, name, null);
        DupKeyGuard.guard(() -> dirMapper.insert(factory.dir(parentId, name)), KbFileErrorCode.DUP_UKS);
        return query.treeViews();
    }

    /** 改名 (parentId 不变): 同层重名拒 (排除自身), 并发窗撞库侧唯一折同句;
     *  并发窗行已被抢先删 (updateById 0 行) 折 KBF-0009, 不静默回 OK */
    @Transactional
    public List<KbDirView> dirRename(KbDirRenameRequest req) {
        KbDirEntity node = validator.requireDir(req.id());
        String name = validator.requireName(req.name());
        validator.requireFreeSibling(node.getParentId(), name, node.getId());
        int[] updated = {0};
        DupKeyGuard.guard(() -> updated[0] = dirMapper.updateById(factory.dirPatch(node.getId(), name)),
                KbFileErrorCode.DUP_UKS);
        validator.requireAffected(updated[0]);
        return query.treeViews();
    }

    /** 删除目录: BFS 收集子树 → 有文件拒删带数量 (零副作用) → 全空则子树目录物理删;
     *  删后复检文件闸 (并发窗 tree-file-add 已提交 → 回滚删目录, 不落孤儿文件行);
     *  删行数不足 (= 子树被并发删) 折 KBF-0009 */
    @Transactional
    public List<KbDirView> dirRemove(KbDirRemoveRequest req) {
        KbDirEntity node = validator.requireDir(req.id());
        validator.requireDirUnlocked(node);
        List<Long> ids = query.subtreeIds(node.getId());
        validator.requireNoFiles(ids);
        int deleted = dirMapper.deletePhysically(ids);
        validator.requireDeleted(deleted, ids.size());
        validator.requireNoFiles(ids);
        return query.treeViews();
    }

    /** 登记文件 (S2): 目录存在校验 → 根锁态闸 (KBF-0021) → 元数据规整校验 → 批量造行落库 */
    @Transactional
    public List<KbDirView> fileAdd(KbDirFileAddRequest req) {
        KbDirEntity dir = validator.requireDir(req.dirId());
        validator.requireDirUnlocked(dir);
        List<KbFileItemView> files = validator.requireUploadFiles(req.files());
        fileMapper.insert(files.stream().map(f -> factory.dirFile(dir.getId(), f)).toList());
        return query.treeViews();
    }

    /** 删除文件 (S2 双语义): 定位 live 行 → 根锁态闸 (KBF-0021) → 删自己/删他人判定 →
     *  物理删行 + 删盘 (盘失败不阻断) */
    @Transactional
    public List<KbDirView> fileRemove(KbDirFileRemoveRequest req) {
        KbDirFileEntity row = validator.requireFile(req.id());
        KbDirEntity dir = dirMapper.selectById(row.getDirId());
        validator.requireDirUnlocked(dir);
        validator.requireFileDeleteAllowed(row);
        // 并发窗兜底: 定位后被他人抢先删 → 折 KBF-0011 同句 (照 KbFileWriteService.remove 先例)
        if (fileMapper.deletePhysically(row.getId()) <= 0) throw KbFileErrorCode.DIR_FILE_NOT_FOUND.of();
        store.delete(row.getPath());
        return query.treeViews();
    }

    /** 设置/修改根目录密码 (2026-12-17 追加): 仅根目录 + 创建人/管理员; 直接重设 (无需旧密码);
     *  落 BCrypt 哈希; 会话令牌为解锁时哈希快照 → 改密自动令旧解锁失效 */
    @Transactional
    public List<KbDirView> dirSetPwd(KbDirSetPwdRequest req) {
        validator.requireNonSupplier();
        KbDirEntity dir = validator.requireDir(req.id());
        validator.requireRootDir(dir);
        validator.requirePwdManageAllowed(dir);
        String raw = validator.requirePassword(req.password());
        validator.requireAffected(dirMapper.updatePassword(dir.getId(), passwordEncoder.encode(raw),
                ActorUtils.idOrNull()));
        return query.treeViews();
    }

    /** 清除根目录密码 (2026-12-17 追加): 仅根目录 + 创建人/管理员; 落 NULL = 回无密码全员可见 */
    @Transactional
    public List<KbDirView> dirClearPwd(KbDirClearPwdRequest req) {
        validator.requireNonSupplier();
        KbDirEntity dir = validator.requireDir(req.id());
        validator.requireRootDir(dir);
        validator.requirePwdManageAllowed(dir);
        validator.requireAffected(dirMapper.updatePassword(dir.getId(), null, ActorUtils.idOrNull()));
        return query.treeViews();
    }

    /** 输入密码解锁当前登录会话 (2026-12-17 追加): 定位目录 → 上溯所属根 → 无密码 no-op OK;
     *  校验 BCrypt (错 KBF-0020) → 写会话令牌 → 返解锁后整树 (本会话内有效, 登出失效) */
    @Transactional
    public List<KbDirView> dirUnlock(KbDirUnlockRequest req) {
        validator.requireNonSupplier();
        KbDirEntity dir = validator.requireDir(req.id());
        KbDirEntity root = lockService.rootOf(dir);
        if (root.getPasswordHash() == null) {
            return query.treeViews();
        }
        validator.requirePasswordMatch(req.password(), root.getPasswordHash());
        unlockStore.grant(root);
        return query.treeViews();
    }
}