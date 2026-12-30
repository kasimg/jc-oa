// @vitest-environment jsdom
// 门户结算单详情 portal 形态（计划档 B1–B4）:
// B1 九态行 → 三节点进度 + 供应商副标题/关联付款节点/留痕/警告横幅
// B2 隐藏付款备注/网银打款备注/支出归集/付款备注留痕；付款记录仅日期金额我方；材料历史我方；不拉候选
// B3 portal DOM 无内部节点词/经办人名账号/成本科目
// B4 主站缺省回归：五节点与付款备注原样
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createPinia, setActivePinia } from 'pinia'
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleBill } from '@/data/settles'
import { PORTAL_BILL_STATES, applyPortalBillLine, billPortalHint, billPortalStatus, billPortalSteps } from '@/biz/settlePortal'
import { flushPromises } from './helpers/flushPromises'

const INTERNAL_BILL_STATES = [
  '待财务审批', '待供应商上传确认', '待财务确认', '待付款', '支付中',
  '支付成功', '支付失败', '已驳回', '已退回',
]

let fetchCalls: string[] = []

beforeEach(() => {
  fetchCalls = []
  vi.stubGlobal('fetch', vi.fn(async (url: unknown) => {
    fetchCalls.push(String(url))
    throw new Error('offline')
  }))
})
afterEach(() => {
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

function baseBill(over: Partial<SettleBill> = {}): SettleBill {
  return {
    id: 'SB-T-001', sup: 'S001', supplierName: '成都云标数据服务有限公司', payer: '镇江嘉创',
    month: '2026-07', payMonth: '2026-07', amount: 148800, bonus: 0, state: '待财务审批',
    mid: 74400, end: 74400, bank: '工商银行成都分行', acct: '4402****9981',
    applies: ['SA-2607-001'], released: [], genAt: '2026-08-02', genBy: '张云',
    batchNote: '月中月末各半 · 月中批 2026-07-15 · 月末批 2026-07-31',
    payNote: '内部打款备注-仅内部可见',
    payNoteLogs: [{ at: '2026-08-04 09:20', who: '周敏', from: '—', to: '内部打款备注-仅内部可见' }],
    costAt: '2026-08-06', costNode: 'E2-4', agreementNo: 'KJ-2023-0412', periods: ['2026-07'],
    supplement: false, ver: 1, rejectNote: '附件模糊，待财务确认；请补发票',
    rounds: [{ ver: 1, at: '2026-08-03 10:00', by: '周敏', result: '已驳回', note: '附件模糊', stampFiles: [], invFiles: [] }],
    stampFiles: [], invFiles: [],
    logs: [
      { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', acct: 'zhangyun', detail: '聚合 1 张已结算申请，待财务审批；金额 100 元' },
      { at: '2026-08-02 10:25', act: '财务审批通过', who: '周敏', acct: 'zhoumin', detail: '财务审批 已通过；成本计入「生产成本-项目成本 / 外协采购」；盖章件 2 份' },
      { at: '2026-08-02 10:30', act: '财务确认', who: '周敏', acct: 'zhoumin', detail: '材料齐全，待财务确认；盖章件 1 份' },
      { at: '2026-08-02 10:35', act: '财务驳回', who: '周敏', acct: 'zhoumin', detail: '材料模糊；财务驳回' },
    ],
    flowMatched: 12345, paidAmount: 500, unpaidAmount: 148300,
    payments: [{ date: '2026-08-06', amount: 500, note: '财务内部备注-仅内部可见', who: '周敏', at: '2026-08-06 10:00' }],
    ...over,
  }
}

async function mountPortal(bill: SettleBill): Promise<{ app: App, el: HTMLDivElement }> {
  // 门户 main.ts 未装 pinia: portal 形态裸挂即证明不触 auth store
  const app = createApp(SettleBillDetailModal, { bill, portal: true })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  await flushPromises()
  return { app, el }
}

async function mountMain(bill: SettleBill): Promise<{ app: App, el: HTMLDivElement }> {
  setActivePinia(createPinia())
  const app = createApp(SettleBillDetailModal, { bill })
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  await flushPromises()
  return { app, el }
}

function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

describe('B1 门户结算单详情：九态三节点进度与供应商词面', () => {
  it('九态行（内部态与供应商态两轨）: 副标题、结算进度三节点、关联付款节点、操作留痕、警告横幅均走供应商词', async () => {
    for (const state of [...INTERNAL_BILL_STATES, ...PORTAL_BILL_STATES]) {
      const bill = baseBill({ state, applies: ['SA-T-BILL'] })
      SETTLE_APPLIES.push({ ...SETTLE_APPLIES[0]!, id: 'SA-T-BILL' })
      SETTLE_BILLS.push(bill)
      const m = await mountPortal(bill)
      const text = m.el.textContent ?? ''
      expect(text, state).toContain(`结算单 ${bill.id}`)
      expect(text, state).toContain(billPortalStatus(state))
      expect(text, state).toContain('结算进度')
      expect(text, state).not.toContain('结算单申请节点')

      const items = [...m.el.querySelectorAll('.afl-item')]
      const want = billPortalSteps(state)
      expect(items.length, state).toBe(3)
      items.forEach((item, i) => {
        expect(item.querySelector('.afl-name')?.textContent?.trim(), `${state}/${i}`).toBe(want[i]!.n)
        const act = item.querySelector('.afl-act')?.textContent ?? ''
        expect(act, `${state}/${i}`).toContain(want[i]!.act)
        if (want[i]!.note) expect(act, `${state}/${i}`).toContain(want[i]!.note)
      })

      // 关联申请付款节点列走 applyPortalBillLine
      expect(text, state).toContain(applyPortalBillLine({ id: 'SA-T-BILL' }, [bill]))
      // 留痕走 portalBillLog：内部动作 who 收为「我方」，内部词段剥离
      expect(text, state).toContain('我方已受理')
      expect(text, state).not.toContain('财务审批通过')
      expect(text, state).not.toContain('周敏')
      // 警告横幅按计划档词面
      const mapped = billPortalStatus(state)
      if (mapped === '待重新上传' || mapped === '支付失败' || mapped === '已退回') {
        expect(text, state).toContain(billPortalHint(bill))
      }
      teardown(m)
      SETTLE_BILLS.pop()
      SETTLE_APPLIES.pop()
    }
  })

  it('待重新上传与支付失败横幅为计划档词面（无「财务」）', async () => {
    for (const state of ['已驳回', '待重新上传', '支付失败']) {
      const bill = baseBill({ state })
      const m = await mountPortal(bill)
      const text = m.el.textContent ?? ''
      expect(text, state).toContain(billPortalHint(bill))
      expect(text, state).not.toContain('财务')
      teardown(m)
    }
  })
})

describe('B2 门户隐藏内部块与停拉候选', () => {
  it('隐藏付款备注/网银打款备注/支出归集/付款备注留痕；付款记录只显日期金额与我方；轮次归档只主站可见', async () => {
    const bill = baseBill({ state: '待付款' })
    const m = await mountPortal(bill)
    const text = m.el.textContent ?? ''
    for (const label of ['付款备注', '网银打款备注', '支出归集', '付款备注留痕']) {
      expect(text, label).not.toContain(label)
    }
    expect(text).not.toContain(bill.payNote)
    expect(text).not.toContain(bill.payNoteLogs[0]!.to)
    expect(text).toContain('付款记录（1）')
    expect(text).toContain('2026-08-06')
    expect(text).toContain('我方')
    expect(text).not.toContain('财务内部备注-仅内部可见')
    expect(text).not.toContain('2026-08-06 10:00')
    expect(text).not.toContain('材料提交历史')
    expect(text).not.toContain('周敏')
    expect(text).not.toContain('我方 · 2026-08-03 10:00')
    teardown(m)
  })

  it('portal 不拉审批候选（无 /approval/candidates 请求）', async () => {
    const m = await mountPortal(baseBill())
    expect(fetchCalls.filter((u) => u.includes('/approval/candidates'))).toEqual([])
    teardown(m)
  })
})

describe('B3 禁内部信息：portal DOM 文本无内部节点词/经办人名账号/成本科目', () => {
  const FORBIDDEN = [
    '财务审批', '财务确认', '财务驳回', '待财务审批', '待财务确认', '待供应商上传确认', '待供应商确认',
    '供应商发起', '供应商上传材料', 'PM 提交', '商务审批', '总经办审批',
    '周敏', 'zhoumin', '林川', '王建国',
    '成本计入', '生产成本', '外协采购', '成本科目', '支出归集',
  ]

  it('九态两轨逐态挂载: DOM 无禁词/内部人名账号/成本科目', async () => {
    for (const state of [...INTERNAL_BILL_STATES, ...PORTAL_BILL_STATES]) {
      const m = await mountPortal(baseBill({ state }))
      const text = m.el.textContent ?? ''
      for (const w of FORBIDDEN) expect(text.includes(w), `${state} 命中 ${w}`).toBe(false)
      teardown(m)
    }
  })
})

describe('B4 主站回归：portal 缺省挂载原样', () => {
  it('缺省挂载: 五节点时间轴 + 付款备注/网银打款备注/支出归集/付款备注留痕 + 内部词原样', async () => {
    const bill = baseBill({ state: '待付款' })
    const m = await mountMain(bill)
    const text = m.el.textContent ?? ''
    expect(text).toContain('结算单申请节点')
    expect(text).not.toContain('结算进度')
    const items = [...m.el.querySelectorAll('.afl-item')]
    expect(items.length).toBe(5)
    const names = items.map((x) => x.querySelector('.afl-name')?.textContent?.trim())
    expect(names).toEqual(['供应商发起', '财务审批', '供应商上传材料', '财务确认', '付款'])
    // 主站状态与内部块原样
    expect(text).toContain(bill.state)
    expect(text).toContain('付款备注')
    expect(text).toContain(bill.payNote)
    expect(text).toContain('网银打款备注')
    expect(text).toContain('支出归集')
    expect(text).toContain('付款备注留痕')
    expect(text).toContain('财务审批通过')
    expect(text).toContain('周敏')
    expect(text).toContain('财务内部备注-仅内部可见')
    teardown(m)
  })
})
