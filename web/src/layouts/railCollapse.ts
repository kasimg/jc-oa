// 侧边栏一级分组折叠 — F150（甲方 0923-2#7「左侧侧边栏需要支持伸缩折叠功能。
// 除主业务外，其他的所有一级菜单默认折叠起来」）。
// 口径照 SRC nav.js 的 groupOpen：主业务默认展开、其余默认折叠；人手 toggle 过的记
// localStorage。2026-11-04 起当前页所在分组不再强制展开（多标签裁撤同批拍板）：手动收起
// 当前组即刻生效；「从消息、面包屑跳进来左边找不到自己在哪」由 MainLayout watch activeGroup
// 跳到哪组自动展开哪组兜住。菜单管理把「主业务」改了名的话，默认展开的是排第一的那组
// （tests/rail-collapse.test.ts 钉住）。
// 纯函数模块，不 import 任何数据层 —— MainLayout 是 router 静态依赖，挂业务数据要延迟引（契约 §5-B9）。

/** 默认展开的分组名（按分组名判定而非顺序；SRC nav.js DEFAULT_OPEN_GROUP 同名同值） */
export const DEFAULT_OPEN_GROUP = '主业务'

/** 折叠态存档键。带本仓域前缀（SRC 是 'oa-nav-open'，勿复用也不共用 session 键） */
export const RAIL_OPEN_KEY = 'oa-copy.rail-open'

/** 整栏收起/展开存档键（主站 / 供应商门户各自独立，避免互相覆盖） */
export const RAIL_COLLAPSED_KEY = 'oa-copy.rail-collapsed'
export const PORTAL_RAIL_COLLAPSED_KEY = 'oa-copy.portal-rail-collapsed'

/** 主站三态布局偏好：expanded(48+48+182=278px) / rails(48+48=96px) / minimal(48px) */
export type RailLayoutMode = 'expanded' | 'rails' | 'minimal'
export const RAIL_LAYOUT_MODE_KEY = 'oa-copy.rail-layout-mode'

export function readRailCollapsed(key = RAIL_COLLAPSED_KEY): boolean {
  try {
    return localStorage.getItem(key) === '1'
  } catch {
    return false
  }
}

export function writeRailCollapsed(collapsed: boolean, key = RAIL_COLLAPSED_KEY): void {
  try {
    localStorage.setItem(key, collapsed ? '1' : '0')
  } catch {
    /* 隐私模式存不了就算了 */
  }
}

export function readRailLayoutMode(): RailLayoutMode {
  try {
    const raw = localStorage.getItem(RAIL_LAYOUT_MODE_KEY)
    if (raw === 'expanded' || raw === 'rails' || raw === 'minimal') return raw
    return readRailCollapsed() ? 'minimal' : 'expanded'
  } catch {
    return 'expanded'
  }
}

export function writeRailLayoutMode(mode: RailLayoutMode): void {
  try {
    localStorage.setItem(RAIL_LAYOUT_MODE_KEY, mode)
    writeRailCollapsed(mode === 'minimal')
  } catch {
    /* 隐私模式存不了就算了 */
  }
}

/** 一键极简切换：记住进入 minimal 前的非极简态，再次切换原样恢复（刷新直接进入 minimal 时默认恢复 expanded） */
export function nextRailToggleMode(
  current: RailLayoutMode,
  lastNonMinimal: 'expanded' | 'rails',
): { mode: RailLayoutMode; lastNonMinimal: 'expanded' | 'rails' } {
  if (current === 'minimal') {
    return { mode: lastNonMinimal, lastNonMinimal }
  }
  return { mode: 'minimal', lastNonMinimal: current }
}

/** 人手 toggle 过的记录：{ 组名: 展开? }。没出现过的组走默认规则 */
export type RailSaved = Record<string, boolean>

export function readRailSaved(): RailSaved {
  try {
    const raw = localStorage.getItem(RAIL_OPEN_KEY)
    return raw ? (JSON.parse(raw) as RailSaved) : {}
  } catch {
    return {}
  }
}

export function writeRailSaved(saved: RailSaved): void {
  try {
    localStorage.setItem(RAIL_OPEN_KEY, JSON.stringify(saved))
  } catch {
    /* 隐私模式存不了就算了 */
  }
}

/** 这一组此刻展开吗。saved = 人手改过的，groups = 全部组名（按显示顺序） */
export function groupOpen(
  g: string,
  { saved = {}, groups = [] }: { saved?: RailSaved; groups?: string[] } = {},
): boolean {
  if (Object.hasOwn(saved, g)) return !!saved[g]
  const home = groups.includes(DEFAULT_OPEN_GROUP) ? DEFAULT_OPEN_GROUP : groups[0]
  return g === home
}
