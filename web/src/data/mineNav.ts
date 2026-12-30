/**
 * 员工中心导航定义与地址解析 —— 5 个一级签 / 审批签 2 个二级签的单源
 * + `?tab=&sub=` 合法化纯函数 (2026-11-15 员工中心优化刀1: 切片1 建签表;
 * 签清单由计划档 §二 钦定, 不加不减; 工作汇报 2026-12-24 升个人中心一级菜单迁出;
 * 全员统计签随 D21 下线 2026-11-30; 接入密钥签 2026-12-21 末位追加)。
 *
 * 为什么住 data 层而不是 SFC 里: 「读 query → 校验 → 默认落点」是纯函数, 逐行钉在
 * tests/mine-nav-url.test.ts 比在组件里跑挂载测试便宜; 视图只消费不判断 (照 data/payrollNav 范式)。
 */

/** 一级签 key (地址栏 `tab=` 值; 稳定标识, 改文案不改它) */
export type MineTabKey = 'approval' | 'attendance' | 'payslip' | 'asset' | 'aikey'

/** 二级签 key (地址栏 `sub=` 值; 各一级签只认自己 subs 清单里的键) */
export type MineSubKey = 'todo' | 'mine'

/** 审批签二级签 key 子集 (面板映射用, 值域收窄) */
export type MineApprovalSubKey = Extract<MineSubKey, 'todo' | 'mine'>

/** 二级签定义 */
export interface MineSubTabDef {
  key: MineSubKey
  label: string
}

/** 一级签定义 */
interface MineTabDef {
  key: MineTabKey
  label: string
  /** 二级签清单; 空数组 = 一级签点进去直接出面板 */
  subs: readonly MineSubTabDef[]
}

/** 审批签二级签 (计划档 §二: 待我审批 | 我发起的) */
export const MINE_APPROVAL_SUBS: readonly MineSubTabDef[] = [
  { key: 'todo', label: '待我审批' },
  { key: 'mine', label: '我发起的' },
]

/** 一级签分组表 (计划档 §二 钦定; 顺序固定) */
export const MINE_TABS: readonly MineTabDef[] = [
  { key: 'approval', label: '审批', subs: MINE_APPROVAL_SUBS },
  { key: 'attendance', label: '考勤', subs: [] },
  { key: 'payslip', label: '工资条', subs: [] },
  { key: 'asset', label: '我的资产', subs: [] },
  { key: 'aikey', label: '接入密钥', subs: [] },
]

/** 解析结果 (sub 空串 = 该一级签无二级签, 如考勤/工资条) */
interface MineNav {
  tab: MineTabKey
  sub: MineSubKey | ''
}

/** 默认落点: /mine 首屏 = 审批 · 待我审批 */
export const DEFAULT_NAV = { tab: 'approval', sub: 'todo' } as const satisfies MineNav

/** 路由 query 的最小结构面 (vue-router 的 LocationQuery 天然可赋值, 不引路由类型进 data 层) */
type MineNavQuery = Readonly<Record<string, string | null | (string | null)[] | undefined>>

/** query 值取首个字符串 (重复参数/空值一律折空串) */
function firstValue(value: MineNavQuery[string]): string {
  if (Array.isArray(value)) return typeof value[0] === 'string' ? value[0] : ''
  return typeof value === 'string' ? value : ''
}

/**
 * 地址 → 生效 (一级, 二级) 签。规则 (tests/mine-nav-url.test.ts 逐行钉):
 * ① 不存在的一级键落默认 { approval, todo } —— 不白屏不报错;
 * ② 无二级签的一级签忽略 sub, 返回空串 (别的签遗留的 sub 不跟着漂回来);
 * ③ 有二级签的一级签按**该签自己的 subs 清单**校验, 非法/缺省落该签首个二级签。
 */
export function resolveMineNav(query: MineNavQuery = {}): MineNav {
  const rawTab = firstValue(query.tab)
  const tab = MINE_TABS.find((t) => t.key === rawTab)?.key ?? DEFAULT_NAV.tab
  const subs = MINE_TABS.find((t) => t.key === tab)?.subs ?? []
  if (!subs.length) return { tab, sub: '' }
  const rawSub = firstValue(query.sub)
  const sub = subs.find((s) => s.key === rawSub)?.key ?? subs[0]?.key ?? ''
  return { tab, sub }
}