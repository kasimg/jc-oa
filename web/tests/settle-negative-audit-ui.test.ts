// @vitest-environment jsdom
// 结算申请删除 + 客户侧系数/奖惩 UI 负例与边界实测 (D-29/D-35/D-36/D-39, C-35/C-36/C-37/C-41)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: null }),
  patch: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: null }),
  upload: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: null }),
  fetchBlob: vi.fn(),
  http: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
  ApiError: class ApiError extends Error {},
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { get, post } from '@/api/http'
import SettleApplyDeleteModal from '@/components/SettleApplyDeleteModal.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleRecordPanel from '@/components/SettleRecordPanel.vue'
import SettleCustomerDetailDrawer from '@/components/SettleCustomerDetailDrawer.vue'
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import type { Project } from '@/data/projects'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const apps: App[] = []
const els: HTMLDivElement[] = []

function setSession(s: Record<string, unknown>): void {
  localStorage.setItem('oa-copy.session', JSON.stringify(s))
}

const ADMIN = {
  user: 'admin', name: '管理员', role: '管理员', base: 'admin',
  can: ['*'], menus: ['*'], scopes: {},
}

const PROJECT = {
  id: 'PRJ-UI', name: 'UI负例项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project

const CUR = currentMonth()
const KEY1 = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })

function mkApply(id: string, state: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-12-01 10:00', pm: '沈枭雄', sup: 'S001', supplierName: '供应商甲', proj: 'PRJ-UI',
    month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state, ver: 1, note: '',
    steps: [], lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 100, bonus: 0, note: '' }],
    ...over,
  } as SettleApply
}

function mountComp(node: () => ReturnType<typeof h>): HTMLDivElement {
  const el = document.createElement('div')
  document.body.appendChild(el)
  els.push(el)
  const app = createApp({ render: node })
  const pinia = createPinia()
  app.use(pinia)
  app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: { template: '<div />' } }] }))
  app.mount(el)
  apps.push(app)
  return el
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

beforeEach(() => {
  setSession(ADMIN)
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { updated: 1 } })
  SETTLE_APPLIES.length = 0
  SETTLE_BILLS.length = 0
})
afterEach(() => {
  while (apps.length) apps.pop()!.unmount()
  while (els.length) els.pop()!.remove()
})

describe('删除功能 UI 负例', () => {
  it('D-29 抽屉 readonly=true 时即使 admin 也不显示删除按钮', async () => {
    const row = mkApply('SA-RO-1', '已结算')
    const el = mountComp(() => h(SettleDetailModal, { apply: row, rows: [row], readonly: true }))
    await tick()
    const btns = [...el.querySelectorAll('button')].map((b) => b.textContent?.trim())
    expect(btns).not.toContain('删除')
  })

  it('D-35 弹窗点取消不触发 ok; D-39 三档底色正确映射', async () => {
    const onOk = vi.fn()
    const onClose = vi.fn()
    const el1 = mountComp(() => h(SettleApplyDeleteModal, { rows: [mkApply('SA-C1', '草稿')], onOk, onClose }))
    await tick()
    expect(el1.innerHTML).toContain('bg-info-soft')
    ;[...el1.querySelectorAll('button')].find((b) => b.textContent?.includes('取消'))!.click()
    await tick()
    expect(onClose).toHaveBeenCalledTimes(1)
    expect(onOk).not.toHaveBeenCalled()

    const el2 = mountComp(() => h(SettleApplyDeleteModal, { rows: [mkApply('SA-C2', '待财务审批')] }))
    await tick()
    expect(el2.innerHTML).toContain('bg-warn-soft')

    SETTLE_BILLS.push({ id: 'SB-1', state: '待付款', amount: 100, paidAmount: 0, applies: ['SA-C3'], released: [] } as unknown as SettleBill)
    const el3 = mountComp(() => h(SettleApplyDeleteModal, { rows: [mkApply('SA-C3', '已结算')] }))
    await tick()
    expect(el3.innerHTML).toContain('bg-down-soft')
  })

  it('D-36 抽屉内删除确认后抽屉与确认弹窗均关闭', async () => {
    SETTLE_APPLIES.push(mkApply('SA-DRW-1', '待财务审批'))
    const el = mountComp(() => h(SettleRecordPanel, { project: PROJECT }))
    await tick()
    const detailBtn = [...el.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === '明细')
    detailBtn?.click()
    await tick()
    const delBtn = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '删除')
    expect(delBtn).toBeTruthy()
    delBtn!.click()
    await tick()
    const overlays = [...el.querySelectorAll('div')].filter((d) => d.textContent?.includes('审批链会中断'))
    expect(overlays.length).toBeGreaterThan(0)
    const confirmBtn = [...el.querySelectorAll('button')].filter((b) => b.textContent?.trim() === '删除').pop()!
    confirmBtn.click()
    await tick()
    expect(SETTLE_APPLIES).toHaveLength(0)
    expect(el.textContent).not.toContain('结算申请 SA-DRW-1')
  })
})

describe('客户侧系数与奖惩 UI 负例', () => {
  it('C-36 未录入时输入 coef/bonus 顶部即时显示实时合计; C-37 非法 coef=101 保存被拦截', async () => {
    getMock.mockResolvedValue({
      code: 'OK', message: 'ok',
      data: {
        rows: {
          project: 'PRJ-UI', projectName: 'UI负例项目', month: CUR, exists: false, total: '0.00',
          lines: [{
            pricingKey: KEY1, customerStageId: '1', customerStageName: '标注', stage: '标注',
            type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '', ar: '1', qty: '10',
            amount: '0.00', coef: 100, bonus: '0.00', finalAmount: '0.00', remark: '', details: [],
          }],
          apply: null, supplierTotal: '0.00', supplierLines: [], periods: [],
        },
      },
    })
    const state = reactive({ open: false })
    const el = mountComp(() => h(SettleCustomerDetailDrawer, {
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
      project: PROJECT,
      month: CUR,
    }))
    state.open = true
    await tick()
    await tick()
    // C-36 首次未录入
    const coefInp = el.querySelector('input[aria-label="系数"]') as HTMLInputElement
    expect(coefInp).toBeTruthy()
    coefInp.value = '80'
    coefInp.dispatchEvent(new Event('input'))
    await tick()
    console.log('[AUDIT C-36] unentered header shows live total =', el.textContent?.includes('客户金额：10.00 元'))
    expect(el.textContent).toContain('客户金额：10.00 元')
    expect(el.textContent).toContain('×系数后：8.00 元')
    expect(el.textContent).toContain('最终客户合计：8.00 元')
    expect(el.textContent).not.toContain('客户合计：未结算')

    // C-37 非法 coef=101 保存被拦截 (先填有效起止日期避免被日期闸先拦)
    const dateInps = [...el.querySelectorAll('input[type="date"]')] as HTMLInputElement[]
    if (dateInps[0]) { dateInps[0].value = `${CUR}-01`; dateInps[0].dispatchEvent(new Event('input')) }
    if (dateInps[1]) { dateInps[1].value = `${CUR}-28`; dateInps[1].dispatchEvent(new Event('input')) }
    coefInp.value = '101'
    coefInp.dispatchEvent(new Event('input'))
    await tick()
    ;[...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '保存')!.click()
    await tick()
    console.log('[AUDIT C-37] drawer error text =', el.textContent?.includes('系数须为 0~100 的整数'))
    expect(el.textContent).toContain('系数须为 0~100 的整数')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('C-35 UI: 多期混合系数聚合行(coef=null) 抽屉显示后端 finalAmount 180.00 而非按首期系数重算 160.00', async () => {
    getMock.mockResolvedValue({
      code: 'OK', message: 'ok',
      data: {
        rows: {
          project: 'PRJ-UI', projectName: 'UI负例项目', month: CUR, exists: true, total: '180.00',
          lines: [{
            pricingKey: KEY1, customerStageId: '1', customerStageName: '标注', stage: '标注',
            type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '', ar: '1', qty: '200',
            amount: '200.00', coef: null, bonus: '0.00', finalAmount: '180.00', remark: '', details: [],
          }],
          apply: null, supplierTotal: '0.00', supplierLines: [], periods: [],
        },
      },
    })
    const state = reactive({ open: false })
    const el = mountComp(() => h(SettleCustomerDetailDrawer, {
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
      project: PROJECT,
      month: CUR,
    }))
    state.open = true
    await tick()
    await tick()
    const has180 = el.textContent?.includes('最终客户合计：180.00 元')
    const has160 = el.textContent?.includes('最终客户合计：160.00 元')
    console.log('[AUDIT C-35 UI] shows180=' + has180 + ' shows160=' + has160)
    expect(has180, 'C-35 UI 抽屉最终客户合计应显示后端 180.00, 实际误算为 160.00').toBe(true)
  })
})
