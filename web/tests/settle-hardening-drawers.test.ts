// @vitest-environment jsdom
// 04 票交互防线：不可删弹窗危险态单关闭钮 / AP 付款抽屉公共拦截 + 权限响应 /
// 结算与结算单详情抽屉每次打开重拉审批候选 / 客户抽屉按 uid 匹配原开票行与焦点定位。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
const approvalMock = vi.hoisted(() => ({ loadApprovalUsers: vi.fn(async () => {}) }))
vi.mock('@/data/approval', async (importOriginal) => {
  const mod = await importOriginal<Record<string, unknown>>()
  return { ...mod, loadApprovalUsers: approvalMock.loadApprovalUsers }
})

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import SettleApplyDeleteModal from '@/components/SettleApplyDeleteModal.vue'
import ApPayDetailDrawer from '@/components/ApPayDetailDrawer.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import CustomerDrawer from '@/components/CustomerDrawer.vue'
import { PAY_KINDS } from '@/data/settles'
import { CUSTOMERS, type Customer } from '@/data/customers'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

const mounted: Array<{ app: App, el: HTMLDivElement }> = []
beforeEach(() => {
  document.body.innerHTML = ''
  localStorage.clear()
  approvalMock.loadApprovalUsers.mockClear()
})
afterEach(() => {
  while (mounted.length) {
    const m = mounted.pop()!
    m.app.unmount()
    m.el.remove()
  }
  document.body.innerHTML = ''
  localStorage.clear()
})

function mountWith(comp: unknown, props: Record<string, unknown>, pinia = false): HTMLDivElement {
  const app = createApp(comp as never, props)
  if (pinia) app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  mounted.push({ app, el })
  return el
}
async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}
const btnTexts = (el: HTMLElement): string[] => [...el.querySelectorAll('button')]
  .map((b) => (b.textContent ?? '').trim()).filter(Boolean)

function mkApply(id: string, state: string): Record<string, unknown> {
  return {
    id, at: '2026-12-01 10:00', pm: '沈枭雄', sup: 'S001', supplierName: '供应商甲', proj: 'PRJ-D101',
    month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state, ver: 1, note: '',
    steps: [], lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 100, bonus: 0, note: '' }],
  }
}
function mkBill(id: string): Record<string, unknown> {
  return {
    id, sup: 'S001', supplierName: '供应商甲', payer: '镇江嘉创', month: '2026-11', payMonth: '2026-12',
    amount: 100, bonus: 0, state: '待付款', mid: 50, end: 50, bank: '工商银行', acct: '62220',
    applies: ['SA-1'], released: [], genAt: '2026-12-01', genBy: '测试', batchNote: '', payNote: '',
    payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false,
    ver: 1, rejectNote: '', stampFiles: [], invFiles: [], logs: [], rounds: [],
  }
}

describe('不可直接删除弹窗', () => {
  it('危险拦截态只展示关闭按钮，不提供可点击的删除确认钮', async () => {
    let ok = 0
    let close = 0
    const el = mountWith(SettleApplyDeleteModal, {
      rows: [mkApply('SA-D1', '已结算')],
      onOk: () => { ok += 1 },
      onClose: () => { close += 1 },
    })
    await tick()
    expect(btnTexts(el)).toEqual(['关闭'])
    expect(btnTexts(el)).not.toContain('删除')
    const btn = [...el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '关闭')!
    btn.click()
    await tick()
    expect(ok).toBe(0)
    expect(close).toBe(1)
  })
})

describe('AP 付款详情抽屉', () => {
  it('支付中结算单复用公共拦截判据不显示矛盾阻塞；标记付款按钮随会话权限变化响应', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.adopt({ user: 'zhoumin', name: '周敏', role: '财务', can: [] })
    const row = {
      kind: PAY_KINDS.settle, id: 'SB-PAYING-1', payee: '供应商甲', summary: '',
      payNote: '', amount: 100, paidAmount: 40, state: '支付中', canMark: true,
      mid: 50, end: 50, stampCount: 1, invCount: 1, supplement: false,
    }
    const app = createApp(ApPayDetailDrawer as never, { row })
    app.use(pinia)
    app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] }))
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    mounted.push({ app, el })
    await tick()
    expect(el.textContent).not.toContain('暂时标不了付款')
    expect(btnTexts(el)).not.toContain('标记付款')
    auth.adopt({ user: 'zhoumin', name: '周敏', role: '财务', can: ['settle.pay'] })
    await nextTick()
    expect(btnTexts(el)).toContain('标记付款')
  })
})

describe('详情抽屉审批候选刷新', () => {
  it('结算申请详情抽屉每次打开重拉审批候选', async () => {
    const state = reactive<{ apply: Record<string, unknown> | null }>({ apply: null })
    const app = createApp({ render: () => h(SettleDetailModal as never, { apply: state.apply }) })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    mounted.push({ app, el })
    await tick()
    expect(approvalMock.loadApprovalUsers).not.toHaveBeenCalled()
    state.apply = mkApply('SA-R1', '待商务审批')
    await tick()
    expect(approvalMock.loadApprovalUsers).toHaveBeenCalledTimes(1)
    state.apply = null
    await tick()
    state.apply = mkApply('SA-R1', '待商务审批')
    await tick()
    expect(approvalMock.loadApprovalUsers).toHaveBeenCalledTimes(2)
  })

  it('结算单详情抽屉每次打开重拉审批候选', async () => {
    const state = reactive<{ bill: Record<string, unknown> | null }>({ bill: null })
    const app = createApp({ render: () => h(SettleBillDetailModal as never, { bill: state.bill }) })
    app.use(createPinia())
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    mounted.push({ app, el })
    await tick()
    expect(approvalMock.loadApprovalUsers).not.toHaveBeenCalled()
    state.bill = mkBill('SB-R1')
    await tick()
    expect(approvalMock.loadApprovalUsers).toHaveBeenCalledTimes(1)
    state.bill = null
    await tick()
    state.bill = mkBill('SB-R1')
    await tick()
    expect(approvalMock.loadApprovalUsers).toHaveBeenCalledTimes(2)
  })
})

describe('CustomerDrawer 开票历史行与焦点', () => {
  it('缺少商务负责人时焦点落在商务负责人多选框，不落在客户代号', async () => {
    const el = mountWith(CustomerDrawer, { open: true, customer: null }, true)
    await tick()
    const name = el.querySelector('input[placeholder="工商全称，系统内唯一"]') as HTMLInputElement
    const code = el.querySelector('input[placeholder="如 K1、星辰"]') as HTMLInputElement
    name.value = '焦点客户'
    name.dispatchEvent(new Event('input'))
    code.value = 'FOCUS-1'
    code.dispatchEvent(new Event('input'))
    await nextTick()
    const save = [...el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('保存'))!
    save.click()
    await tick()
    const ppks = [...el.querySelectorAll('.ppk-inp')] as HTMLInputElement[]
    expect(document.activeElement).toBe(ppks[1])
  })

  it('删除首条开票行后，后续未改动历史脏行仍按唯一标识豁免不误伤', async () => {
    const before = JSON.parse(JSON.stringify(CUSTOMERS)) as Customer[]
    const base = CUSTOMERS[0]!
    const inv = (title: string, taxNo: string) => ({
      title, taxNo, tel: '', bank: '', acct: '', addr: '', mail: '',
    })
    const target: Customer = {
      ...base,
      bizOwners: ['林川'],
      invoices: [
        inv('首行新抬头', '91110000MA0000001A'),
        inv('历史只有抬头', ''),
      ],
    }
    let saved = false
    try {
      const state = reactive({ open: false })
      const app = createApp({
        render: () => h(CustomerDrawer as never, {
          open: state.open,
          customer: target,
          onSaved: () => { saved = true },
        }),
      })
      app.use(createPinia())
      const el = document.createElement('div')
      document.body.appendChild(el)
      app.mount(el)
      mounted.push({ app, el })
      state.open = true
      await tick()
      const dels = [...el.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === '删除')
      expect(dels.length).toBeGreaterThanOrEqual(2) // 两条开票行各一枚删除钮
      dels[0]!.click()
      await nextTick()
      const save = [...el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('保存'))!
      save.click()
      await tick()
      await tick()
      expect(saved).toBe(true)
    } finally {
      CUSTOMERS.splice(0, CUSTOMERS.length, ...before)
    }
  })
})
