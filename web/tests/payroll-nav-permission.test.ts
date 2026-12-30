// 薪酬页签按权限点显隐 (薪酬菜单重组 刀3 切片4) — 逐行钉计划档 §3.2 例子表:
// 「一级点管一级签, 二级点管二级签, 无权落点 = 该用户第一个可看签」全是 data/payrollNav 的纯函数,
// 组件只消费; 表格每一行一条断言。另钉三条口径: ① 一级签可见性只看一级点 (二级点全无也照显);
// ② 无任何一级点 → tab: null 标记 (视图出无权限空态); ③ 管理员 hasPoint 恒 true → 全量可见。
import { describe, expect, it } from 'vitest'
import { PT } from '@/permPoints'
import {
  PAYROLL_TABS, resolveVisibleNav, subPoint, tabPoint, visibleSubs, visibleTabs,
} from '@/data/payrollNav'

/** 授这些点, 其余全无 (与 auth.hasPoint 同形的纯谓词) */
const granting = (...points: string[]): ((p: string) => boolean) => {
  const set = new Set(points)
  return (p) => set.has(p)
}
/** 管理员口径: hasPoint 恒 true */
const ALL = (): boolean => true
/** 典型角色: 一套一级点 + 全部二级点 (切片 3 迁移给现有能看 payroll 的角色授的就是这套) */
const FULL_SET = [
  ...PAYROLL_TABS.map((t) => `payroll.nav.${t.key}`),
  ...PAYROLL_TABS.flatMap((t) => t.subs.map((s) => `payroll.nav.${t.key}.${s.key}`)),
]

describe('权限点映射 (payroll.nav.<tab>[.<sub>])', () => {
  it('一级签点 = payroll.nav.<tab>', () => {
    expect(tabPoint('config')).toBe('payroll.nav.config')
    expect(tabPoint('monthly')).toBe('payroll.nav.monthly')
    expect(tabPoint('oplog')).toBe('payroll.nav.oplog')
  })

  it('二级签点 = payroll.nav.<tab>.<sub>', () => {
    expect(subPoint('config', 'items')).toBe('payroll.nav.config.items')
    expect(subPoint('monthly', 'pay')).toBe('payroll.nav.monthly.pay')
    expect(subPoint('slip', 'batches')).toBe('payroll.nav.slip.batches')
  })

  it('15 个点全在 permPoints.PT 词表里 (定义侧与词表不脱节; settings 新点本刀复建, groups 点退役)', () => {
    const derived = [
      ...PAYROLL_TABS.map((t) => tabPoint(t.key)),
      ...PAYROLL_TABS.flatMap((t) => t.subs.map((s) => subPoint(t.key, s.key))),
    ]
    expect(derived).toHaveLength(15)
    expect(derived.filter((p) => PT[p as keyof typeof PT] !== p)).toEqual([])
  })
})

describe('visibleTabs — 一级签可见性只看一级点', () => {
  it('全授 → 5 个一级签 (顺序照分组表)', () => {
    expect(visibleTabs(granting(...FULL_SET)).map((t) => t.key))
      .toEqual(['config', 'monthly', 'slip', 'report', 'oplog'])
  })

  it('只授 payroll.nav.config → 只剩薪资配置 (计划档 §3.2 第一行)', () => {
    expect(visibleTabs(granting('payroll.nav.config')).map((t) => t.key)).toEqual(['config'])
  })

  it('一个都不授 → 0 个', () => {
    expect(visibleTabs(granting())).toEqual([])
  })

  it('只给二级点不给一级点 → 该一级签不可见 (一级只看一级点)', () => {
    const onlySubs = granting('payroll.nav.monthly.monthly', 'payroll.nav.monthly.pay')
    expect(visibleTabs(onlySubs)).toEqual([])
  })

  it('一级点有、二级点全无 → 一级签照显 (内容区由视图出空态)', () => {
    const onlyMonthTabPoint = granting('payroll.nav.monthly')
    expect(visibleTabs(onlyMonthTabPoint).map((t) => t.key)).toEqual(['monthly'])
    expect(visibleSubs('monthly', onlyMonthTabPoint)).toEqual([])
  })

  it('管理员 (hasPoint 恒 true) → 5 个全可见', () => {
    expect(visibleTabs(ALL)).toHaveLength(5)
  })
})

describe('visibleSubs — 二级签只认二级点', () => {
  it('全授 → 各一级签的二级签照分组表全量', () => {
    expect(visibleSubs('config', granting(...FULL_SET)).map((s) => s.key))
      .toEqual(['items', 'templates', 'settings', 'archives'])
    expect(visibleSubs('monthly', granting(...FULL_SET)).map((s) => s.key))
      .toEqual(['monthly', 'pay', 'settlements'])
    expect(visibleSubs('slip', granting(...FULL_SET)).map((s) => s.key))
      .toEqual(['batches', 'feedbacks', 'stats'])
  })

  it('无二级签的一级签恒空 (report/oplog 定义里就没有)', () => {
    expect(visibleSubs('report', ALL)).toEqual([])
    expect(visibleSubs('oplog', ALL)).toEqual([])
  })
})

describe('resolveVisibleNav — 计划档 §3.2 例子表逐行', () => {
  it('只有薪资配置的点 → 落薪资配置 + 其首个可见二级签', () => {
    const has = granting('payroll.nav.config', 'payroll.nav.config.items')
    expect(resolveVisibleNav({}, has)).toEqual({ tab: 'config', sub: 'items' })
  })

  it('只有 config 点 + 请求 ?tab=monthly → 落 config + 首个可见 sub', () => {
    const has = granting('payroll.nav.config', 'payroll.nav.config.archives')
    expect(resolveVisibleNav({ tab: 'monthly', sub: 'pay' }, has)).toEqual({ tab: 'config', sub: 'archives' })
  })

  it('config + 仅 monthly 二级点 (无一级 monthly 点) → monthly 不可见, 落 config', () => {
    const has = granting('payroll.nav.config', 'payroll.nav.config.items', 'payroll.nav.monthly.monthly')
    expect(resolveVisibleNav({ tab: 'monthly', sub: 'monthly' }, has)).toEqual({ tab: 'config', sub: 'items' })
  })

  it('config + monthly 一级点 + 只有 monthly.monthly 子点 → ?tab=monthly&sub=pay 落 monthly/monthly', () => {
    // 计划档 §3.2 第二行: 「有薪资配置 + 月度计薪单两个点 → 只渲染月度计薪单一个二级签」
    const has = granting(
      'payroll.nav.config', 'payroll.nav.config.items',
      'payroll.nav.monthly', 'payroll.nav.monthly.monthly',
    )
    expect(resolveVisibleNav({ tab: 'monthly', sub: 'pay' }, has)).toEqual({ tab: 'monthly', sub: 'monthly' })
  })

  it('一个点都没有 → 返回无可用标记 { tab: null, sub: \'\' }', () => {
    expect(resolveVisibleNav({ tab: 'config', sub: 'items' }, granting())).toEqual({ tab: null, sub: '' })
    expect(resolveVisibleNav({}, granting())).toEqual({ tab: null, sub: '' })
  })

  it('请求 ?tab=report (有点) → report + 空 sub (无二级签)', () => {
    const has = granting('payroll.nav.report')
    expect(resolveVisibleNav({ tab: 'report', sub: 'anything' }, has)).toEqual({ tab: 'report', sub: '' })
  })

  it('管理员 (hasPoint 恒 true) → 地址照原样生效', () => {
    expect(resolveVisibleNav({}, ALL)).toEqual({ tab: 'config', sub: 'items' })
    expect(resolveVisibleNav({ tab: 'monthly', sub: 'pay' }, ALL)).toEqual({ tab: 'monthly', sub: 'pay' })
    expect(resolveVisibleNav({ tab: 'slip', sub: 'stats' }, ALL)).toEqual({ tab: 'slip', sub: 'stats' })
    expect(resolveVisibleNav({ tab: 'oplog' }, ALL)).toEqual({ tab: 'oplog', sub: '' })
  })
})

describe('resolveVisibleNav — 边界形态', () => {
  it('旧扁平键别名照 resolveNav 折正后再按权限修正', () => {
    const has = granting('payroll.nav.config', 'payroll.nav.config.archives')
    expect(resolveVisibleNav({ tab: 'archive' }, has)).toEqual({ tab: 'config', sub: 'archives' })
  })

  it('一级点有、该签二级点全无 → sub 为空串 (视图出「暂无可见的页签」空态)', () => {
    const has = granting('payroll.nav.config', 'payroll.nav.slip')
    expect(resolveVisibleNav({ tab: 'config', sub: 'items' }, has)).toEqual({ tab: 'config', sub: '' })
  })

  it('无可看签时请求 report/oplog 也落无可用标记, 不漏出定义表', () => {
    expect(resolveVisibleNav({ tab: 'oplog' }, granting())).toEqual({ tab: null, sub: '' })
    expect(resolveVisibleNav({ tab: 'report', sub: 'x' }, granting())).toEqual({ tab: null, sub: '' })
  })

  it('可看签不含请求签时落第一个可看签 (顺序照分组表, 不按授点顺序)', () => {
    expect(resolveVisibleNav({ tab: 'oplog' }, granting('payroll.nav.slip'))).toEqual({ tab: 'slip', sub: '' })
  })
})
