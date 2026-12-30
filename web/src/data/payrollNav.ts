/**
 * 薪酬导航定义与地址解析 —— 5 个一级签 / 10 个二级签的分组单源 + `?tab=&sub=` 合法化纯函数
 * (薪酬菜单重组 刀3 切片1; 分组表由计划档 §二 钦定, 不加不减; 设置精简刀B 薪酬设置签退役 11→10;
 * 薪资组并入考勤组刀再退「薪资组」签 10→9; 薪资设置签本刀新增 (薪资组签退役后复建新点) 9→10)。
 *
 * 为什么住 data 层而不是 SFC 里: 「读 query → 校验 → 默认落点」是纯函数, 逐行钉在
 * tests/payroll-nav-url.test.ts 比在组件里跑挂载测试便宜; 视图只消费不判断。
 *
 * 切片 4 起一级/二级签按权限点过滤 (payroll.nav.*): 过滤只发生在消费侧 (视图按点筛),
 * 本文件的定义保持全量 —— 别在这里写死可见性, 否则权限点表与签清单两处真值。
 */

/** 二级签定义 */
export interface PayrollSubTabDef {
  /** 地址栏 `sub=` 值 (稳定标识, 改文案不改它) */
  key: string
  label: string
}

/** 一级签定义 */
interface PayrollTabDef {
  /** 地址栏 `tab=` 值 (稳定标识, 改文案不改它) */
  key: string
  label: string
  /** 二级签清单; 空数组 = 一级签点进去直接出面板 (报表分析 / 操作记录) */
  subs: readonly PayrollSubTabDef[]
}

/** 一级签 → 二级签分组表 (计划档 §二 钦定; 一级 5 / 二级 10, 薪资组并入考勤组后退役 groups 签) */
export const PAYROLL_TABS = [
  {
    key: 'config',
    label: '薪资配置',
    subs: [
      { key: 'items', label: '薪资项目' },
      { key: 'templates', label: '计薪模板' },
      { key: 'settings', label: '薪资设置' },
      { key: 'archives', label: '薪资档案' },
    ],
  },
  {
    key: 'monthly',
    label: '计薪与发放',
    subs: [
      { key: 'monthly', label: '月度计薪单' },
      { key: 'pay', label: '工资发放' },
      { key: 'settlements', label: '离职结算' },
    ],
  },
  {
    key: 'slip',
    label: '电子工资条',
    subs: [
      { key: 'batches', label: '发放记录' },
      { key: 'feedbacks', label: '反馈记录' },
      { key: 'stats', label: '发放统计' },
    ],
  },
  { key: 'report', label: '报表分析', subs: [] },
  { key: 'oplog', label: '操作记录', subs: [] },
] as const satisfies readonly PayrollTabDef[]

export type PayrollTabKey = typeof PAYROLL_TABS[number]['key']
/** 分组表的一行 (窄类型: key 收成 PayrollTabKey 联合, 直传视图签行) */
type PayrollTabItem = typeof PAYROLL_TABS[number]

/** 默认落点: /payroll 首屏 = 薪资配置 → 薪资项目 (计划档 §3.1 第一行) */
export const DEFAULT_NAV = { tab: 'config', sub: 'items' } as const satisfies { tab: PayrollTabKey, sub: string }

/** 解析结果 (sub 为空串 = 该一级签无二级签, 如 report/oplog) */
interface PayrollNav {
  tab: PayrollTabKey
  sub: string
}

/** 路由 query 的最小结构面 (vue-router 的 LocationQuery 天然可赋值, 不引路由类型进 data 层) */
type PayrollNavQuery = Readonly<Record<string, string | null | (string | null)[] | undefined>>

/**
 * 旧扁平页签键 → 新 (一级, 二级) 落点。改造前的页签只活在组件内存里、没进过地址栏, 但计划档
 * §3.1 的例子表是按旧键写的 (`?tab=pay&sub=pay`), 且分享出去的地址要长期可用 —— 认这几个别名,
 * 新键命中优先于别名 (`monthly` 既是新一级键也是旧二级键, 两条路落点一致)。
 */
const LEGACY_TAB_ALIAS: Readonly<Record<string, PayrollNav | undefined>> = {
  items: { tab: 'config', sub: 'items' },
  templates: { tab: 'config', sub: 'templates' },
  // 旧 ?tab=groups 分享链接改指新「薪资设置」签 (薪资组签退役后本刀复建);
  // 不专门兼容 ?tab=config&sub=groups —— 该值走规则④落首个二级签 (items)
  groups: { tab: 'config', sub: 'settings' },
  archive: { tab: 'config', sub: 'archives' },
  // 设置精简刀B: 旧「薪酬设置」一级签退役, 旧 ?tab=settings 兜底转发默认签 (items);
  // ?tab=config&sub=settings 现为合法新签 (本刀复建), 不再走兜底
  monthly: { tab: 'monthly', sub: 'monthly' },
  pay: { tab: 'monthly', sub: 'pay' },
  report: { tab: 'report', sub: '' },
  oplog: { tab: 'oplog', sub: '' },
}

/** 一级签的二级签清单 (非法键给空数组, 调用方不必判空) */
export function subsOf(tab: PayrollTabKey): readonly PayrollSubTabDef[] {
  const def = PAYROLL_TABS.find((t) => t.key === tab)
  return def ? def.subs : []
}

/** 电子工资条旧二级签 key 清单 (原 /payslip 页签: 发放记录/反馈记录/发放统计) */
const SLIP_SUB_KEYS: readonly string[] = subsOf('slip').map((s) => s.key)

/**
 * 旧地址 `/payslip?tab=…` → 新落点 `/payroll?tab=slip&sub=…` (薪酬菜单重组 刀3 切片2)。
 * 映射规则 (tests/payslip-redirect.test.ts 逐行钉):
 * ① 无 tab → sub=batches (原页默认签);
 * ② tab=batches / feedbacks / stats → 同名子签;
 * ③ 其它任何值 (含旧地址里写过的 feedback 单数形、乱码、重复参数) → sub=batches。
 * 只认这三个键: `/payslip` 存在的全部历史就是这三签, 不给未知值编造落点。
 */
export function resolvePayslipRedirect(query: PayrollNavQuery = {}): string {
  const raw = firstValue(query.tab)
  const sub = SLIP_SUB_KEYS.includes(raw) ? raw : (SLIP_SUB_KEYS[0] ?? 'batches')
  return `/payroll?tab=slip&sub=${sub}`
}

/** query 值取首个字符串 (重复参数/空值一律折空串) */
function firstValue(value: PayrollNavQuery[string]): string {
  if (Array.isArray(value)) return typeof value[0] === 'string' ? value[0] : ''
  return typeof value === 'string' ? value : ''
}

/**
 * 地址 → 生效 (一级, 二级) 签。规则 (计划档 §3.1 例子表逐行钉):
 * ① 不存在的 tab 键落默认 { config, items } —— 不白屏不报错;
 * ② 旧扁平键 (items/pay/archive…) 按别名折成新落点, 别名自带默认二级签;
 * ③ 无二级签的 tab (report/oplog) 忽略 sub, 返回空串;
 * ④ tab 合法但 sub 不属于该 tab → 落该 tab 首个二级签。
 */
export function resolveNav(query: PayrollNavQuery = {}): PayrollNav {
  const rawTab = firstValue(query.tab)
  const rawSub = firstValue(query.sub)
  const known = PAYROLL_TABS.find((t) => t.key === rawTab)
  const legacy = LEGACY_TAB_ALIAS[rawTab]
  const tab: PayrollTabKey = known?.key ?? legacy?.tab ?? DEFAULT_NAV.tab
  const subs = subsOf(tab)
  if (subs.length === 0) return { tab, sub: '' }
  // 别名命中的二级签只在该别名指向本 tab 时作兜底 (否则 sub 与 tab 不配套, 按规则④落首个)
  const first = subs[0]?.key ?? ''
  const fallback = legacy && legacy.tab === tab ? legacy.sub : first
  const sub = subs.some((s) => s.key === rawSub) ? rawSub : fallback
  return { tab, sub }
}

// ──── 权限点映射与可见性过滤 (切片 4; 点形态 payroll.nav.<tab>[.<sub>], 词表在 permPoints.ts) ────

/** 点判定谓词 (与 auth.hasPoint 同形; 不引 store 类型进 data 层, 单测直接喂纯函数) */
type HasPoint = (point: string) => boolean

/** 一级签权限点: `payroll.nav.<tab>` */
export function tabPoint(tab: PayrollTabKey): string {
  return `payroll.nav.${tab}`
}

/** 二级签权限点: `payroll.nav.<tab>.<sub>` */
export function subPoint(tab: PayrollTabKey, sub: string): string {
  return `payroll.nav.${tab}.${sub}`
}

/**
 * 可见一级签 —— **只看一级点**: 一级点有、二级点全无的签仍可见 (点进去二级签行为空, 内容区出空态),
 * 与计划档 §3.2 第二行同口径 (「有配置 + 月度计薪单两个点 → 只渲染月度计薪单一个二级签」)。
 * 出参保留分组表的窄类型 (key 是 PayrollTabKey 联合), 视图签行直接吃。
 */
export function visibleTabs(hasPoint: HasPoint): PayrollTabItem[] {
  return PAYROLL_TABS.filter((t) => hasPoint(tabPoint(t.key)))
}

/** 某一级签的可见二级签 (顺序照分组表; 只认二级点) */
export function visibleSubs(tab: PayrollTabKey, hasPoint: HasPoint): PayrollSubTabDef[] {
  return subsOf(tab).filter((s) => hasPoint(subPoint(tab, s.key)))
}

/** 可见导航解析结果 (`tab: null` = 一个一级签的权限点都没有 → 页面出无权限空态) */
interface VisibleNav {
  tab: PayrollTabKey | null
  sub: string
}

/**
 * 地址 + 权限 → 生效可见 (一级, 二级) 签。规则 (计划档 §3.2 逐行钉):
 * ① 先照 resolveNav 合法化地址 (非法键/旧别名先折正), 再按可见签修正;
 * ② 请求的一级签无一级点 → 落**第一个有权看的一级签** (一个都没有 → `{ tab: null, sub: '' }`);
 * ③ 请求的二级签无点 → 落该一级签**第一个有权看的二级签**;
 * ④ 该一级签一个可见二级签都没有 → `sub: ''` (无二级签的 report/oplog 天然如此; 有二级签但全无点的
 *    一级签也走这条 —— 一级签照显, 内容区由视图出空态)。
 */
export function resolveVisibleNav(query: PayrollNavQuery = {}, hasPoint: HasPoint): VisibleNav {
  const tabs = visibleTabs(hasPoint)
  const first = tabs[0]
  if (!first) return { tab: null, sub: '' }
  const want = resolveNav(query)
  const tab: PayrollTabKey = tabs.some((t) => t.key === want.tab) ? want.tab : first.key
  const subs = visibleSubs(tab, hasPoint)
  if (subs.length === 0) return { tab, sub: '' }
  const sub = subs.some((s) => s.key === want.sub) ? want.sub : (subs[0]?.key ?? '')
  return { tab, sub }
}
