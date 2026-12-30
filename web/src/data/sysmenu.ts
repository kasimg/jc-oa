// 菜单管理页签数据层 — 只读清单单源, 不发 /api、不动 src/menus.ts 路由源
// L01 (2026-10-02): 「不要做任何有关停用菜单的逻辑」(用户裁) —— 启停/编辑/排序/留痕那套本地 mutate 假逻辑整体删除,
// 侧边栏由代码固定, 本页只提供现状视图。
// 「菜单树与权限功能点树是同一棵树」: 分组/入口的种子从 data/perm-tree 的 grp + menu 两级现取,
// 「被角色引用」也从 SYS_ROLES.points 的 menu:xxx 现算 —— 与「角色权限配置」页签同源不另立事实。
import { computed } from 'vue'
import { PERM_TREE, type PermNode } from './perm-tree'
import { SYS_ROLES } from './sysadmin'

/** 菜单节点: 分组 = 无 path 无 pid 的顶层节点, 入口 = 绑一个已注册页面 (path = 功能点键) */
interface MenuNode {
  id: string
  pid: string
  name: string
  path: string
  ico: string
  ord: number
}

/** 系统已注册的页面 (菜单入口只能指向这里的页面 —— 新页面是开发出来的) */
interface MenuPage {
  key: string
  name: string
  url: string
  icon: string
}

/** 原站页面注册表的图标名 (lucide 近似映射见 SysMenuTab 的 ICONS) */
const PAGE_ICON: Record<string, string> = {
  dashboard: 'grid',
  mine: 'id',
  customers: 'users',
  inquiry: 'file-text',
  pricinghistory: 'history',
  contracts: 'receipt',
  projects: 'folder',
  board: 'target',
  boardfin: 'chart',
  suppliers: 'truck',
  settle: 'receipt',
  kb: 'folder',
  ar: 'wallet',
  ap: 'send',
  bank: 'bank',
  cost: 'chart',
  invoices: 'receipt',
  finboard: 'chart',
  timeline: 'history',
  reconcile: 'book-open',
  reconcileexceptions: 'alert-triangle',
  reim: 'wallet',
  exptree: 'tag',
  coacct: 'bank',
  payroll: 'receipt',
  'payroll-confidential': 'lock',
  rdproj: 'target',
  hrtodo: 'bell',
  hr: 'users',
  hrorg: 'folder',
  attend: 'clock',
  hrleave: 'clock',
  hrshift: 'clock',
  hrhire: 'target',
  hrtrain: 'folder',
  hrperf: 'chart',
  hrsi: 'wallet',
  hrdoc: 'tag',
  hrservice: 'id',
  hrstat: 'chart',
  hrwecom: 'send',
  adminres: 'clock',
  adminstock: 'box',
  adminseal: 'tag',
  adminvisit: 'users',
  assets: 'box',
  kbfiles: 'folder', // KB2 (V65 icon=folder; 与 kb 知识库同图形, 两键并存不冲突)
  kbfiletree: 'folder-tree', // 公司资料树 (2026-12-16 公司资料树刀 S3; V323 icon=folder-tree 同值)
  messages: 'bell',
  sysadmin: 'id',
}

/** 工作台的页面已退役 (2026-11-15 全员落员工中心): 后端 sys_menu 里 dashboard 行仍在,
 *  此处保留其图标/落点映射, 菜单点击折到员工中心; 其余入口 = '/' + 功能点键 */
const PAGE_URL: Record<string, string> = { dashboard: '/mine' }

/** 已注册页面: 按权限树的 grp → menu 两级现取, 与「角色权限配置」页签同一棵树
 *  computed 现派生 (2026-10-21): 权限树出厂恒空、由 /sysadmin/roles 换水灌入, 模块加载期一次性 flatMap 会永远拿到空表 */
export const MENU_PAGES = computed<MenuPage[]>(() => PERM_TREE.flatMap((g) =>
  (g.children ?? []).map((m) => {
    const key = m.k.slice('menu:'.length)
    return { key, name: m.t, url: PAGE_URL[key] ?? `/${key}`, icon: PAGE_ICON[key] ?? 'help' }
  }),
))

/** 现状树: 分组与入口按权限树顺序现生成 (与侧边栏 src/menus.ts 的收录范围是两回事, 这里反映的是功能点树) */
function seedTree(): MenuNode[] {
  const nodes: MenuNode[] = []
  PERM_TREE.forEach((g, gi) => {
    const gid = `G${gi + 1}`
    nodes.push({ id: gid, pid: '', name: g.t, path: '', ico: 'folder', ord: (gi + 1) * 10 })
    ;(g.children ?? []).forEach((m, i) => {
      const key = m.k.slice('menu:'.length)
      nodes.push({
        id: `M${key}`,
        pid: gid,
        name: pageOf(key)?.name ?? key,
        path: key,
        ico: pageOf(key)?.icon ?? 'help',
        ord: (i + 1) * 10,
      })
    })
  })
  return nodes
}

/** 页面注册表查表 (菜单节点的 path 即功能点键) */
export function pageOf(key: string): MenuPage | undefined {
  return MENU_PAGES.value.find((p) => p.key === key)
}

/** 现状树派生 (computed): 权限树出厂恒空后, 模块加载期烘一次会永远停在空表 */
export const MENU_TREE = computed<MenuNode[]>(seedTree)

/** 分组视图: 顶层按 ord 序 + 组内按 ord 序
 *  「（上级已不存在）」孤儿桶随派生化退役 (2026-10-21): 树由权限树现派生, 每个入口的 pid 必为当轮现生成的分组号, 结构上不可能再出现上级缺失 */
export function menuGroups(): { group: MenuNode; items: MenuNode[] }[] {
  const ordOf = (n: MenuNode): number => n.ord || 0
  return MENU_TREE.value
    .filter((n) => !n.pid)
    .sort((a, b) => ordOf(a) - ordOf(b))
    .map((g) => ({ group: g, items: MENU_TREE.value.filter((n) => n.pid === g.id).sort((a, b) => ordOf(a) - ordOf(b)) }))
}

/** 被哪些角色的权限引用 (取 menu:xxx 功能点勾选, 与角色权限配置页签同源) */
export function roleNamesOf(key: string): string {
  return SYS_ROLES.filter((r) => r.points.includes(`menu:${key}`)).map((r) => r.name).join('、')
}

export function isMenuGroup(node: MenuNode): boolean {
  return !node.path && !node.pid
}

/** 停用菜单节点 (UI10 页头汇总行): wholeGroup = 整组停用 (组内入口被级联, 不逐条列), group = 入口所在组名 */
interface DisabledMenuNode {
  name: string
  wholeGroup?: boolean
  group?: string
}

/** 停用的菜单摊出来给人一眼看到 (oa-src 3f80cd7 同型): 整组停用只报组一次。
 * 现值直读权限树 (真轨 /sysadmin/roles tree 行带 sys_menu 停用态; mock 种子无停用行 = 恒空, 提示不常驻) */
export function disabledMenuNodes(tree: PermNode[] = PERM_TREE): DisabledMenuNode[] {
  const out: DisabledMenuNode[] = []
  for (const g of tree) {
    if (g.enabled === false) {
      out.push({ name: g.t, wholeGroup: true })
      continue
    }
    for (const m of g.children ?? []) {
      if (m.enabled === false) out.push({ name: m.t, group: g.t })
    }
  }
  return out
}

/** 页头点名串: 「知识库（整组）、资产（在「主业务」组）」 */
export function disabledMenuText(nodes: DisabledMenuNode[]): string {
  return nodes
    .map((d) => (d.wholeGroup === true ? `${d.name}（整组）` : `${d.name}（在「${d.group}」组）`))
    .join('、')
}
