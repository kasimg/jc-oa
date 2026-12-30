// @vitest-environment jsdom
// 门户结算页 (S1–S3) 两轨钉: mock 轨 = 种子内部态行 (待供应商确认/待总经办审批/待财务审批…),
// 投影轨 = 后端供应商投影行 (待确认/已确认/已发起/待上传材料/待重新上传…)。
// 同页挂载 → 同词面、同筛选、同动作判据 (S1/S2); 页面与各弹窗 DOM 不得泄内部链词 (S3)。
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
const attachMock = vi.hoisted(() => ({ uploadAttach: vi.fn() }))
vi.mock('@/data/attach', () => ({ uploadAttach: attachMock.uploadAttach }))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { flushPromises } from './helpers/flushPromises'
import PortalSettle from '../portal/src/views/settle/index.vue'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import { saveSession } from '../portal/src/session'

const SID = 'S-0002'
const SESSION = { user: 's0002', name: '测试供应商', sid: SID }
const APPLY_BACKUP = [...SETTLE_APPLIES.map((a) => ({ ...a }))]
const BILL_BACKUP = [...SETTLE_BILLS.map((b) => ({ ...b }))]

beforeEach(() => { saveSession(SESSION) })
afterEach(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...APPLY_BACKUP.map((a) => ({ ...a })))
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...BILL_BACKUP.map((b) => ({ ...b })))
  document.body.innerHTML = ''
})

async function mount(): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(PortalSettle as never)
  app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] }))
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { app, el }
}
function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

/** 可点按钮词面 (OaTable 行钮图标方钮, 词面在 aria-label) */
const btnLabels = (el: HTMLElement): string[] => [...el.querySelectorAll('button')]
  .map((b) => (b.getAttribute('aria-label') ?? b.textContent ?? '').trim())
  .filter(Boolean)

async function toBillTab(el: HTMLElement): Promise<void> {
  const tab = [...el.querySelectorAll('button,[role="tab"],span')].find((n) => (n.textContent ?? '').trim() === '结算单')
  expect(tab, '结算单页签在').toBeTruthy()
  ;(tab as HTMLElement).click()
  await flushPromises()
  await nextTick()
}

async function openColPopover(el: HTMLElement, colKey: string): Promise<HTMLElement> {
  const trigger = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  expect(trigger, `找不到列头触发器「${colKey}」`).toBeTruthy()
  trigger!.click()
  await flushPromises()
  await nextTick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  expect(pop, `列「${colKey}」浮层未打开`).toBeTruthy()
  return pop!
}

function closePopover(): void {
  document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
}

async function optionsOf(el: HTMLElement, colKey: string): Promise<string[]> {
  const pop = await openColPopover(el, colKey)
  const items = [...pop.querySelectorAll<HTMLLabelElement>('label')].map((l) => l.textContent?.replace(/\s+/g, ' ').trim() ?? '')
  closePopover()
  await nextTick()
  return items
}

async function pickOption(el: HTMLElement, colKey: string, label: string, resetFirst = false): Promise<void> {
  const pop = await openColPopover(el, colKey)
  if (resetFirst) {
    for (const box of pop.querySelectorAll<HTMLInputElement>('input[type="checkbox"]:checked')) {
      box.click()
    }
    await nextTick()
  }
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => (l.textContent?.trim() ?? '').startsWith(label))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  expect(chk, `列「${colKey}」筛选项「${label}」在`).toBeTruthy()
  if (!chk!.checked) chk!.click()
  await nextTick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
  expect(okBtn, '浮层确定按钮在').toBeTruthy()
  okBtn!.click()
  await flushPromises()
  await nextTick()
}

async function clickSort(el: HTMLElement, colKey: string, label: string): Promise<void> {
  const pop = await openColPopover(el, colKey)
  const btn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === label)
  expect(btn, `排序按钮「${label}」在`).toBeTruthy()
  btn!.click()
  await flushPromises()
  await nextTick()
}

function applyRow(id: string, patch: Record<string, unknown> = {}): SettleApply {
  return {
    id, at: '2026-10-01 10:00', pm: '沈枭雄', sup: SID, supplierName: '测试供应商',
    proj: 'PRJ-D101', month: '2026-10', payMonth: '2026-11', payer: '镇江嘉创', way: '月末全付',
    state: '待供应商确认', ver: 1, note: '', steps: [], lines: [], ...patch,
  } as unknown as SettleApply
}
function billRow(id: string, state: string, patch: Record<string, unknown> = {}): SettleBill {
  return {
    id, sup: SID, supplierName: '测试供应商', payer: '镇江嘉创',
    month: '2026-10', payMonth: '2026-11', amount: 100, bonus: 0, state, mid: 0, end: 100,
    bank: '工商银行', acct: '62220', applies: [], released: [], genAt: '2026-11-01 10:00', genBy: '测试供应商',
    batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '',
    periods: ['2026-10'], supplement: false, ver: 2, rejectNote: '发票抬头不符',
    stampFiles: [], invFiles: [], logs: [], rounds: [], ...patch,
  } as unknown as SettleBill
}

/** 内部态行 (mock 轨) 与投影行 (API 轨) 同表: 一条矩阵两轨各挂一遍 */
interface ApplyCase { word: string, internal: Record<string, unknown>, projected: Record<string, unknown> }
const APPLY_CASES: ApplyCase[] = [
  { word: '待确认', internal: { state: '待供应商确认' }, projected: { state: '待确认' } },
  { word: '已确认', internal: { state: '待供应商确认', supplierConfirmed: true }, projected: { state: '已确认' } },
  { word: '已确认', internal: { state: '待总经办审批' }, projected: { state: '已确认' } },
  { word: '已确认', internal: { state: '待财务审批' }, projected: { state: '已确认' } },
  { word: '未开始', internal: { state: '草稿' }, projected: { state: '未开始' } },
  { word: '未开始', internal: { state: '待商务审批' }, projected: { state: '未开始' } },
  { word: '已结算', internal: { state: '已结算' }, projected: { state: '已结算' } },
  { word: '已回退', internal: { state: '已回退' }, projected: { state: '已回退' } },
]

interface BillCase { internal: string, word: string, hint: string, withdraw?: boolean, upload?: string }
const BILL_CASES: BillCase[] = [
  { internal: '待财务审批', word: '已发起', hint: '待我方受理', withdraw: true },
  { internal: '待供应商上传确认', word: '待上传材料', hint: '请上传盖章件与发票', upload: '上传材料并确认' },
  { internal: '待财务确认', word: '材料已提交', hint: '待我方确认' },
  { internal: '待付款', word: '待付款', hint: '待我方安排付款' },
  { internal: '支付中', word: '支付中', hint: '付款进行中' },
  { internal: '支付成功', word: '支付成功', hint: '已完成' },
  { internal: '支付失败', word: '支付失败', hint: '请联系我方对接人核对账户' },
  { internal: '已驳回', word: '待重新上传', hint: '我方已驳回：发票抬头不符', upload: '重新上传并确认' },
  { internal: '已退回', word: '已退回', hint: '退回意见：发票抬头不符' },
]

/** 门户结算页禁词: 内部态词 + 内部链节点词 */
const BANNED = [
  '草稿', '待商务审批', '待总经办审批', '待财务审批', '待财务确认', '待供应商上传确认', '待供应商确认',
  '当前节点', '后续', '全链审批', '上一节点', '全链路重走',
]
const assertClean = (el: HTMLElement, where: string): void => {
  const text = `${el.textContent ?? ''}\n${el.innerHTML}`
  for (const w of BANNED) expect(text.includes(w), `${where} 不得出现「${w}」`).toBe(false)
}

describe('S1 申请/结算单表头筛选吃供应商状态词', () => {
  it('申请状态表头分面仅呈现供应商词面，无内部链词且隐藏草稿 (ADR-0022)', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      applyRow('SA-2610-900', { state: '草稿' }),
      applyRow('SA-2610-901', { state: '待商务审批' }),
      applyRow('SA-2610-902', { state: '待供应商确认' }),
      applyRow('SA-2610-903', { state: '待总经办审批' }),
      applyRow('SA-2610-904', { state: '已结算' }),
      applyRow('SA-2610-905', { state: '已回退' }))
    const m = await mount()
    const opts = await optionsOf(m.el, 'state')
    for (const w of ['未开始 (1)', '待确认 (1)', '已确认 (1)', '已结算 (1)', '已回退 (1)']) expect(opts).toContain(w)
    expect(m.el.textContent ?? '').not.toContain('SA-2610-900')
    for (const bad of BANNED) expect(opts.join('|')).not.toContain(bad)
    teardown(m)
  })

  it('结算单状态表头分面仅呈现供应商词面; 表头改「当前状态」', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      ...BILL_CASES.map((c, i) => billRow(`SB-2610-S${901 + i}`, c.internal)))
    const m = await mount()
    await toBillTab(m.el)
    const opts = await optionsOf(m.el, 'state')
    for (const c of BILL_CASES) expect(opts).toContain(`${c.word} (1)`)
    const heads = [...m.el.querySelectorAll('th')].map((th) => (th.textContent ?? '').trim())
    expect(heads.some((h) => h.startsWith('当前状态')), `表头当前状态: ${heads.join('|')}`).toBe(true)
    expect(heads.join('|')).not.toContain('当前节点')
    teardown(m)
  })

  it('申请按供应商状态过滤: 内部态与投影态的「已确认」同行进筛', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      applyRow('SA-2610-901', { state: '待总经办审批' }),
      applyRow('SA-2610-902', { state: '已确认' }),
      applyRow('SA-2610-903', { state: '待供应商确认' }),
      applyRow('SA-2610-904', { state: '未开始' }))
    const m = await mount()
    expect(m.el.textContent).toContain('共 4 条')
    await pickOption(m.el, 'state', '已确认')
    expect(m.el.textContent).toContain('共 2 条')
    await pickOption(m.el, 'state', '待确认', true)
    expect(m.el.textContent).toContain('共 1 条')
    teardown(m)
  })

  it('结算单按供应商状态过滤: 内部态与投影态同格进筛', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      billRow('SB-2610-S901', '待供应商上传确认'),
      billRow('SB-2610-S902', '待上传材料'),
      billRow('SB-2610-S903', '待财务审批'))
    const m = await mount()
    await toBillTab(m.el)
    await pickOption(m.el, 'state', '待上传材料')
    expect(m.el.textContent).toContain('共 2 条')
    await pickOption(m.el, 'state', '已发起', true)
    expect(m.el.textContent).toContain('共 1 条')
    teardown(m)
  })
})

describe('S2 申请动作判据吃 applyPortalStatus (两轨同判)', () => {
  for (const [i, c] of APPLY_CASES.entries()) {
    it(`#${i + 1} ${JSON.stringify(c.internal)} → ${c.word}`, async () => {
      for (const [track, patch] of [['mock', c.internal], ['投影', c.projected]] as const) {
        SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, applyRow('SA-2610-901', patch))
        const m = await mount()
        const more = [...m.el.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === '更多操作')
        if (more) {
          more.click()
          await flushPromises()
          await nextTick()
        }
        const labels = [...btnLabels(m.el), ...[...document.body.querySelectorAll('[role="menuitem"]')].map((e) => (e.textContent ?? '').trim())]
        if (c.word === '待确认') {
          expect(labels, `${track} 待确认出确认+驳回`).toContain('确认无误')
          expect(labels, `${track} 待确认出确认+驳回`).toContain('驳回')
          expect(labels).not.toContain('已确认')
        } else if (c.word === '已确认') {
          expect(labels, `${track} 已确认不出确认/驳回钮`).toContain('已确认')
          expect(labels).not.toContain('确认无误')
          expect(labels).not.toContain('驳回')
          const echo = [...m.el.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === '已确认')
          expect(echo?.hasAttribute('disabled'), `${track} 已确认回显不可点`).toBe(true)
        } else {
          expect(labels, `${track} ${c.word} 不出确认/驳回/已确认`).not.toContain('确认无误')
          expect(labels).not.toContain('驳回')
          expect(labels).not.toContain('已确认')
        }
        teardown(m)
      }
    })
  }
})

describe('S1/S2 结算单状态徽标+次行与动作判据吃 billPortalStatus (两轨同判)', () => {
  for (const [i, c] of BILL_CASES.entries()) {
    it(`#${i + 1} ${c.internal} → ${c.word}`, async () => {
      for (const [track, state] of [['mock', c.internal], ['投影', c.word]] as const) {
        SETTLE_BILLS.splice(0, SETTLE_BILLS.length, billRow('SB-2610-S901', state))
        const m = await mount()
        await toBillTab(m.el)
        const badges = [...m.el.querySelectorAll('.badge')].map((b) => (b.textContent ?? '').trim())
        expect(badges, `${track} 状态徽标`).toContain(c.word)
        expect(m.el.textContent, `${track} 次行提示`).toContain(c.hint)
        const labels = btnLabels(m.el)
        expect(labels.includes('撤回'), `${track} 撤回判据`).toBe(!!c.withdraw)
        if (c.upload) expect(labels, `${track} 上传判据`).toContain(c.upload)
        else {
          expect(labels).not.toContain('上传材料并确认')
          expect(labels).not.toContain('重新上传并确认')
        }
        teardown(m)
      }
    })
  }

  it('待确认申请点「确认无误」: 回执用「已确认」且待同批供应商口径 (无「当前状态 →」)', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      applyRow('SA-2610-901', { state: '待确认', batch: 'BT-202610-001' }),
      applyRow('SA-2610-902', { state: '待确认', batch: 'BT-202610-001', sup: 'S-0099', supplierName: '别家供应商' }))
    const m = await mount()
    let btn = [...m.el.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === '确认无误')
    if (!btn) {
      const more = [...m.el.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === '更多操作')
      more?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await flushPromises()
      await nextTick()
      btn = [...document.body.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')].find((b) => (b.textContent ?? '').trim() === '确认无误')
    }
    btn!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    await nextTick()
    expect(m.el.textContent).toContain('已确认')
    expect(m.el.textContent).not.toContain('当前状态 →')
    teardown(m)
  })

  it('已发起可撤回 (开确认框); 待上传材料可开上传弹窗', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      billRow('SB-2610-S901', '已发起'),
      billRow('SB-2610-S902', '待上传材料'))
    const m = await mount()
    await toBillTab(m.el)
    const withdraw = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '撤回')!
    withdraw.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.el.textContent).toContain('撤回这张结算单')
    teardown(m)

    const m2 = await mount()
    await toBillTab(m2.el)
    const up = [...m2.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '上传材料并确认')!
    up.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m2.el.textContent).toContain('上传材料并确认')
    expect(m2.el.textContent).toContain('提交我方确认')
    teardown(m2)
  })
})

describe('S4 门户结算单付款月份列', () => {
  it('「付款月份」列展示/筛选/排序均使用真实付款月 payMonth 而非结算周期 month', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      billRow('SB-PM-1', '待财务审批', { month: '2026-09', payMonth: '2026-12' }),
      billRow('SB-PM-2', '待财务审批', { month: '2026-10', payMonth: '2026-11' }))
    const m = await mount()
    await toBillTab(m.el)
    const heads = [...m.el.querySelectorAll('th')].map((th) => (th.textContent ?? '').trim())
    const payIdx = heads.findIndex((h) => h.startsWith('付款月份'))
    expect(payIdx).toBeGreaterThanOrEqual(0)
    const rowsBefore = [...m.el.querySelectorAll('tbody tr')].map((tr) => tr.textContent ?? '')
    expect(rowsBefore.some((t) => t.includes('2026-12'))).toBe(true)
    expect(rowsBefore.some((t) => t.includes('2026-11'))).toBe(true)
    // 月份表头分面候选来自 payMonth
    const opts = await optionsOf(m.el, 'payMonth')
    expect(opts).toEqual(['2026-12 (1)', '2026-11 (1)'])
    await pickOption(m.el, 'payMonth', '2026-11')
    expect(m.el.textContent).toContain('共 1 条')
    expect(m.el.textContent).toContain('SB-PM-2')
    // 再选回 12 月 → 只剩 1 条 SB-PM-1（筛的是 payMonth 而非 month）
    await pickOption(m.el, 'payMonth', '2026-12', true)
    expect(m.el.textContent).toContain('共 1 条')
    expect(m.el.textContent).toContain('SB-PM-1')
    // 清空后表头浮层排序按 payMonth
    const clearBtn = [...m.el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('清空全部'))!
    clearBtn.click()
    await flushPromises()
    await nextTick()
    await clickSort(m.el, 'payMonth', '从早到晚')
    const ascRows = [...m.el.querySelectorAll('tbody tr')].map((tr) => tr.textContent ?? '')
    expect(ascRows[0]).toContain('SB-PM-2')
    expect(ascRows[1]).toContain('SB-PM-1')
    teardown(m)
  })
})

describe('S5 门户上传中禁止提交', () => {
  it('附件上传进行中提交按钮禁用且不触发提交', async () => {
    let release!: () => void
    attachMock.uploadAttach.mockImplementation(() => new Promise((resolve) => {
      release = () => resolve({ name: 'a.pdf', size: 10, type: 'application/pdf', path: '' })
    }))
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, billRow('SB-UP-1', '待上传材料'))
    const m = await mount()
    await toBillTab(m.el)
    const up = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '上传材料并确认')!
    up.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const inp = m.el.querySelector('#portal-stamp-input') as HTMLInputElement
    const file = new File(['x'], 'a.pdf', { type: 'application/pdf' })
    Object.defineProperty(inp, 'files', { value: [file], configurable: true })
    inp.dispatchEvent(new Event('change'))
    await nextTick()
    const submit = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('上传中') || (b.textContent ?? '').trim() === '提交并确认')!
    expect(submit.textContent).toContain('上传中')
    expect(submit.hasAttribute('disabled')).toBe(true)
    submit.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    release()
    await flushPromises()
    await nextTick()
    expect(submit.hasAttribute('disabled')).toBe(false)
    teardown(m)
  })
})

describe('S3 门户结算页与弹窗无内部链词', () => {
  it('两轨全态行挂载 + 驳回/上传/发起/撤回弹窗 DOM 无禁词', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      applyRow('SA-2610-901', { state: '待供应商确认' }),
      applyRow('SA-2610-902', { state: '待确认' }),
      applyRow('SA-2610-903', { state: '待总经办审批' }),
      applyRow('SA-2610-904', { state: '已确认' }),
      applyRow('SA-2610-905', { state: '待财务审批' }),
      applyRow('SA-2610-906', { state: '已结算' }),
      applyRow('SA-2610-907', { state: '草稿' }),
      applyRow('SA-2610-908', { state: '已回退' }))
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      ...BILL_CASES.map((c, i) => billRow(`SB-2610-${910 + i}`, c.internal)))
    const m = await mount()
    assertClean(m.el, '申请页签')

    // 驳回弹窗
    ;[...m.el.querySelectorAll('button')].find((b) => b.getAttribute('aria-label') === '驳回')!
      .dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.el.textContent).toContain('驳回结算申请')
    assertClean(m.el, '驳回弹窗')
    ;[...m.el.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === '取消')
      .forEach((b) => b.dispatchEvent(new MouseEvent('click', { bubbles: true })))
    await nextTick()

    // 结算单页签: 说明/蓝条/账户说明/徽标
    await toBillTab(m.el)
    expect(m.el.textContent).toContain('用「当前状态」区分')
    expect(m.el.textContent).toContain('「材料已提交」')
    expect(m.el.textContent).toContain('我方受理前只读展示')
    assertClean(m.el, '结算单页签')

    // 上传弹窗
    ;[...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '上传材料并确认')!
      .dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.el.textContent).toContain('提交我方确认')
    assertClean(m.el, '上传弹窗')
    ;[...m.el.querySelectorAll('button')].filter((b) => (b.textContent ?? '').trim() === '取消')
      .forEach((b) => b.dispatchEvent(new MouseEvent('click', { bubbles: true })))
    await nextTick()

    // 撤回确认框
    ;[...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '撤回')!
      .dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(m.el.textContent).toContain('撤回这张结算单')
    assertClean(m.el, '撤回确认框')
    teardown(m)
  })

  it('发起结算单弹窗与空态词面供应商化、无禁词', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, applyRow('SA-2610-901', { state: '已结算' }))
    const m = await mount()
    await toBillTab(m.el)
    const gen = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === '发起结算单')!
    gen.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    await nextTick()
    expect(m.el.textContent).toContain('交我方受理')
    expect(m.el.textContent).toContain('发起后进入「已发起」')
    assertClean(m.el, '发起弹窗')
    teardown(m)

    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length)
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length)
    const m2 = await mount()
    expect(m2.el.textContent).toContain('还没有结算申请')
    assertClean(m2.el, '申请空态')
    await toBillTab(m2.el)
    expect(m2.el.textContent).toContain('已结算的申请发起后才会出现在这里')
    assertClean(m2.el, '结算单空态')
    teardown(m2)
  })
})

describe('S3 结算单列表金额合计随表头筛选同步 & 分页真实切片', () => {
  it('同页合计 0.30+0.20=0.50; 筛选「待付款」后合计同步更新为 0.20', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      billRow('SB-2610-901', '支付中', { amount: 0.3, mid: 0.15, end: 0.15, paidAmount: 0.1 }),
      billRow('SB-2610-902', '待付款', { amount: 0.2, mid: 0, end: 0.2, paidAmount: 0 }))
    const m = await mount()
    await toBillTab(m.el)
    expect(m.el.querySelector('tfoot')?.textContent).toContain('0.50')
    expect(m.el.textContent).toContain('已付 0.10 / 待付 0.20')
    await pickOption(m.el, 'state', '待付款')
    expect(m.el.querySelector('tfoot')?.textContent).toContain('0.20')
    expect(m.el.querySelector('tfoot')?.textContent).not.toContain('0.50')
    teardown(m)
  })

  it('超过 10 条时客户端真实分页切片 (第1页10条, 共12条)', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      ...Array.from({ length: 12 }, (_, i) => billRow(`SB-PG-${String(i + 1).padStart(2, '0')}`, '待付款', { amount: 10 })))
    const m = await mount()
    await toBillTab(m.el)
    expect(m.el.textContent).toContain('共 12 条')
    expect(m.el.querySelectorAll('tbody tr')).toHaveLength(10)
    expect(m.el.querySelector('tfoot')?.textContent).toContain('120.00')
    teardown(m)
  })
})
