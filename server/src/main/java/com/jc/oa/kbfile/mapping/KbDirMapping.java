package com.jc.oa.kbfile.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.kbfile.dto.KbDirFileView;
import com.jc.oa.kbfile.dto.KbDirView;
import com.jc.oa.kbfile.entity.KbDirEntity;
import com.jc.oa.kbfile.entity.KbDirFileEntity;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 公司资料树读映射单源 (照 KbFileMapping 先例): DB 列 ↔ 行键的口径全集中在这里。
 * 可空文本归一 "" / 时间 OaTime.DATE_TIME; 目录行序由查询侧 order by id 保证,
 * 文件按 dirId 分组挂到所属目录 (行内 id asc)。纯函数 entity→view, 无依赖 (红线 20)。
 * 2026-12-17 根目录密码追加: lockState (所属根 hasPassword/locked, 查询侧 KbDirLockService 算)
 * 与 createdByName (查询侧 KbFileUserRefMapper 查 Map) 由调用方传入; locked 目录 files 截断空数组。
 */
public final class KbDirMapping {

    private KbDirMapping() {
    }

    /** 目录锁态投影 (与 KbDirView.hasPassword/locked 一一对应; 查询侧 KbDirLockService 产出) */
    public record LockState(boolean hasPassword, boolean locked) {
    }

    /** 锁态索引 (具名 record 避「public service 方法禁返 Map」ArchUnit 规则; 缺省 = 无密码未锁) */
    public record LockIndex(Map<Long, LockState> byDir) {

        /** 目录锁态 (缺省无密码未锁) */
        public LockState of(Long dirId) {
            LockState hit = byDir.get(dirId);
            return hit == null ? new LockState(false, false) : hit;
        }
    }

    /** 整树装配: 全量目录行 + 文件行按 dirId 分组; 无文件/锁态目录 files 出空数组 (前端 v-for 不吃 null) */
    public static List<KbDirView> tree(List<KbDirEntity> dirs, List<KbDirFileEntity> files,
            Map<Long, String> names, LockIndex locks) {
        Map<Long, List<KbDirFileEntity>> byDir = new LinkedHashMap<>();
        for (KbDirFileEntity f : files) {
            byDir.computeIfAbsent(f.getDirId(), k -> new ArrayList<>()).add(f);
        }
        List<KbDirView> out = new ArrayList<>(dirs.size());
        for (KbDirEntity d : dirs) {
            LockState lock = locks.of(d.getId());
            List<KbDirFileView> fvs = lock.locked() ? List.of()
                    : byDir.getOrDefault(d.getId(), List.of()).stream().map(f -> file(f, names)).toList();
            out.add(dir(d, fvs, nameOf(names, d.getCreatedBy()), lock));
        }
        return out;
    }

    /** 单目录行装配 (写端点回读共用): parentId NULL = 根原样出 null; 创建人名查无归 "" */
    public static KbDirView dir(KbDirEntity d, List<KbDirFileView> files, String createdByName,
            LockState lock) {
        return new KbDirView(d.getId(), d.getParentId(), text(d.getName()), d.getCreatedBy(),
                createdByName, lock.hasPassword(), lock.locked(), files);
    }

    /** 单文件行装配 (path 带出: 前端下载直链 fileUrl(path) 消费, 照 KbFileItemView 先例; 上传人名查无归 "") */
    public static KbDirFileView file(KbDirFileEntity f, Map<Long, String> names) {
        return new KbDirFileView(f.getId(), text(f.getName()), text(f.getPath()), f.getSize(),
                text(f.getType()), f.getCreatedBy(), nameOf(names, f.getCreatedBy()),
                dateTime(f.getCreatedAt()));
    }

    private static String nameOf(Map<Long, String> names, Long userId) {
        return userId == null ? EMPTY : names.getOrDefault(userId, EMPTY);
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }
}