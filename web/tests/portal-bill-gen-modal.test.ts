// @vitest-environment jsdom
// 门户发起结算单弹窗收编钉 (2026-10-20 发起权单源收供应商; 按单选择框架协议和收款账户):
// 遮罩壳不挂关闭(甲方 0923-3#3) + 「一次性成单不能挑」语义句 + 分组预览行(付款月×打款公司) +
// 协议号/签署日期按组选择 (缺项禁提交) + 空态指引。
// 2026-12-11 收款账户发起时必选绑定: 下拉含主/备账户、默认主账户、无账户禁提交指路「我的资料」、
// 提交落所选账户 (财务审批只读不改绑)。
// 缺省(未设 VITE_API_DOMAINS)=全实 API → 显式降 mock 轨让种子档可见 (drawer-migrate 先例)
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import BillGenModal from '../portal/src/views/settle/BillGenModal.vue'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import { SUPPLIERS } from '@/data/suppliers'
import { flushPromises } from './helpers/flushPromises'

async function mount(comp: typeof BillGenModal, props: Record<string, unknown>): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(comp as never, props)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}

function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

describe('BillGenModal (门户发起结算单, 唯一发起入口)', () => {
  it('空态: 无可发起分组给指引, 不出协议号表单', async () => {
    const m = await mount(BillGenModal, { open: true, sid: 'S-EMPTY', who: '测试' })
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.textContent).toContain('发起结算单')
    expect(m.el.textContent).toContain('现在没有可发起的结算申请')
    expect(m.el.textContent).not.toContain('框架协议号')
    const dialog = m.el.querySelector('[role="dialog"]')
    expect(dialog).toBeTruthy()
    expect(dialog?.getAttribute('aria-modal')).toBe('true')
    expect(m.el.innerHTML).toContain('rounded-[10px]')
    expect(m.el.innerHTML).toContain('h-[40px]')
    expect(m.el.innerHTML).toContain('px-[14px]')
    expect(m.el.innerHTML).toContain('py-[12px]')
    teardown(m)
  })

  it('有可发起分组: 分组预览行 + 一次性成单语义句 + 协议号/签署日期提示 + 缺项禁提交', async () => {
    SETTLE_APPLIES.push({
      id: 'SA-TEST-GEN1', state: '已结算', sup: 'S-GEN', supplierName: '测试供应商',
      payMonth: '2026-09', payer: '镇江嘉创', month: '2026-08', at: '', lines: [], logs: [], ver: 1,
      way: '对公', note: '',
    } as never)
    const m = await mount(BillGenModal, { open: true, sid: 'S-GEN', who: '测试' })
    expect(m.el.textContent).toContain('一次性成单')
    expect(m.el.textContent).toContain('付款月份 2026-09 · 镇江嘉创')
    expect(m.el.textContent).toContain('SA-TEST-GEN1')
    expect(m.el.textContent).toContain('框架协议号')
    expect(m.el.textContent).toContain('签署日期')
    expect(m.el.textContent).toContain('未维护')
    expect(m.el.textContent).toContain('发起结算单（1 组）')
    const submit = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('发起结算单'))
    expect(submit?.hasAttribute('disabled')).toBe(true)
    // 甲方 0923-3#3: 点遮罩不关闭 —— 遮罩层 div 不携带 click 处理
    const mask = m.el.querySelector('.bg-ink\\/35')
    expect(mask).not.toBeNull()
    expect(mask?.outerHTML).not.toContain('@click')
    expect(mask?.outerHTML).not.toContain('click')
    teardown(m)
    SETTLE_APPLIES.pop()
    expect(SETTLE_APPLIES.some((a) => a.id === 'SA-TEST-GEN1')).toBe(false)
    expect(SETTLE_BILLS.length).toBeGreaterThan(0)
  })

  it('档案号与签署日期齐备: 自动预选默认协议, 提交钮可用', async () => {
    SETTLE_APPLIES.push({
      id: 'SA-TEST-GEN2', state: '已结算', sup: 'S001', supplierName: '成都云标数据服务有限公司',
      payMonth: '2026-09', payer: '镇江嘉创', month: '2026-08', at: '', lines: [], logs: [], ver: 1,
      way: '对公', note: '',
    } as never)
    const m = await mount(BillGenModal, { open: true, sid: 'S001', who: '测试' })
    expect(m.el.textContent).toContain('KJ-2023-0412')
    expect(m.el.textContent).toContain('2023-04-02')
    const submit = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('发起结算单'))
    expect(submit?.hasAttribute('disabled')).toBe(false)
    teardown(m)
    SETTLE_APPLIES.pop()
  })

  it('收款账户必选: 默认主账户, 下拉含备用账户; 改选备用后提交, 单上落所选账户', async () => {
    SETTLE_APPLIES.push({
      id: 'SA-TEST-GEN3', state: '已结算', sup: 'S001', supplierName: '成都云标数据服务有限公司',
      payMonth: '2026-09', payer: '镇江嘉创', month: '2026-08', at: '', lines: [], logs: [], ver: 1,
      way: '对公', note: '',
    } as never)
    const m = await mount(BillGenModal, { open: true, sid: 'S001', who: '测试' })
    expect(m.el.textContent).toContain('收款账户')
    expect(m.el.querySelector('.oas-cur')?.textContent).toContain('工商银行成都分行 · 4402200000009981 · 成都云标数据服务有限公司 [默认]')
    // 开下拉: 主/备两条都在候选里 (S001 双账户档)
    const acctBox = m.el.querySelector<HTMLElement>('.oas')!
    acctBox.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const acctPop = document.getElementById(acctBox.getAttribute('aria-controls') ?? '') ?? document.body
    const opts = [...acctPop.querySelectorAll('.oa-opt')]
    expect(opts.some((o) => (o.textContent ?? '').includes('7712000000003345'))).toBe(true)
    // 点选备用账户 → 提交 → mock 轨成单落所选账户
    opts.find((o) => (o.textContent ?? '').includes('7712000000003345'))!
      .dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    const submit = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('发起结算单'))!
    submit.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    const created = SETTLE_BILLS.at(-1)!
    expect(created.acct).toBe('7712000000003345')
    expect(created.bank).toBe('招商银行成都分行')
    teardown(m)
    SETTLE_APPLIES.pop()
    SETTLE_BILLS.pop()
  })

  it('两组分别选协议，改选的组保留默认收款账户并保存协议签署日期', async () => {
    const supplier = SUPPLIERS.find((s) => s.id === 'S001')!
    const original = supplier.agreements
    supplier.agreements = [...original!, { id: 'new', agreementNo: 'HT-002', signedOn: '2026-03-04', def: false, remark: '补充协议' }]
    for (const month of ['2026-09', '2026-10']) {
      SETTLE_APPLIES.push({
        id: `SA-TEST-${month}`, state: '已结算', sup: 'S001', supplierName: supplier.name,
        payMonth: month, payer: '镇江嘉创', month, at: '', lines: [], logs: [], ver: 1, way: '对公', note: '',
      } as never)
    }
    const before = SETTLE_BILLS.length
    const m = await mount(BillGenModal, { open: true, sid: 'S001', who: '测试' })
    try {
      const select = [...m.el.querySelectorAll<HTMLElement>('.oas')].find((node) => node.textContent?.includes('KJ-2023-0412'))!
      select.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await nextTick()
      const pop = document.getElementById(select.getAttribute('aria-controls') ?? '') ?? document.body
      const alternate = [...pop.querySelectorAll('.oa-opt')].find((o) => o.textContent?.includes('补充协议'))!
      alternate.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
      await nextTick()
      const submit = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.includes('发起结算单'))!
      submit.click()
      await flushPromises()
      const bills = SETTLE_BILLS.slice(before)
      expect(bills.map((b) => [b.agreementNo, b.agreementSignedOn, b.acct])).toEqual([
        ['HT-002', '2026-03-04', '4402200000009981'],
        ['KJ-2023-0412', '2023-04-02', '4402200000009981'],
      ])
    } finally {
      teardown(m)
      SETTLE_BILLS.splice(before)
      SETTLE_APPLIES.splice(-2)
      supplier.agreements = original
    }
  })

  it('无账户档案: 红字指路「我的资料」, 协议号齐备也禁提交', async () => {
    const sup = SUPPLIERS.find((x) => x.id === 'S001')!
    const keepAccts = sup.accounts
    sup.accounts = []
    SETTLE_APPLIES.push({
      id: 'SA-TEST-GEN4', state: '已结算', sup: 'S001', supplierName: '成都云标数据服务有限公司',
      payMonth: '2026-09', payer: '镇江嘉创', month: '2026-08', at: '', lines: [], logs: [], ver: 1,
      way: '对公', note: '',
    } as never)
    const m = await mount(BillGenModal, { open: true, sid: 'S001', who: '测试' })
    expect(m.el.textContent).toContain('未维护收款账户，请先在「我的资料」完善收款账户后再发起')
    const submit = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('发起结算单'))
    expect(submit?.hasAttribute('disabled')).toBe(true)
    teardown(m)
    SETTLE_APPLIES.pop()
    sup.accounts = keepAccts
  })
  it('账户台账晚到就绪: 弹窗打开后账户到位自动回填默认主账户', async () => {
    const sup = SUPPLIERS.find((x) => x.id === 'S001')!
    const keepAccts = sup.accounts
    sup.accounts = []
    SETTLE_APPLIES.push({
      id: 'SA-TEST-GEN5', state: '已结算', sup: 'S001', supplierName: '成都云标数据服务有限公司',
      payMonth: '2026-09', payer: '镇江嘉创', month: '2026-08', at: '', lines: [], logs: [], ver: 1,
      way: '对公', note: '',
    } as never)
    try {
      const m = await mount(BillGenModal, { open: true, sid: 'S001', who: '测试' })
      expect(m.el.textContent).toContain('未维护收款账户')
      sup.accounts = keepAccts
      await flushPromises()
      await nextTick()
      expect(m.el.textContent).not.toContain('未维护收款账户')
      expect(m.el.querySelector('.oas-cur')?.textContent).toContain('[默认]')
      const submit = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('发起结算单'))
      expect(submit?.hasAttribute('disabled')).toBe(false)
      teardown(m)
    } finally {
      sup.accounts = keepAccts
      SETTLE_APPLIES.pop()
    }
  })
})
