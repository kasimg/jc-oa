// 结算记录看板（页签①）的规则层单测 —— F80 (diff-R13 §1.6/§1.8 + §2 13/15/16)。
// 这一页的四处（顶部横幅、行上「待你处理」标、行尾按钮、审批/驳回弹窗标题）问的是同一件事，
// 所以判据与文案都收在 src/biz/settle.ts 一份里；散回视图就会出现「标了待你处理、点进去没主按钮」。
import { describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API → 数组真轨初始空 (L23); 本文件测「种子形状/现算吃种子」,
// mock 轨语义, 须显式 stub (assets-wiring L21 先例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  APPLY_NODES,
  SETTLE_FLOW,
  SETTLE_RETURNED,
  applyActionable,
  applyPassLabels,
  applyRowActs,
  appliesNewestFirst,
  isPending,
  rejectModalTitle,
  supHasAccountOf,
} from '@/biz/settle'
import type { SettleApply } from '@/data/settles'
import { injectSystemBaseline } from './fixtures/system-baseline'

// 账号表出厂恒空 (2026-10-21 演示行清出 src): supHasAccountOf 那组用例要吃到真账号行, 模块顶层灌夹具基线
injectSystemBaseline()

const ap = (state: string, over: Partial<SettleApply> = {}): SettleApply =>
  ({ id: 'SA-X', state, pm: '沈枭雄', sup: 'S001', ...over } as SettleApply)

describe('appliesNewestFirst 列表顺序', () => {
  it('按单号降序取，不看行上的 at', () => {
    const rows = [ap('已结算', { id: 'A', at: '2026-12-08 14:15' }), ap('草稿', { id: 'B', at: '2026-07-01 10:00' }), ap('待商务审批', { id: 'C' })]
    expect(appliesNewestFirst(rows).map((x) => x.id)).toEqual(['C', 'B', 'A'])
  })
  it('不改原数组（列表每次现算，不能把数据层那一行倒过来）', () => {
    const rows = [ap('草稿', { id: 'A' }), ap('草稿', { id: 'B' })]
    appliesNewestFirst(rows)
    expect(rows.map((x) => x.id)).toEqual(['A', 'B'])
  })
  it('种子档：单号降序（种子正序时恰等于倒放）≠ 按 at 倒序（§1.8 要的是前者）', async () => {
    const { SETTLE_APPLIES } = await import('@/data/settles')
    expect(appliesNewestFirst(SETTLE_APPLIES).map((a) => a.id)).toEqual([...SETTLE_APPLIES].reverse().map((a) => a.id))
    // SA-2609-010 的 at (09-15) 比 SA-2609-009 (09-21) 旧，却是后入库的：按 at 排会掉到后面
    const ids = appliesNewestFirst(SETTLE_APPLIES).map((a) => a.id)
    expect(ids.indexOf('SA-2609-010')).toBeLessThan(ids.indexOf('SA-2609-009'))
    const byAt = [...SETTLE_APPLIES].sort((x, y) => y.at.localeCompare(x.at)).map((a) => a.id)
    expect(ids).not.toEqual(byAt)
    // 演示档带「晚于 2026-09 批次」的 at（种子里 2026-12 在途批），原站注释承认这一份「按 at」从没生效过。
    // 判据钉种子事实，不用系统时钟：种子的 12 月档过了 2026-12-08 就全成过去，按系统日判会必红（2026-12-14 实测）
    expect(SETTLE_APPLIES.filter((a) => a.at > '2026-09-30').length).toBeGreaterThan(0)
  })
})

describe('applyActionable 「有主操作」（横幅 + 行标的判据）', () => {
  it('除已结算外都有主按钮，含链外的已回退 —— 这一条正是不复用 isPending 的原因', () => {
    for (const s of [...SETTLE_FLOW, SETTLE_RETURNED]) {
      expect(applyActionable(ap(s)), s).toBe(s !== '已结算')
    }
    expect(isPending(ap(SETTLE_RETURNED))).toBe(false)
    expect(applyActionable(ap(SETTLE_RETURNED))).toBe(true)
  })
  it('与行上按钮集严格同源：actionable ⇔ 至少一个 primary 按钮', () => {
    for (const s of [...SETTLE_FLOW, SETTLE_RETURNED]) {
      const acts = applyRowActs(ap(s))
      expect(applyActionable(ap(s)), s).toBe(acts.some((x) => x.primary))
    }
  })
})

describe('动作文案随新链（§1.6 供应商那关 + §1.5 撤回）', () => {
  it('供应商确认那一关不叫「通过」：行上「确认无误」、弹窗「确认结算明细」', () => {
    expect(applyPassLabels('待供应商确认')).toEqual({ row: '确认无误', title: '确认结算明细', ok: '确认无误' })
    expect(applyPassLabels('待商务审批')).toEqual({ row: '商务通过', title: '商务审批通过', ok: '通过' })
    expect(applyPassLabels('待财务审批').row).toBe('财务通过')
    expect(applyPassLabels('待总经办审批')).toEqual({ row: '总经办通过', title: '总经办审批通过', ok: '通过' })
  })
  it('链上没有「总经理」了（改名以 F77 的 APPLY_NODES 为准）', () => {
    for (const s of [...SETTLE_FLOW, SETTLE_RETURNED]) {
      expect(rejectModalTitle(s) + applyPassLabels(s).title + applyPassLabels(s).row).not.toContain('总经理')
    }
    expect(APPLY_NODES.map((n) => n.role)).toContain('总经办')
  })
  it('驳回弹窗标题：链上节点是「<节点> · 驳回」，已结算之后是「财务驳回（已结算后）」', () => {
    expect(rejectModalTitle('待财务审批')).toBe('财务审批 · 驳回')
    expect(rejectModalTitle('已结算')).toBe('财务驳回（已结算后）')
  })
  it('撤回只在待商务审批那一格给（过了商务再撤，后面几关白核）', () => {
    expect(applyRowActs(ap('待商务审批')).map((x) => x.k)).toEqual(['pass', 'reject', 'withdraw'])
    for (const s of ['待财务审批', '待供应商确认', '待总经办审批']) {
      expect(applyRowActs(ap(s)).map((x) => x.k), s).toEqual(['pass', 'reject'])
    }
  })
  it('草稿/已回退/已结算各一枚按钮，主按钮只有一枚', () => {
    expect(applyRowActs(ap('草稿'))).toEqual([{ k: 'submit', t: '提交', primary: true }])
    // F86：已回退那枚不是写动作而是 `edit` —— 打开「修改并重新提交」表单（SRC applyActions 同位）。
    // 就地重提等于把驳回意见原样再提交一遍，而这张单要改的正是明细与付款月份
    expect(applyRowActs(ap(SETTLE_RETURNED))).toEqual([{ k: 'edit', t: '修改重提', primary: true }])
    expect(applyRowActs(ap('已结算'))).toEqual([{ k: 'reject', t: '财务驳回', primary: false }])
    for (const s of [...SETTLE_FLOW, SETTLE_RETURNED]) {
      expect(applyRowActs(ap(s)).filter((x) => x.primary).length, s).toBeLessThanOrEqual(1)
    }
  })
})

describe('supHasAccountOf 提交硬前置（§1.7）', () => {
  it('按供应商编号认账号，停用不算有号', () => {
    const accounts = [
      { type: 'supplier', supplierId: 'S001', enabled: true },
      { type: 'supplier', supplierId: 'S002', enabled: false },
      { type: 'internal', supplierId: null, enabled: true },
    ]
    expect(supHasAccountOf(accounts, 'S001')).toBe(true)
    expect(supHasAccountOf(accounts, 'S002')).toBe(false)
    expect(supHasAccountOf(accounts, 'S003')).toBe(false)
    expect(supHasAccountOf([], 'S001')).toBe(false)
  })
  it('接的是真账号表：草稿那张单（S-0001）确实没号，主链四档都有号 —— 弹窗不是摆设', async () => {
    const { SETTLE_APPLIES } = await import('@/data/settles')
    const { SYS_ACCOUNTS } = await import('@/data/sysadmin')
    const draft = SETTLE_APPLIES.find((a) => a.state === '草稿')
    expect(draft).toBeTruthy()
    expect(supHasAccountOf(SYS_ACCOUNTS, draft?.sup ?? '')).toBe(false)
    for (const s of ['S001', 'S002', 'S004']) expect(supHasAccountOf(SYS_ACCOUNTS, s), s).toBe(true)
  })
})
