// 门户可见性口径 (F141) — SRC biz/portal.js portalAreaOff/portalNav/portalPathOff 与
// biz/supplier.js pendingSupplierPath 的本仓单源。侧边栏灰项、路由守卫、壳横幅共用这一份，
// 两处各写一遍迟早算出两个状态。
// 本仓门户已裁「产量填报」(AGENTS 有意偏离): SRC 的 area='work' 在本仓不存在，
// 受限档下因此没有可灰的导航项 (SRC 口径本就只灰 work、项目/结算照常)，壳横幅仍照 SRC 提示。
import type { Supplier } from '@/data/suppliers'
import {
  matLevel,
  matText,
  materialRows,
} from '@/biz/supplier';
import { SUPPLIER_STATES } from '@/biz/state-texts.gen';

type PortalArea = 'home' | 'projects' | 'settle' | 'profile'

interface PortalNavItem {
  path: string
  title: string
  area: PortalArea
  /** 首页只认精确匹配, 其余按路径前缀 (详情页 /portal/projects/:id 亮列表页, SRC portalNavOn) */
  exact?: boolean
  /** 此刻开不开; 不开时是原因文字, 开着是空串 */
  off?: string
}

interface PortalNavGroup {
  label: string
  items: PortalNavItem[]
}

/** 门户侧边栏 (导航项与 area 定义; 图标是组件层的事, 留给 PortalLayout 映射) */
export const PORTAL_NAV: PortalNavGroup[] = [
  {
    label: '门户',
    items: [
      { path: '/portal', title: '首页', area: 'home', exact: true },
      { path: '/portal/messages', title: '消息通知', area: 'home' },
    ],
  },
  { label: '我的项目', items: [{ path: '/portal/projects', title: '我的项目', area: 'projects' }] },
  { label: '结算', items: [{ path: '/portal/settle', title: '结算与对账', area: 'settle' }] },
  { label: '我的资料', items: [{ path: '/portal/profile', title: '我的资料', area: 'profile' }] },
]

interface PortalOffState {
  /** 材料过期 (受限) —— 降级不是踢出: 结算照常, 产量填报停 (本仓无此项) */
  blocked: boolean
  /** 主档待供应商完善 —— 只开 首页/消息/我的资料 */
  pending: boolean
}

/** 某一块此刻开不开，不开的话为什么 (SRC portalAreaOff 逐语义)。
 *  home/profile 恒开; pending 时项目/结算灰掉等确认;
 *  blocked 原停 area='work' (产量填报, 本仓已裁) —— 项目/结算照常, 结算停了整张单会卡死在「待供应商确认」。 */
export function portalAreaOff(area: PortalArea, st: PortalOffState): string {
  if (area === 'profile' || area === 'home') return ''
  if (st.pending) return '我方确认你的资料之后开放'
  return ''
}

/** 侧边栏每一项带上 off (不开的也照样列出来，灰掉并写明原因 —— 整块藏起来他只会以为门户没有结算入口) */
export function portalNav(st: PortalOffState): PortalNavGroup[] {
  return PORTAL_NAV.map((g) => ({
    ...g,
    items: g.items.map((i) => ({ ...i, off: portalAreaOff(i.area, st) })),
  }))
}

/** 这条门户路径此刻进不进得去 (路由守卫用，与侧边栏同一份口径)。返回原因，进得去返回空串 */
export function portalPathOff(path: string, st: PortalOffState): string {
  const p = String(path || '').split('?')[0] ?? ''
  const area = p.startsWith('/portal/projects/')
    ? 'projects'
    : PORTAL_NAV.flatMap((g) => g.items).find((i) => i.path === p)?.area
  return area ? portalAreaOff(area, st) : ''
}

/** 侧边栏哪一项该亮: 首页只认精确匹配, 其余前缀 (SRC portalNavOn) */
export function portalNavOn(item: PortalNavItem, path: string): boolean {
  const p = String(path || '').split('?')[0] ?? ''
  return item.exact ? p === item.path : p === item.path || p.startsWith(`${item.path}/`)
}

/** 待完善的供应商本人该被钉在的那一页 (SRC pendingSupplierPath)。
 *  钉住的是导航不是接口: 主档是空的，点进项目/结算看到的都是空页面，空页面看着像系统坏了。
 *  档案还没取回来时返回空 (= 不拦): 拦一个还不知道状态的人，等于把所有供应商都按未完善处理。 */
export function pendingSupplierPath(sid: string, suppliers: Supplier[]): string {
  if (!sid) return ''
  const row = suppliers.find((x) => x.id === sid)
  return row && row.status === SUPPLIER_STATES.pending ? '/portal/profile' : ''
}

/** 门户登录档的状态判定: pending = 主档「待供应商完善」;
 *  blocked = 任一真材料过期 (matLevel='expired'，与主站 F59 受限横幅同源现算; 合同行 2026-11-07 撤, 受限只看真材料, 与后端结算/加项目闸同口径)。
 *  档案缺失 (API 轨未就位/ sid 对不上) 两态都 false —— 中性放行，不误伤在合作的档。 */
export function portalState(sup: Supplier | null | undefined): PortalOffState {
  if (!sup) return { blocked: false, pending: false }
  return {
    blocked: matLevel(materialRows(sup)) === 'expired',
    pending: sup.status === SUPPLIER_STATES.pending,
  }
}

/** 受限横幅正文里的材料串: 「营业执照有效期 2026-09-05 已过期；…」(SRC matText) */
export function portalBlockedText(sup: Supplier): string {
  return matText(materialRows(sup))
}
