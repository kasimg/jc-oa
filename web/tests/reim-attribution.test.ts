// @vitest-environment jsdom
// 报销归属月与其他应付前端接线 (ticket 02):
// 1) 项目统一统计收口到项目月度对账台账单源 (ticket 06: 不再回落本地报销 mock, 其他应付以台账行为准);
// 2) 财务调整归属月写函数调后端并就地回灌;
// 3) 报销抽屉展示费用发生日期/归属月, 仅持 reim.finance 点时出调整入口。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const { postMock } = vi.hoisted(() => ({ postMock: vi.fn() }))
vi.mock('@/api/http', () => ({
  get: vi.fn(async () => ({ code: 'OK', message: 'ok', data: { rows: null } })),
  post: postMock,
}))

import { createApp, nextTick } from 'vue'
import { createPinia } from 'pinia'
import ReimDetailDrawer from '@/components/ReimDetailDrawer.vue'
import { REIMBURSEMENTS, setReimAttributionMonth, type Reimbursement } from '@/data/reimbursements'
import { SETTLE_UNIFIED_ROWS, projectUnifiedMonths, projectUnifiedStats, resetSettleUnifiedBoot } from '@/data/settleUnified'
import { reconcileRowOf } from '@/data/reconcile'
import { flushPromises } from './helpers/flushPromises'

const P = 'PRJ-ATTR-WEB'
const SESSION_KEY = 'oa-copy.session'

function reim(over: Partial<Reimbursement>): Reimbursement {
  return {
    id: 'BXM-W1', ver: 1, person: '甲', account: '', dept: '', proj: P, projName: '',
    feeType: '项目费用', amount: 50000, state: '待付款', reason: '差旅', month: '2026-12',
    occurredOn: '2026-11-12', attributionMonth: '2026-11', payNote: '', payAt: '', node: '',
    rdCat: '', rdProj: '', logs: [], invFiles: [], ...over,
  }
}

let added: Reimbursement[] = []
beforeEach(() => {
  postMock.mockReset()
  added = []
})
afterEach(() => {
  for (const r of added) {
    const i = REIMBURSEMENTS.findIndex((x) => x.id === r.id)
    if (i >= 0) REIMBURSEMENTS.splice(i, 1)
  }
  SETTLE_UNIFIED_ROWS.splice(0)
  resetSettleUnifiedBoot()
  localStorage.removeItem(SESSION_KEY)
  document.body.innerHTML = ''
})

describe('其他应付台账单源与归属月调整', () => {
  it('其他应付以对账台账行为准, 不再回落本地报销 mock', () => {
    added = [
      reim({ id: 'BXM-W1', state: '待付款', amount: 50000, attributionMonth: '2026-11' }),
      reim({ id: 'BXM-W2', state: '已付款', amount: 120, attributionMonth: '2026-11' }),
    ]
    REIMBURSEMENTS.push(...added)
    expect(projectUnifiedStats(P, '2026-11')).toEqual({
      receivable: null, customerEntered: false, supplierPayable: 0, pendingTotal: 0,
      otherPayable: 0, payable: 0, internalBaseCost: 0, dualDiff: null, balance: null,
    })
    SETTLE_UNIFIED_ROWS.splice(0, SETTLE_UNIFIED_ROWS.length,
      reconcileRowOf({ month: '2026-11', proj: P, customerSettled: false,
        otherPayable: '50120.00', projectPayable: '50120.00' }),
      reconcileRowOf({ month: '2026-12', proj: P, customerSettled: false,
        otherPayable: '66.00', projectPayable: '66.00' }))
    expect(projectUnifiedStats(P, '2026-11')).toEqual({
      receivable: null, customerEntered: false, supplierPayable: 0, pendingTotal: 0,
      otherPayable: 50120, payable: 50120, internalBaseCost: 0, dualDiff: null, balance: null,
    })
    expect(projectUnifiedMonths(P).map((m) => m.month)).toEqual(['2026-11', '2026-12'])
  })

  it('setReimAttributionMonth 调后端并就地更新归属月', async () => {
    const row = reim({ id: 'BXM-W7', state: '待付款', attributionMonth: '2026-11' })
    added = [row]
    REIMBURSEMENTS.push(row)
    postMock.mockResolvedValue({ code: 'OK', message: 'ok',
      data: { id: 'BXM-W7', attributionMonth: '2026-12' } })
    await setReimAttributionMonth('BXM-W7', '2026-12')
    expect(postMock).toHaveBeenCalledWith('/reim/attribution-month',
      { id: 'BXM-W7', attributionMonth: '2026-12' })
    expect(row.attributionMonth).toBe('2026-12')
  })

  it('报销抽屉展示发生日期/归属月, 持 reim.finance 点时出现调整入口', async () => {
    const row = reim({ id: 'BXM-W8', occurredOn: '2026-11-12', attributionMonth: '2026-11' })
    localStorage.setItem(SESSION_KEY, JSON.stringify({
      user: 'fin', name: '财务', role: '财务', can: ['reim.finance'],
    }))
    postMock.mockResolvedValue({ code: 'OK', message: 'ok',
      data: { id: 'BXM-W8', attributionMonth: '2026-11' } })
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(ReimDetailDrawer, { row })
    app.use(createPinia())
    app.mount(el)
    await nextTick()
    expect(el.textContent).toContain('费用发生日期')
    expect(el.textContent).toContain('2026-11-12')
    expect(el.textContent).toContain('费用归属月')
    expect(el.textContent).toContain('调整费用归属月')
    const save = Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.trim() === '保存')
    expect(save).toBeTruthy()
    save!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    expect(postMock).toHaveBeenCalledWith('/reim/attribution-month',
      { id: 'BXM-W8', attributionMonth: '2026-11' })
    app.unmount()
  })
})
