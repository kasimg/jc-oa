package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.entity.SysMenuEntity;
import com.jc.oa.system.mapper.SysMenuMapper;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.MenuTreeRow;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.PermNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import org.springframework.util.CollectionUtils;
import java.util.Comparator;

/**
 * 权限功能点目录读 (契约 §1-C tree / §1-F menuTree)。
 *
 * <p>同源于 {@code sys_menu} 的两个切片 (两键形状不同, 勿混用, §5-B9):</p>
 * <ul>
 * <li>{@link #tree} —— 222 节点 4 级功能点目录 (M2 菜单合一退役 4 行 + 刀2 act:org.position.role + V194 act:approval.flowdef.edit), 只取本域 seed 追加的
 * {@code grp:/menu:/page:/act:} 前缀行;
 * V4 若依风格的 {@code system:user:list} 等 20 行被前缀天然区隔, 不进目录 (§5-B10)。</li>
 * <li>{@link #menuTree} —— 侧边栏切片 (grp + menu 两层; M2 起 54 行), id 取 {@code component} 列存的原站代理键。</li>
 * </ul>
 *
 * <p>节点序 = {@code sys_menu.id} 升序 = seed 写入时的目录树前序 (id = 1000 + 前序下标),
 * 兄弟序另按 order_num 稳定排序以兼容人工补录的行。</p>
 */
@Component
@RequiredArgsConstructor
public class SysadminPermCatalog {

    /** 本域功能点前缀 (与 V4 若依 perms 区隔) */
    private static final List<String> DIR_PREFIXES = List.of(SystemConstants.GRP_PREFIX,
            SystemConstants.MENU_PREFIX, SystemConstants.PAGE_PREFIX, SystemConstants.ACT_PREFIX);

    private final SysMenuMapper sysMenuMapper;

    /** 目录行 (grp/menu/page/act 四类), 按 seed 前序 */
    @Transactional(readOnly = true)
    public List<SysMenuEntity> dirRows() {
        List<SysMenuEntity> rows = new ArrayList<>();
        for (SysMenuEntity menu : sysMenuMapper.selectList(
                Wrappers.<SysMenuEntity>lambdaQuery().orderByAsc(SysMenuEntity::getId))) {
            if (isDirNode(menu.getPerms())) {
                rows.add(menu);
            }
        }
        return rows;
    }

    /** 目录内全部 k (写接口校验提交点是否存在 → SYS-0105) */
    public Set<String> keys() {
        Set<String> keys = new HashSet<>();
        for (SysMenuEntity row : dirRows()) {
            keys.add(row.getPerms());
        }
        return keys;
    }

    /** §1-C 4 级目录树 */
    public List<PermNode> tree() {
        return childrenOf(0L, byParent(dirRows()));
    }

    /**
     * §1-F bootstrap menuTree (grp + menu; M2 菜单合一起 54 行)。
     *
     * <p>行序 = 抓包 {@code system-bootstrap.json} 的原站 sys_menu 插入序 (既非 ord 升序、
     * 亦非分组序, 例: M20 排在 G2 段内), 故按 {@link SysadminConstants#MENU_TREE_PROXY_ORDER}
     * 的代理键序表定序; ord 字段本身仍直出 {@code order_num}。</p>
     */
    public List<MenuTreeRow> menuTree() {
        List<SysMenuEntity> rows = dirRows();
        Map<Long, String> proxyById = new LinkedHashMap<>();
        List<SysMenuEntity> flat = new ArrayList<>();
        for (SysMenuEntity row : rows) {
            String k = row.getPerms();
            if (!k.startsWith(SystemConstants.GRP_PREFIX) && !k.startsWith(SystemConstants.MENU_PREFIX)) {
                continue;
            }
            proxyById.put(row.getId(), OaTexts.text(row.getComponent()));
            flat.add(row);
        }
        List<MenuTreeRow> out = new ArrayList<>(flat.size());
        for (SysMenuEntity row : flat) {
            String k = row.getPerms();
            boolean group = k.startsWith(SystemConstants.GRP_PREFIX);
            out.add(new MenuTreeRow(
                    OaTexts.text(row.getComponent()),
                    proxyById.getOrDefault(parentIdOf(row), EMPTY),
                    OaTexts.text(row.getName()),
                    group ? EMPTY : k.substring(5),
                    OaTexts.text(row.getIcon()),
                    row.getOrderNum(),
                    row.getStatus() == null || row.getStatus() == 0,
                    1));
        }
        out.sort(Comparator.comparingInt(
                r -> SysadminConstants.menuTreeRank(r.id())));
        return out;
    }

    private List<PermNode> childrenOf(long parentId, Map<Long, List<SysMenuEntity>> byParent) {
        List<SysMenuEntity> rows = byParent.get(parentId);
        if (CollectionUtils.isEmpty(rows)) {
            return null;
        }
        List<PermNode> nodes = new ArrayList<>(rows.size());
        for (SysMenuEntity row : rows) {
            nodes.add(new PermNode(row.getPerms(), OaTexts.text(row.getName()),
                    row.getPerms().startsWith(SystemConstants.GRP_PREFIX) ? Boolean.TRUE : null,
                    row.getStatus() == null || row.getStatus() == 0,
                    childrenOf(row.getId(), byParent)));
        }
        return nodes;
    }

    private Map<Long, List<SysMenuEntity>> byParent(List<SysMenuEntity> rows) {
        Map<Long, List<SysMenuEntity>> byParent = new LinkedHashMap<>();
        for (SysMenuEntity row : rows) {
            byParent.computeIfAbsent(parentIdOf(row), key -> new ArrayList<>()).add(row);
        }
        byParent.values().forEach(list -> list.sort((a, b) -> Long.compare(a.getId(), b.getId())));
        return byParent;
    }

    private long parentIdOf(SysMenuEntity row) {
        return row.getParentId() == null ? 0L : row.getParentId();
    }

    private boolean isDirNode(String perms) {
        if (perms == null) {
            return false;
        }
        return DIR_PREFIXES.stream().anyMatch(perms::startsWith);
    }
}
