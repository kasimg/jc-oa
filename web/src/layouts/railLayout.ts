// 双 48px 竖栏布局纯函数模块 — 短名称映射、两级功能页签结构与已迁移中心清单。
// 零数据层依赖（MainLayout 是 router 静态依赖，勿在此 import src/data/*）。
import type { Component } from 'vue'
import {
  Activity,
  Archive,
  ArrowLeftRight,
  BarChart3,
  Briefcase,
  CalendarDays,
  CalendarRange,
  FileSpreadsheet,
  FileText,
  FolderKanban,
  Heart,
  LayoutDashboard,
  List,
  MapPin,
  Network,
  PieChart,
  Settings,
  Settings2,
  Tag,
  TrendingUp,
  UserCheck,
  UserMinus,
  UserPlus,
  Users,
} from 'lucide-vue-next'
import { CENTER_CHILDREN, CENTER_TABS } from '@/router/centers'

export interface RailSubTab {
  /** 路由 name 或分组唯一键 */
  name: string
  /** 完整名称（悬停 title 展示） */
  title: string
  /** 48px 竖栏短名称（≤ 4 字） */
  shortLabel: string
  /** 目标路径（分组节点或页内回调节点可省略） */
  path?: string
  /** 图标（可选） */
  icon?: Component
  /** 显式激活态（页内切换目的地使用；未传时按 route.name 判定） */
  active?: boolean
  /** 页内切换回调（存在时渲染 button 而非 RouterLink） */
  onSelect?: () => void
  /** 二级子页签（存在时在本栏内纵向展开/折叠） */
  children?: RailSubTab[]
}

const GROUP_SHORT_LABELS: Record<string, string> = {
  个人中心: '个人',
  主业务: '业务',
  财务: '财务',
  行政: '行政',
  人力资源管理中心: '人事',
  系统: '系统',
}

const MENU_SHORT_LABELS: Record<string, string> = {
  mine: '员工',
  workreport: '汇报',
  'base-daily': '填报',
  messages: '消息',
  task: '任务',
  demand: '需求',
  customers: '客户',
  inquiry: '询价',
  pricinghistory: '计价',
  projects: '项目',
  suppliers: '供应',
  base: '基地',
  'base-operating': '经营',
  settle: '结算',
  ar: '收款',
  ap: '付款',
  cost: '成本',
  invoices: '票据',
  finboard: '财看',
  timeline: '时间',
  operating: '总览',
  reconcile: '对账',
  reconcileexceptions: '异常',
  reim: '报销',
  exptree: '支类',
  coacct: '账户',
  acctsubject: '科目',
  payroll: '薪酬',
  assets: '资产',
  kbfiles: '制度',
  kbfiletree: '云盘',
  org: '组织',
  personnel: '花名',
  attendance: '考勤',
  recruitment: '招聘',
  approval: '审批',
  stats: '统计',
  econtract: '合同',
  social: '社保',
  adminasset: '行资',
  'payroll-confidential': '保薪',
  sysadmin: '系统',
}

const SUBTAB_SHORT_LABELS: Record<string, string> = {
  projects: '列表',
  board: '进度',
  boardfin: '收支',
  org: '树形',
  orgchart: '架构',
  orgworkplace: '地点',
  orglabels: '标签',
  orgpositions: '职位',
  orgsettings: '设置',
  personnel: '花名',
  personnelintent: '入职',
  personnelcontract: '合同',
  personnelprobation: '转正',
  personneldeparture: '离职',
  personneltransfer: '异动',
  personneldynamic: '动态',
  personnelcare: '关怀',
  attendance: '统计',
  attendanceconfig: '管理',
  attendanceleave: '假期',
  report: '仪表',
  statsummary: '总览',
  statdistribution: '构成',
  stattrend: '趋势',
  statannual: '年度',
  statreport: '报表',
}

const SUBTAB_ICONS: Record<string, Component> = {
  projects: List,
  board: FolderKanban,
  boardfin: TrendingUp,
  org: Network,
  orgchart: Archive,
  orgworkplace: MapPin,
  orglabels: Tag,
  orgpositions: Briefcase,
  orgsettings: Settings,
  personnel: Users,
  personnelintent: UserPlus,
  personnelcontract: FileText,
  personnelprobation: UserCheck,
  personneldeparture: UserMinus,
  personneltransfer: ArrowLeftRight,
  personneldynamic: Activity,
  personnelcare: Heart,
  attendance: BarChart3,
  attendanceconfig: Settings2,
  attendanceleave: CalendarDays,
  report: LayoutDashboard,
  statsummary: BarChart3,
  statdistribution: PieChart,
  stattrend: TrendingUp,
  statannual: CalendarRange,
  statreport: FileSpreadsheet,
}

/** 分组短名称（未登记时截前 2 字） */
export function shortGroupLabel(title: string): string {
  return GROUP_SHORT_LABELS[title] ?? title.slice(0, 2)
}

/** 菜单项短名称（未登记时截前 2 字，保证 ≤ 4 字不合并） */
export function shortMenuLabel(title: string, name?: string): string {
  if (name && MENU_SHORT_LABELS[name]) return MENU_SHORT_LABELS[name]
  return title.slice(0, 2)
}

/**
 * 已迁入第二条 48px 竖栏的路由级中心容器。
 * 后续工单迁完对应中心后，只需在此登记中心键并移除对应子页的 <CenterTabs />。
 */
export const MIGRATED_CENTERS: ReadonlySet<string> = new Set([
  'projects',
  'org',
  'personnel',
  'attendance',
  'stats',
])

const CENTER_BASE_PATHS: Record<string, string> = {
  projects: '/projects',
  org: '/org',
  personnel: '/personnel',
  attendance: '/attendance',
  stats: '/stats',
}

function buildCenterSubTabs(centerKey: string): RailSubTab[] {
  const basePath = CENTER_BASE_PATHS[centerKey] ?? `/${centerKey}`
  const tabs = CENTER_TABS[centerKey] ?? []
  const children = CENTER_CHILDREN[centerKey] ?? []
  return tabs.map((t) => {
    const child = children.find((c) => c.name === t.name)
    const suffix = child?.suffix ?? ''
    const path = suffix ? `${basePath}/${suffix}` : basePath
    return {
      name: t.name,
      title: t.label,
      shortLabel: SUBTAB_SHORT_LABELS[t.name] ?? t.label.slice(0, 2),
      path,
      icon: SUBTAB_ICONS[t.name],
    }
  })
}

export type ModuleColorKey = 'personal' | 'business' | 'finance' | 'admin' | 'hr' | 'system'

const GROUP_COLOR_KEYS: Record<string, ModuleColorKey> = {
  个人中心: 'personal',
  主业务: 'business',
  财务: 'finance',
  行政: 'admin',
  人力资源管理中心: 'hr',
  系统: 'system',
}

export const MODULE_COLOR_VARS: Record<ModuleColorKey, { color: string; soft: string }> = {
  personal: { color: 'var(--color-mod-personal)', soft: 'var(--color-mod-personal-soft)' },
  business: { color: 'var(--color-mod-business)', soft: 'var(--color-mod-business-soft)' },
  finance: { color: 'var(--color-mod-finance)', soft: 'var(--color-mod-finance-soft)' },
  admin: { color: 'var(--color-mod-admin)', soft: 'var(--color-mod-admin-soft)' },
  hr: { color: 'var(--color-mod-hr)', soft: 'var(--color-mod-hr-soft)' },
  system: { color: 'var(--color-mod-system)', soft: 'var(--color-mod-system-soft)' },
}

/** 一级模块分组标题 → 语义色键（未登记时兜底为 business） */
export function resolveGroupColorKey(title: string): ModuleColorKey {
  return GROUP_COLOR_KEYS[title] ?? 'business'
}

/** 按一级菜单键解析其静态路由级二级功能页签（供单栏导航常驻显性折叠箭头与展开态渲染） */
export function resolveMenuSubTabs(menuKey: string): RailSubTab[] {
  if (!menuKey || !MIGRATED_CENTERS.has(menuKey)) return []
  return buildCenterSubTabs(menuKey)
}

/** 根据当前路由名解析二级功能页签；未迁移或无页签时返回空数组 */
export function resolveSubTabs(routeName: string): RailSubTab[] {
  if (!routeName) return []
  for (const centerKey of MIGRATED_CENTERS) {
    const tabs = CENTER_TABS[centerKey] ?? []
    if (tabs.some((t) => t.name === routeName)) {
      return buildCenterSubTabs(centerKey)
    }
  }
  return []
}
