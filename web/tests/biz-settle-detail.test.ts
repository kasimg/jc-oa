// F81 申请明细抽屉的规则层单测 (diff-R13 §3 18/20/21/22)
// 抽屉只渲染，判据全在 src/biz/settle.ts + src/biz/people.ts：「后续：X → Y」、按单位的结算数量、
// 配置价、节点候选人这四样一旦散回组件，项目详情与结算管理两处就会对同一张单各说一套。
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { applyPendingAfter, byUnit, lineListPrice, unitText } from '@/biz/settle'
import { approverPersons, supplierPersons } from '@/biz/people'
import { SETTLE_APPLIES } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { injectSystemBaseline } from './fixtures/system-baseline'

// 账号/角色表出厂恒空 (2026-10-21 演示行清出 src): 「节点上写得出具体的人」那组用例要吃到账号表, 模块顶层灌夹具基线
injectSystemBaseline()

const ap = (state: string, over: Partial<SettleApply> = {}): SettleApply =>
  ({ id: 'SA-X', state, pm: '沈枭雄', sup: 'S001', ...over } as SettleApply)

describe('applyPendingAfter — kv「当前节点（后续：…）」', () => {
  it('从当前节点之后开始，不含自己（待商务审批 → 后续三格）', () => {
    expect(applyPendingAfter(ap('待商务审批')).map((n) => n.n)).toEqual(['供应商确认', '总经办审批', '财务审批'])
    expect(applyPendingAfter(ap('待总经办审批')).map((n) => n.n)).toEqual(['财务审批'])
    expect(applyPendingAfter(ap('待财务审批')).map((n) => n.n)).toEqual([])
  })
  it('草稿的后续从商务审批起（SRC 的 applyPending 先滤 PM 提交再 slice(1)，会多吃掉这一格）', () => {
    expect(applyPendingAfter(ap('草稿')).map((n) => n.n)).toEqual(['商务审批', '供应商确认', '总经办审批', '财务审批'])
  })
  it('已结算没有后续；链外「已回退」也没有 —— 它停在发起人手上，全链重走', () => {
    expect(applyPendingAfter(ap('已结算'))).toEqual([])
    expect(applyPendingAfter(ap('已回退'))).toEqual([])
    expect(applyPendingAfter(ap('别处的状态值'))).toEqual([])
  })
  it('真 seed 每一档的后续里都不含它自己当前的节点', () => {
    for (const a of SETTLE_APPLIES) {
      expect(applyPendingAfter(a).map((n) => n.state)).not.toContain(a.state)
    }
  })
})

describe('byUnit + unitText — kv「结算数量（按单位）」', () => {
  it('先数量后单位、千分位、多单位用「 / 」连（0924-01）', () => {
    expect(unitText(byUnit([['条', 1000], ['帧', 200], ['条', 24]]))).toBe('1,024 条 / 200 帧')
  })
  it('数量为 0 的单位不出现；没有单位名的行不计；一个都没有写「—」', () => {
    expect(unitText(byUnit([['条', 0], ['', 50]]))).toBe('—')
    expect(unitText({})).toBe('—')
    expect(unitText(null)).toBe('—')
  })
  it('真 seed 每一档都出「数量 单位」，不回退成旧的「条: 8」写法', () => {
    for (const a of SETTLE_APPLIES) {
      const t = unitText(byUnit(a.lines.map((l) => [l.unit, l.qty] as [string, number])))
      expect(t).toMatch(/^[\d,]+ \S+$/)
    }
  })
})

describe('lineListPrice — 配置价只读申请落库快照 (缺失不以现价冒充)', () => {
  const snap = (listPrice: unknown): number | null => lineListPrice({ listPrice } as never)
  it('行上有 listPrice 快照读快照 (数字/字符串均转数值)', () => {
    expect(snap(0.9)).toBe(0.9)
    expect(snap('0.85')).toBe(0.85)
  })
  it('缺失/空快照返回 null (历史行不拿项目现价补, 弹窗只写「已改价」不带价)', () => {
    expect(snap(undefined)).toBeNull()
    expect(snap('')).toBeNull()
  })
  it('非法快照返回 null 不猜价', () => {
    expect(snap('abc')).toBeNull()
  })
})

describe('审批节点候选人（0924-2 第 4 条：节点上写得出具体的人）', () => {
  it('财务/总经办按角色码现算，姓名带账号；无名或停用的不算候选', () => {
    const fin = approverPersons('finance')
    expect(fin.some((p) => p.name === '周敏' && p.acct === 'zhoumin')).toBe(true)
    expect(fin.every((p) => p.name.trim() !== '')).toBe(true)
    expect(approverPersons('gm').map((p) => p.name)).toEqual(['王建国'])
    expect(approverPersons('nosuchrole')).toEqual([])
  })
  it('供应商确认那一关只列本家账号，别家的不放开', () => {
    expect(supplierPersons('S001')).toEqual([{ name: '张云', acct: 'yunbiao' }])
    expect(supplierPersons('S001').some((p) => p.acct === 'sunyi')).toBe(false)
    expect(supplierPersons('')).toEqual([])
  })
})
