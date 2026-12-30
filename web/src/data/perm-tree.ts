// 权限功能点目录树 — 本文件只留类型/索引逻辑；出厂恒空，内容由 /sysadmin/roles 的 tree 换水灌入
// 双轨: 本数组是 reactive 代理, API 轨 hydrate 时原地 splice (契约 docs/api-contracts/auth.md §3)
// 演示节点原住 perm-tree.seed.ts (2026-10-21 清出 src): 生产不显示 ≠ 下载不到, 不引用的模块不进产物
import { reactive } from 'vue'

export interface PermNode {
  k: string
  t: string
  group?: boolean
  /** 停用态 (后端 sys_menu.status, UI10 页头停用汇总吃这一格); 缺键 = 启用 —— mock 种子无停用行 */
  enabled?: boolean
  children?: PermNode[]
}


/** reactive: 视图与 SysPermPanel 的拍平表都按当前内容派生, API 轨 hydrate 原地 splice 不换引用 */
export const PERM_TREE: PermNode[] = reactive([])

type PermRow = { node: PermNode; depth: number }

/** 折叠节点键集合 (走查反馈: 默认全展开, 状态生 data 层供两处树消费共用, 红线 A4):
 *  只影响拍平 rows 的显示行数, desc/anc 联动索引保持全量 —— 勾选向下联动不看折叠 */
export const collapsedNodes = reactive(new Set<string>())

/** 展开/收起一个有 children 的节点 */
export function toggleNode(k: string): void {
  if (collapsedNodes.has(k)) collapsedNodes.delete(k)
  else collapsedNodes.add(k)
}

export function expandAllNodes(): void {
  collapsedNodes.clear()
}

export function collapseAllNodes(): void {
  collapsedNodes.clear()
  const stack = [...PERM_TREE]
  while (stack.length) {
    const n = stack.pop()
    if (!n) continue
    if (n.children?.length) {
      collapsedNodes.add(n.k)
      stack.push(...n.children)
    }
  }
}

/** 拍平表 + 两张联动索引, 权限配置抽屉 (SysPermPanel) 的树渲染与勾选联动共用同一套语义:
 *  rows 每行带缩进深度 (折叠节点的后代跳过不渲染); desc k→全部后代 (勾选向下联动); anc k→祖先链 (勾子回填祖先)。
 *  分组节点不是权限点、只当整组开关, 故进 rows 供渲染但不进 anc 链 —— 否则保存的 points 里会混进 grp: 键 (SRC PermTree.vue:52-64) */
export function permIndex(): { rows: PermRow[]; desc: Map<string, string[]>; anc: Map<string, string[]> } {
  const rows: PermRow[] = []
  const desc = new Map<string, string[]>()
  const anc = new Map<string, string[]>()
  const list: string[] = []
  function collect(children: PermNode[]): void {
    for (const c of children) {
      list.push(c.k)
      collect(c.children ?? [])
    }
  }
  function walk(nodes: PermNode[], depth: number, chain: string[]): void {
    for (const n of nodes) {
      rows.push({ node: n, depth })
      anc.set(n.k, chain)
      list.length = 0
      collect(n.children ?? [])
      desc.set(n.k, [...list])
      if (!collapsedNodes.has(n.k)) walk(n.children ?? [], depth + 1, n.group ? chain : [...chain, n.k])
    }
  }
  walk(PERM_TREE, 0, [])
  return { rows, desc, anc }
}

/** 过滤结果 (PF1 单源, 2026-10-19): matched=命中节点 k; expand=命中节点的完整可见父链 k (含顶层 grp 节点)。
 *  纯函数, 不读不写 collapsedNodes —— 过滤激活时「命中父链无视折叠强制展开、清空恢复原折叠态」由组件层
 *  按 expand 覆盖折叠判定 (PF2/PF3 接线), 用户手动折叠状态不被过滤污染 */
interface PermFilterResult {
  matched: Set<string>
  expand: Set<string>
}

/** 功能点树过滤: query 命中节点 t 或 k (toLowerCase, 不做全角转换), grp 精确匹配顶层分组名 t (''=全部),
 *  两者 AND; 皆空 = 全命中 (matched=全节点 k, expand=空集)。expand 不用 permIndex 的 anc —— anc 链按设计
 *  不含 grp 键 (分组节点不进勾选链), 渲染父链须含 grp 头, 故自建带 grp 的祖先链 */
export function filterPermTree(query: string, grp: string): PermFilterResult {
  const q = query.trim().toLowerCase()
  const g = grp.trim().toLowerCase()
  const matched = new Set<string>()
  const expand = new Set<string>()
  if (!q && !g) {
    const stack = [...PERM_TREE]
    while (stack.length) {
      const n = stack.pop()
      if (!n) continue
      matched.add(n.k)
      if (n.children?.length) stack.push(...n.children)
    }
    return { matched, expand }
  }
  function walk(nodes: PermNode[], chain: string[], grpName: string): void {
    for (const n of nodes) {
      const isGrp = n.group === true
      const hit = (!g || (isGrp ? n.t : grpName).toLowerCase() === g)
        && (!q || n.t.toLowerCase().includes(q) || n.k.toLowerCase().includes(q))
      if (hit) {
        matched.add(n.k)
        for (const a of chain) expand.add(a)
      }
      walk(n.children ?? [], isGrp ? [n.k] : [...chain, n.k], isGrp ? n.t : grpName)
    }
  }
  walk(PERM_TREE, [], '')
  return { matched, expand }
}

/** 过滤后的可见行序列: 命中节点 + 其祖先链, 保持原拍平顺序 (rows 传 permIndex().rows, PF2/PF3 据此裁渲染) */
export function visibleRows(rows: PermRow[], result: PermFilterResult): PermRow[] {
  return rows.filter((r) => result.matched.has(r.node.k) || result.expand.has(r.node.k))
}

/** 功能点四类标签 (grp/menu/page/act): 收编单源 (红线 A3 首例) */
export const TYPE_LABEL = { grp: '分组', menu: 'menu', page: 'page', act: 'act' } as const
