// 侧边栏菜单 — 名称/路径/标题来自原站 2026-10-02 侧边栏**实见**的入口; 图标为 lucide 近似。
// 本清单是静态事实源: 侧边栏显示什么由这里一处决定, 仓内不提供任何「在页面上启停菜单」的能力
// (原站菜单管理页的启停是运营人员在页面上点出来的运行状态, 本仓判定为范围裁剪依据而非产品规格, 见下)。
// 甲方停用过的入口一律不收录, 对应功能不做; 其中 客户合同/银行流水 两页本仓已实做完成,
// 页面保留、退到 HIDDEN_PAGES (无侧栏入口, 书签可直达)。
import type { Component } from 'vue'
import {
  AlertTriangle,
  BarChart3,
  Bell,
  BookOpen,
  Briefcase,
  Building2,
  CalendarCheck,
  CalendarClock,
  ClipboardList,
  FileSignature,
  Inbox,
  FileText,
  Folder,
  FolderOpen,
  FolderTree,
  HandCoins,
  History,
  Landmark,
  ListTodo,
  Lock,
  Network,
  Package,
  PieChart,
  PiggyBank,
  Receipt,
  Scale,
  Scroll,
  Send,
  ShieldCheck,
  Tag,
  Truck,
  TrendingUp,
  User,
  UserPlus,
  Users,
  Vault,
  Wallet,
  Warehouse,
} from 'lucide-vue-next'
import { AUTH_API_ON } from '@/data/auth'

export interface MenuItem {
  path: string
  title: string
  icon: Component
  /** 路由 name, 也是模块代号 */
  name: string
}

export interface MenuGroup {
  title: string
  items: MenuItem[]
  /** 二级分组 (人事域: 员工管理/员工关系/设置); 有 children 时 items 一般为空 */
  children?: MenuGroup[]
}

const item = (name: string, title: string, icon: Component, path = `/${name}`): MenuItem => ({
  name,
  title,
  icon,
  path,
})

// 6 组终态 (2026-11-05 追加): 个人中心置顶 (员工中心/消息中心/任务中心; 工作汇报 2026-12-24 升
// 个人中心一级菜单, /reports 恢复独立页; 此前 2026-11-15 曾并入员工中心签);
// 流程审批组退役 (审批记录并入审批中心页签); 项目两看板并入项目管理容器 3 子页签;
// 组织与配置组解散, 团队管理已全删; 应用管理并入系统管理第 8 签 (独立入口退役);
// 系统管理独立成组置底
export const MENU_GROUPS: MenuGroup[] = [
  {
    title: '个人中心',
    items: [
      item('mine', '员工中心', Briefcase),
      // 工作汇报: 2026-12-24 升个人中心一级菜单 (权限键沿用 menu:workreport, 页面独立 /reports)
      item('workreport', '工作汇报', FileText, '/reports'),
      // 任务量填报: 基地经营任务员工自助入口 (menu:base-daily, 全内部角色默认可见, ADR-0017)
      item('base-daily', '任务量填报', CalendarCheck, '/base-daily'),
      item('messages', '消息中心', Bell),
      // 任务中心: 键 `task` 与 V189 的 menu:task 同代号 (2026-11-05 自主业务挪入, 页面不动)
      item('task', '任务中心', ListTodo, '/tasks'),
      // 需求管理: 键 `demand` 与 V274 的 menu:demand 同代号 (2026-11-19 独立域, 个人中心组全员可见)
      item('demand', '需求管理', ClipboardList),
    ],
  },
  {
    title: '主业务',
    items: [
      item('customers', '客户管理', User),
      // 询报价记录 (V383 menu:inquiry; 立项前询报价与项目追溯, 执行侧 PM 服务端整键不发)
      item('inquiry', '询报价记录', FileText),
      // 历史计价台账 (V386 menu:pricingHistory; 客户侧/执行侧自动沉淀与调价追溯, 服务端裁行脱敏)
      item('pricinghistory', '历史计价台账', History),
      // 项目管理: 路由级容器 3 子页签 (项目列表/进度看板/收支看板), 子路由注册见 router CENTER_TABS
      item('projects', '项目管理', Folder, '/projects'),
      item('suppliers', '供应商管理', Truck),
      // 基地管理: 键 `base` 与 V219 的 menu:base 同代号 (基地开支统计)
      item('base', '基地管理', Warehouse, '/bases'),
      // 基地经营: V451 menu:base-operating, 独立核算花名册/任务/结算/支出/薪酬
      item('base-operating', '基地经营', Building2, '/base-operating'),
      item('settle', '结算管理', Wallet),
    ],
  },
  {
    title: '财务',
    items: [
      item('ar', '收款管理 AR', Receipt),
      item('ap', '付款管理 AP', Send),
      item('cost', '成本管理', PieChart),
      item('invoices', '票据管理', Scroll),
      item('finboard', '财务看板', BarChart3),
      // 统一业务时间线 (V355 menu:timeline; 只读页, 服务端按角色裁行与脱敏)
      item('timeline', '业务时间线', History),
      // 经营总览 (V388 menu:operating; 看板筛选联动/下钻/个人视图/导出, 服务端裁行脱敏)
      item('operating', '经营总览', TrendingUp),
      // 项目月度对账台账 (V364 menu:reconcile; 只读页, 服务端按角色裁行与脱敏)
      item('reconcile', '项目月度对账台账', BookOpen),
      // 对账异常中心 (V371 menu:reconcileexceptions; 跨月待办/异常独立于月份筛选, 服务端按角色裁行脱敏)
      item('reconcileexceptions', '对账异常中心', AlertTriangle),
      item('reim', '报销管理', Wallet),
      item('exptree', '支出分类', Tag),
      item('coacct', '公司账户', Vault),
      item('acctsubject', '会计科目', Scale),
      // 薪酬管理 (2026-11-14 菜单重组切片2: 自「人力资源管理中心」搬来, 薪酬是财务职能;
      // 图标 HandCoins 避开组内已占的 Wallet〔报销管理〕/ Receipt〔收款管理〕)
      item('payroll', '薪酬管理', HandCoins),
    ],
  },
  {
    title: '行政',
    items: [
      item('assets', '固定资产', Briefcase), // 看板收进页内页签 (act:asset.board 闸); /assetboard 独立页退役
      item('kbfiles', '规章制度', FolderOpen), // KB7 (V34 icon=folder 同值; 权限键 menu:kbfiles, 全员默认可读; 2026-12-22 改名)
      // 公司资料树 (2026-12-16 公司资料树刀 S4): 权限键 menu:kbfiletree (V323, 默认全内部角色勾,
      // supplier 不带; readAcl denyBases=[supplier] 同口径), icon=folder-tree 与 V323/sysmenu.ts 同值
      item('kbfiletree', '云盘', FolderTree),
    ],
  },
  // 人力资源管理中心 (hros 并入重组, 2026-10-26): 一级折叠组收拢全部人事域入口;
  // 组织架构/员工管理/考勤/统计分析 四项是页签容器 (路由级子页, 参照薪酬管理页签形态),
  // 子页清单在 router/index.ts 的 CENTER_TABS/CENTER_CHILDREN; 旧顶级路径全部重定向或原位成子路径。
  // 员工关系容器并组 (2026-11-05 拍板): 5 页签 (转正/离职/异动/人事动态/关怀通知) 并入员工管理,
  // 权限跟员工管理键走 (运行期授权过的旧键经后端 LEGACY_MENU_KEYS 投影), /personnelrel/* 重定向保留。
  // 原企微「人事」组 (含 personnelhome/personnelstats/personnelreport/personnelfields/personnelreminder
  // 五个无实现占位) 连根退役, 全部以本仓交付页为准。
  {
    title: '人力资源管理中心',
    items: [
      item('org', '组织架构', Network, '/org'),
      item('personnel', '员工管理', Users, '/personnel'),
      item('attendance', '考勤', CalendarClock, '/attendance'),
      item('recruitment', '招聘管理', UserPlus),
      item('approval', '审批中心', Inbox),
      item('stats', '统计分析', BarChart3, '/stats'),
      item('econtract', '电子合同', FileSignature),
      item('social', '社保公积金', PiggyBank),
      item('adminasset', '行政资产', Package),
      // 保密区薪酬管理 (2026-12-21 V333; 2026-12-23 菜单整体自「财务」组挪来, 默认只授「人事」角色):
      // 与薪酬管理完全同构、数据全量隔离; 资料权限点 menu:payroll-confidential, 锁图标与本组图标区分
      item('payroll-confidential', '保密区薪酬管理', Lock),
    ],
  },
  {
    title: '系统',
    items: [
      // 系统管理: 应用目录已并入页内第 8 签 (/apps 重定向兜底, 2026-11-05)
      item('sysadmin', '系统管理', ShieldCheck),
    ],
  },
]

/**
 * 不进侧边栏、但路由仍生成的实页 (静态清单, 不是启停开关):
 * 这两页已实做完成但无入链 —— 书签/深链可直达; /contracts 与 /bank 同批留着,
 * 想恢复入口加回 MENU_GROUPS 一行即可
 * (flowform/flowdef/flowtodo 三页已随 V169 flow 退役删除, 审批记录「查看」改跳 /approval)。
 * 人事 2号独有页 (人事动态 / 统计五子页 / 仪表盘) 在企微口径下不占侧边栏, 页面保留待并线。
 */
export const HIDDEN_PAGES: { group: string; item: MenuItem }[] = [
  { group: '主业务', item: item('contracts', '客户合同', FileText) },
  { group: '主业务', item: item('bank', '银行流水', Landmark) },
]

/** 菜单全量展平 (含二级分组), 路由生成/测试/面包屑共用一份口径 */
export function flattenMenuGroups(groups: MenuGroup[] = MENU_GROUPS): { group: MenuGroup; item: MenuItem }[] {
  return groups.flatMap((g) => [
    ...g.items.map((i) => ({ group: g, item: i })),
    ...(g.children ?? []).flatMap((c) => c.items.map((i) => ({ group: g, item: i }))),
  ])
}

/** 分组标题 → 用于顶栏面包屑 (如 主业务/客户管理); 二级分组归到一级标题 */
export function groupOf(name: string): string {
  const hit = flattenMenuGroups().find((x) => x.item.name === name)
  return hit?.group.title
    ?? HIDDEN_PAGES.find((h) => h.item.name === name)?.group
    ?? ''
}

/**
 * 后端 `GET /api/sysadmin/me` 的 `role.menus` (U10 / 【权限闸口】L3):
 * `menu:` 去前缀 ++ 仅以 `page:` 出现的键, 管理员为 `['*']`。
 * **undefined = 这一轨拿不到权限上下文**。L25 兜底收紧: mock 轨判定放行不变
 * (PROMPT【权限闸口】「mock 轨恒放行、不参与权限验收」); 真轨不放行 —— 且真轨下
 * /me 回灌失败登录作废、老格式会话在路由守卫就被清掉, undefined 只剩 mock 轨会到达。
 */
export type MenuKeyList = string[] | undefined

/** 管理员会话判定 (menus 含 '*' 通配); undefined = 拿不到权限上下文, 一律非管理员 */
export function isAdmin(menus: MenuKeyList): boolean {
  return Array.isArray(menus) && menus.includes('*')
}

/** 这一个菜单键当前会话看得见吗 (`*` = 管理员全可见; 拿不到权限表 = mock 轨放行 / 真轨不放行, 与 hasPoint 同律) */
export function menuVisible(menus: MenuKeyList, key: string): boolean {
  if (!Array.isArray(menus)) return !AUTH_API_ON
  return isAdmin(menus) || menus.includes(key)
}

/** 侧边栏可见分组: 无权菜单项不渲染, 整组空了则组标题也不渲染 (L3, 甲方 0925-01#1 的可见效果) */
export function filterMenuGroups(menus: MenuKeyList): MenuGroup[] {
  return MENU_GROUPS
    .map((g) => {
      const children = (g.children ?? [])
        .map((c) => ({ ...c, items: c.items.filter((i) => menuVisible(menus, i.name)) }))
        .filter((c) => c.items.length > 0)
      return { ...g, items: g.items.filter((i) => menuVisible(menus, i.name)), children }
    })
    .filter((g) => g.items.length > 0 || g.children.length > 0)
}

/** 可见模块数 (壳子脚注那句「可见 N 个模块」的真数, 不是硬编码的「全部」) */
export function visibleMenuCount(menus: MenuKeyList): number {
  return filterMenuGroups(menus).reduce(
    (n, g) => n + g.items.length + (g.children ?? []).reduce((m, c) => m + c.items.length, 0),
    0,
  )
}

/**
 * 越权时的落地页 = 该角色第一个可见菜单 (pa 项目助理只有 projects 这类角色确实存在)。
 * 全组皆空时退回 '/' (首页子路由再折到 /mine) —— 调用方须把「要去的正是这个 home」放行, 否则重定向自环。
 */
export function homePath(menus: MenuKeyList): string {
  const first = filterMenuGroups(menus)[0]
  return first?.items[0]?.path ?? first?.children?.[0]?.items[0]?.path ?? '/'
}
