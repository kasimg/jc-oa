// @vitest-environment jsdom
// 客户结算单月录入宽屏重构与客/执双表 9 列垂直对齐 (工单 03):
// 1) SettleWideModal (z-[60])、顶栏唯一「返回月份列表」入口、移除底栏重复返回、上层弹层打开时 before-close 拦截 Esc 抢关;
// 2) 标题行左侧紧凑展示归属月/项数/徽标/项目名/期间, 右侧放置录入方式分段切换(按明细/含税总额)与「添加计价项」;
// 3) 底栏左侧内联「结算说明」与修改态「更正原因」, 次行展示实时最终客户合计与错误校验;
// 4) 客/执双表基于 OaTable + .sd-grid 严格 9 列定宽对齐 (146/182/124/118/136/74/114/150/104 + 客户第 10 列 36px, 执行末列 140px; 含税总额保留 9 列骨架);
// 5) 单价列纵向布局: 输入框 w-full + 「曾调价」whitespace-nowrap 下置右对齐; 悬浮提示一律 v-oa-tip 无原生 title=;
// 6) 执行侧对照卡: 有申请默认展开可一键收起, 无申请收为单行提示; 修改态记录与更正信息卡置底默认折叠。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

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
import { createPinia, setActivePinia } from 'pinia'
import { get, post } from '@/api/http'
import SettleCustomerDrawer from '@/components/SettleCustomerDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import { PROJECTS, type Project } from '@/data/projects'
import { PROJECTS_SEED } from '@/data/projects.seed'
import { SETTLE_APPLIES, type SettleApply } from '@/data/settles'
import type {
  SettleCustomerLine,
  SettleCustomerMonthsView,
  SettleCustomerPeriod,
  SettleCustomerSupplierLine,
  SettleCustomerView,
} from '@/data/settleCustomer'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()
const ADMIN = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] as string[] }
const PM_APPLY = { user: 'shen', name: '沈枭雄', role: '项目经理', can: ['settle.apply'] }

const PROJECT = {
  id: 'PRJ-W03', name: '单月录入宽屏项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project
const D101_SEED = PROJECTS_SEED.find((p) => p.id === 'PRJ-D101') as Project

const KEY1 = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' })
const KEYX = pricingKeyOf({ customerStageId: '', type: '外呼', unit: '条', queue: '', pricingRemark: '' })

function makeLine(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    id: 'L1', customerPricingId: 'CP-1', pricingKey: KEY1, customerStageId: '1',
    customerStageName: '数据采集+标注', stage: '标注', type: '内容审核', unit: '条',
    queue: 'Q-01', pricingRemark: '含返工', ar: 10, qty: 300, amount: 3000,
    coef: 100, bonus: 0, finalAmount: 3000, remark: '首期客户备注', ...over,
  }
}

function makeSupLine(over: Partial<SettleCustomerSupplierLine> = {}): SettleCustomerSupplierLine {
  return {
    pricingKey: KEY1, customerPricingId: 'CP-1', detailId: 'D-1', customerStageId: '1',
    stage: '标注', sup: 'S001', supplierName: '成都云标', applyCode: 'SA-2612-001',
    type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工',
    qty: 300, price: 6, coef: 80, bonus: 100, amount: 1540, ...over,
  }
}

function makeApply(over: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-2612-001', at: `${CUR}-10 10:00`, pm: '沈枭雄', sup: 'S001',
    supplierName: '成都云标', proj: PROJECT.id, month: CUR, payMonth: CUR,
    payer: '镇江嘉创', way: '月末全付', state: '待商务审批', ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 300, price: 6, amount: 1800, coef: 80, bonus: 100, note: '' }],
    attachments: [], ...over,
  } as SettleApply
}

function makePeriod(over: Partial<SettleCustomerPeriod> = {}): SettleCustomerPeriod {
  return {
    id: 'p1', attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-28`, mode: 'detail',
    amount: 3000, lineCount: 1, legacy: false, needsVerify: false, pendingVerify: [],
    snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: PROJECT.name },
    lines: [makeLine()], version: 2, createdAt: `${CUR}-01 09:00`, updatedAt: `${CUR}-02 10:00`,
    remark: '月度对账说明', createdByName: '白慧娟',
    history: [
      {
        id: 'h1', action: 'CORRECT', actionText: '更正', version: 2, actorName: '张三',
        operatedAt: `${CUR}-02 10:00`, occurredOn: `${CUR}-28`, reason: '客户复核改数量',
        changes: [{ field: 'amount', label: '金额', before: '2000.00', after: '3000.00' }],
      },
    ],
    ...over,
  }
}

function makeView(over: Partial<SettleCustomerView> = {}): SettleCustomerView {
  const applyRow = makeApply()
  return {
    project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: true, entered: true, total: 3000,
    lines: [makeLine()],
    apply: { key: 'SA-2612-001', state: '待商务审批', supplierCount: 1, rows: [applyRow] },
    supplierTotal: 1540,
    supplierLines: [makeSupLine()],
    pendingTotal: 0,
    periods: [makePeriod()],
    customerCycle: { projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结', startDay: null, endDay: null },
    needsVerify: false,
    pricingOptions: [{
      customerPricingId: 'CP-2', pricingKey: pricingKeyOf({ customerStageId: '2', type: '质检抽查', unit: '条', queue: '', pricingRemark: '' }),
      customerStageId: '2', customerStageName: '质检抽查', stage: '质检', type: '质检抽查', unit: '条',
      queue: '', pricingRemark: '', ar: 5, disabled: false, available: true,
    }],
    ...over,
  }
}

function makeMonths(project: Project = PROJECT): SettleCustomerMonthsView {
  return {
    project: project.id,
    projectName: project.name,
    customerTotal: 3000,
    supplierPayable: 1540,
    pendingTotal: 0,
    diff: 1460,
    customerCycle: { projectId: project.id, projectName: project.name, type: 'monthly', label: '自然月结', startDay: null, endDay: null },
    months: [{
      month: CUR, exists: true, entered: true, total: 3000, updatedAt: `${CUR}-02 10:00`,
      applyState: '待商务审批', periodCount: 1, needsVerify: false,
      startOn: `${CUR}-01`, endOn: `${CUR}-28`, supplierPayable: 1540, pendingTotal: 0, diff: 1460,
    }],
  }
}

interface Host { el: HTMLDivElement; app: App; state: { open: boolean } }
const hosts: Host[] = []
const seededProjects: Project[] = []
const SEED_BACKUP = SETTLE_APPLIES.map((a) => ({ ...a }))

afterAll(() => { SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...SEED_BACKUP) })

function ensureProject(project: Project): Project {
  const hit = PROJECTS.find((p) => p.id === project.id)
  if (hit) return hit
  const copy = structuredClone(project)
  PROJECTS.push(copy)
  seededProjects.push(copy)
  return copy
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await flushPromises()
  await nextTick()
}

function okRows(rows: unknown): { code: string; message: string; data: { rows: unknown } } {
  return { code: 'OK', message: 'ok', data: { rows } }
}

async function mountAndOpenDetail(opts: {
  project?: Project
  account?: Record<string, unknown>
  view?: SettleCustomerView
  historyRows?: unknown[]
} = {}): Promise<{ host: Host; detail: HTMLElement }> {
  const project = opts.project ?? PROJECT
  const view = opts.view ?? makeView({ project: project.id, projectName: project.name })
  const historyRows = opts.historyRows ?? [{
    id: '11', customerPricingId: 'CP-1', side: 'customer', entryKind: 'price_change',
    priceField: 'ar_price', priceBefore: '8', priceAfter: '10', missing: [],
    operatorName: '白慧娟', effectiveAt: `${CUR}-01 08:00`, changeReason: '调高报价',
  }]
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) return okRows(makeMonths(project))
    if (u.startsWith('/settleCustomer?')) return okRows(view)
    if (u.startsWith('/pricingHistory')) return okRows(historyRows)
    return okRows([])
  })

  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt((opts.account ?? ADMIN) as never)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDrawer, {
      project,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.use(pinia)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  const host = { el, app, state }
  hosts.push(host)

  state.open = true
  await tick()
  const parent = overlayAt(el, 'z-[var(--z-modal)]')!
  parent.querySelector<HTMLTableRowElement>('tbody tr')!.click()
  await tick()
  const detail = overlayAt(el, 'z-[60]')!
  return { host, detail }
}

function overlayAt(el: HTMLElement, z: string): HTMLElement | null {
  return [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')].find((x) => x.classList.contains(z)) ?? null
}

function buttonIn(scope: HTMLElement, text: string): HTMLButtonElement {
  const all = [...scope.querySelectorAll<HTMLElement>('button, [role="button"]')]
  const hit = all.find((b) => (b.textContent ?? '').trim() === text)
    ?? all.find((b) => b.tagName === 'BUTTON' && (b.textContent ?? '').includes(text))
    ?? all.find((b) => (b.textContent ?? '').includes(text))
  if (!hit) {
    throw new Error(`找不到按钮「${text}」; 实有: ${all.map((b) => (b.textContent ?? '').trim()).filter(Boolean).join(' / ')}`)
  }
  return hit as HTMLButtonElement
}

function tablesIn(detail: HTMLElement): HTMLTableElement[] {
  return [...detail.querySelectorAll<HTMLTableElement>('table')]
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  clearToasts()
  localStorage.removeItem('oa-copy.session')
})

afterEach(() => {
  for (const p of seededProjects.splice(0)) {
    const i = PROJECTS.indexOf(p)
    if (i >= 0) PROJECTS.splice(i, 1)
  }
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  document.body.innerHTML = ''
  localStorage.removeItem('oa-copy.session')
  clearToasts()
})

describe('工单 03 · 宽弹窗壳、顶底栏布局与源码规范', () => {
  it('切换至 SettleWideModal、无裸 <table>、无原生 title=、无裸 ← 字符、无重复 Esc 监听', () => {
    const detailSrc = readFileSync(join(process.cwd(), 'src/components/SettleCustomerDetailDrawer.vue'), 'utf8')
    const execSrc = readFileSync(join(process.cwd(), 'src/components/SettleCustomerExecCard.vue'), 'utf8')
    const priceCellSrc = readFileSync(join(process.cwd(), 'src/components/SettleCustomerPriceCell.vue'), 'utf8')

    expect(detailSrc).toContain('<SettleWideModal')
    expect(detailSrc).not.toMatch(/<table[\s>]/)
    expect(execSrc).not.toMatch(/<table[\s>]/)
    expect(detailSrc).not.toContain('window.addEventListener(\'keydown\'')
    expect(detailSrc).not.toMatch(/>\s*←/)
    expect(detailSrc.replace(/<(?:ConfirmBox|SettleWideModal|Drawer)\b[^>]*>/gs, '')).not.toMatch(/\btitle="/)
    expect(execSrc).not.toMatch(/\btitle="/)
    expect(priceCellSrc).not.toMatch(/\btitle="/)
    expect(detailSrc).not.toMatch(/rgba\(|shadow-\[/)
  })

  it('顶栏左上角唯一「返回月份列表」入口且底栏无重复返回钮; 录入方式置标题行右侧、说明/更正原因置底栏', async () => {
    const { host, detail } = await mountAndOpenDetail()

    // 居中宽弹窗壳 z-[60]
    expect(detail.innerHTML).toContain('width: min(1600px, 96vw)')

    // 顶栏唯一「返回月份列表」, 底栏无「返回」按钮
    const backBtns = [...detail.querySelectorAll<HTMLButtonElement>('button')]
      .filter((b) => (b.textContent ?? '').includes('返回'))
    expect(backBtns).toHaveLength(1)
    expect(backBtns[0]!.textContent).toContain('返回月份列表')

    // 标题行右侧有「录入方式」分段切换 (按明细 / 含税总额) 与「添加计价项」
    const segGroup = detail.querySelector('[role="group"][aria-label="录入方式"]')
    expect(segGroup).toBeTruthy()
    expect(buttonIn(segGroup as HTMLElement, '按明细')).toBeTruthy()
    expect(buttonIn(segGroup as HTMLElement, '含税总额')).toBeTruthy()
    expect(buttonIn(detail, '添加计价项')).toBeTruthy()

    // 结算说明与更正原因位于固定底栏且与取消/保存同行
    const footerArea = detail.querySelector('.border-t.border-line')!
    expect(footerArea.querySelector('input[aria-label="结算说明"]')).toBeTruthy()
    expect(footerArea.querySelector('input[aria-label="更正原因"]')).toBeTruthy()
    expect(buttonIn(footerArea as HTMLElement, '取消')).toBeTruthy()
    expect(buttonIn(footerArea as HTMLElement, '保存')).toBeTruthy()
    expect(footerArea.textContent).toContain('最终客户合计：3,000.00 元')

    // 点击顶栏「返回月份列表」退出到月份总览
    backBtns[0]!.click()
    await tick()
    expect(overlayAt(host.el, 'z-[60]')).toBeNull()
    expect(overlayAt(host.el, 'z-[var(--z-modal)]')).toBeTruthy()
  })
})

describe('工单 03 · 客/执双表 9 列定宽对齐、含税总额骨架、单价纵向排版', () => {
  it('上下双表基于 .sd-grid + OaTable 共用 9 列定宽骨架 (146/182/124/118/136/74/114/150/104 + 客户第10列 36px, 执行末列 140px)', async () => {
    const { detail } = await mountAndOpenDetail()
    const tables = tablesIn(detail)
    expect(tables).toHaveLength(2)

    const custThs = [...tables[0]!.querySelectorAll('thead th')]
    const execThs = [...tables[1]!.querySelectorAll('thead th')]
    expect(custThs).toHaveLength(10)
    expect(execThs).toHaveLength(9)

    const sharedWidths = ['w-[146px]', 'w-[182px]', 'w-[124px]', 'w-[118px]', 'w-[136px]', 'w-[74px]', 'w-[114px]', 'w-[150px]']
    sharedWidths.forEach((w, i) => {
      expect(custThs[i]!.className).toContain(w)
      expect(execThs[i]!.className).toContain(w)
    })
    expect(custThs[8]!.className).toContain('w-[104px]')
    expect(custThs[9]!.className).toContain('w-[36px]')
    expect(execThs[8]!.className).toContain('w-[140px]')

    // 仅第 8 列小计列挂 sub-col / sub-cell / sub-foot
    expect(custThs[7]!.classList.contains('sub-col')).toBe(true)
    expect(execThs[7]!.classList.contains('sub-col')).toBe(true)
    expect(tables[0]!.querySelector('tfoot td.sub-foot')?.textContent?.trim()).toBe('3,000.00')
    expect(tables[1]!.querySelector('tfoot td.sub-foot')?.textContent?.trim()).toBe('1,540.00')

    // 客户表第 10 列为极简纯图标 + 按钮承担「同项加一行」
    const splitBtn = tables[0]!.querySelector<HTMLButtonElement>('tbody button[aria-label="同项加一行"]')
    expect(splitBtn).toBeTruthy()
    expect((splitBtn!.textContent ?? '').trim()).toBe('')
    splitBtn!.click()
    await tick()
    expect(tables[0]!.querySelectorAll('tbody tr')).toHaveLength(2)
  })

  it('含税总额模式原地露出总额框, 保留 9 列对齐骨架并隐藏第 10 列与添加计价项钮', async () => {
    const { detail } = await mountAndOpenDetail()
    buttonIn(detail, '含税总额').click()
    await tick()

    const grossInp = detail.querySelector<HTMLInputElement>('input[aria-label="含税总额"]')
    expect(grossInp).toBeTruthy()
    grossInp!.value = '6666.66'
    grossInp!.dispatchEvent(new Event('input'))
    await tick()

    expect([...detail.querySelectorAll('button')].some((b) => (b.textContent ?? '').includes('添加计价项'))).toBe(false)
    const custTable = tablesIn(detail)[0]!
    const custThs = [...custTable.querySelectorAll('thead th')]
    expect(custThs).toHaveLength(9)
    expect(custThs[8]!.className).toContain('w-[140px]')
    expect(custTable.querySelector('button[aria-label="同项加一行"]')).toBeNull()
    expect(custTable.querySelector('tfoot td.sub-foot')?.textContent?.trim()).toBe('6,666.66')
  })

  it('单价列纵向布局: 输入框占满 100%, 曾调价按钮横排不换行置于下方右对齐, 点击打开调价历史且不触发 Esc 抢关', async () => {
    const { host, detail } = await mountAndOpenDetail()
    const arInp = detail.querySelector<HTMLInputElement>('input[aria-label="AR"]')!
    expect(arInp.className).toContain('w-full')
    const cellWrap = arInp.parentElement!
    expect(cellWrap.className).toContain('flex-col')
    expect(cellWrap.className).toContain('items-end')

    const hintBtn = buttonIn(detail, '曾调价')
    expect(hintBtn.className).toContain('whitespace-nowrap')
    hintBtn.click()
    await tick()

    const histDrawer = overlayAt(host.el, 'z-[70]')
    expect(histDrawer).toBeTruthy()
    expect(histDrawer!.textContent).toContain('调价历史')

    // 有调价历史抽屉时按 Esc 不能抢关底下的单月录入宽弹窗
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()
    expect(overlayAt(host.el, 'z-[60]')).toBeTruthy()
  })
})

describe('工单 03 · 执行侧对照卡默认展开/收起、审批层 Esc 防抢关、记录卡默认折叠', () => {
  it('有申请时执行侧对照表默认展开并支持一键收起, 无申请时收为单行提示', async () => {
    const { detail } = await mountAndOpenDetail()
    expect(tablesIn(detail)).toHaveLength(2)
    expect(detail.textContent).toContain('申请单号 SA-2612-001')

    // 一键收起执行侧对照卡
    buttonIn(detail, '收起明细').click()
    await tick()
    expect(tablesIn(detail)).toHaveLength(1)
    expect(buttonIn(detail, '展开明细')).toBeTruthy()

    // 无申请月收为单行轻提示
    for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
    const noApply = await mountAndOpenDetail({
      view: makeView({ apply: null, supplierTotal: 0, supplierLines: [] }),
    })
    expect(tablesIn(noApply.detail)).toHaveLength(1)
    expect(noApply.detail.textContent).toContain('当月还没有结算申请')
  })

  it('审批 z-[70] 与重提 z-[80] 打开时按 Esc 不得抢关 z-[60] 单月录入弹窗', async () => {
    const project = ensureProject({ ...D101_SEED, bizOwners: ['白慧娟'] })
    const returnedApply = makeApply({
      proj: project.id, state: '已回退', ver: 2, note: '重核数量',
      lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 5, amount: 500, coef: 100, bonus: 0, note: '' }],
    })
    const { host, detail } = await mountAndOpenDetail({
      project,
      account: PM_APPLY,
      view: makeView({
        project: project.id, projectName: project.name,
        apply: { key: 'SA-2612-001', state: '已回退', supplierCount: 1, rows: [returnedApply] },
      }),
    })

    buttonIn(detail, '审批结算申请').click()
    await tick()
    expect(overlayAt(host.el, 'z-[70]')).toBeTruthy()

    // 在审批弹窗内打开修改重提 (z-[80])
    buttonIn(overlayAt(host.el, 'z-[70]')!, '修改重提').click()
    await tick()
    expect(overlayAt(host.el, 'z-[80]')).toBeTruthy()

    // 按 Esc 仅关最上层 z-[80], z-[70] 与 z-[60] 仍保留
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    expect(overlayAt(host.el, 'z-[70]')).toBeTruthy()
    expect(overlayAt(host.el, 'z-[60]')).toBeTruthy()

    // 再按 Esc 仅关 z-[70], z-[60] 仍保留
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[60]')).toBeTruthy()
  })

  it('修改态「记录与更正信息」置底默认折叠为单行摘要条, 点击展开完整更正历史与迁月表单', async () => {
    const { detail } = await mountAndOpenDetail()
    expect(detail.textContent).toContain('记录与更正信息')
    expect(detail.textContent).toContain('创建人：白慧娟')
    expect(detail.textContent).toContain(`创建时间：${CUR}-01 09:00`)
    expect(detail.textContent).toContain('更正记录 1 条')
    // 默认折叠时完整更正历史内容未展开
    expect(detail.textContent).not.toContain('客户复核改数量')

    buttonIn(detail, '展开历史').click()
    await tick()
    expect(detail.textContent).toContain('客户复核改数量')
    expect(detail.textContent).toContain('张三')

    // 支持未匹配执行行在执行侧对照卡中独立展示
    for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
    const withUnmatched = await mountAndOpenDetail({
      view: makeView({
        supplierTotal: 1940,
        supplierLines: [
          makeSupLine(),
          makeSupLine({
            pricingKey: KEYX, customerPricingId: undefined, customerStageId: '',
            stage: '外呼', sup: 'S002', supplierName: '数点科技', applyCode: 'SA-2612-002',
            type: '外呼', amount: 400, qty: 100, price: 4, coef: 100, bonus: 0,
          }),
        ],
      }),
    })
    const execTable = tablesIn(withUnmatched.detail)[1]!
    expect(execTable.textContent).toContain('未匹配')
    expect(execTable.textContent).toContain('数点科技')
    expect(execTable.querySelector('tfoot td.sub-foot')?.textContent?.trim()).toBe('1,940.00')
  })

  it('已按含税总额保存的月份 (period.lines=[]) 与存量多笔未选原记录态, 执行侧对照卡回退 view.lines 正确识别归属环节且不误标未匹配', async () => {
    // 1) 已按含税总额保存的月份: period.lines=[], view.lines 仍带客户计价项
    const grossPeriod = makePeriod({
      id: 'pg', mode: 'gross', amount: 5000, lineCount: 0, lines: [],
    })
    const { detail: grossDetail } = await mountAndOpenDetail({
      view: makeView({
        total: 5000,
        lines: [makeLine({ qty: 0, amount: 0, finalAmount: 0 })],
        periods: [grossPeriod],
      }),
    })
    const grossExec = tablesIn(grossDetail)[1]!
    expect(grossExec.textContent).toContain('归属：数据采集+标注')
    expect(grossExec.textContent).not.toContain('未匹配计价行')
    expect(grossExec.textContent).not.toContain('未匹配 · 不分摊')
    expect(grossExec.textContent).not.toContain('项未匹配')
    expect(grossExec.querySelector('tfoot td.sub-foot')?.textContent?.trim()).toBe('1,540.00')

    // 2) 存量同月多笔未选原记录态: lines 为空, 回退 view.lines 识别已匹配归属环节
    for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
    const p1 = makePeriod({ id: 'p1', startOn: `${CUR}-01`, endOn: `${CUR}-15`, amount: 1200 })
    const p2 = makePeriod({ id: 'p2', startOn: `${CUR}-16`, endOn: `${CUR}-28`, amount: 1800 })
    const { detail: legacyDetail } = await mountAndOpenDetail({
      view: makeView({
        total: 3000,
        lines: [makeLine()],
        periods: [p1, p2],
      }),
    })
    const legacyExec = tablesIn(legacyDetail)[0]!
    expect(legacyExec.textContent).toContain('归属：数据采集+标注')
    expect(legacyExec.textContent).not.toContain('未匹配计价行')
    expect(legacyExec.textContent).not.toContain('未匹配 · 不分摊')
    expect(legacyExec.textContent).not.toContain('项未匹配')
  })

  it('触发校验错误时底栏次行仍常驻显示实时合计与快捷键, 修改更正原因/含税总额/明细后自动清除过期错误', async () => {
    const { detail } = await mountAndOpenDetail()
    const footerArea = detail.querySelector('.border-t.border-line')!

    // 1) 明细态改数量后未填更正原因直接点保存 -> 校验报错与实时合计、快捷键同屏显示
    const qtyInp = detail.querySelector<HTMLInputElement>('input[aria-label="数量"]')!
    qtyInp.value = '350'
    qtyInp.dispatchEvent(new Event('input'))
    await tick()
    expect(footerArea.textContent).toContain('最终客户合计：3,500.00 元')

    buttonIn(footerArea as HTMLElement, '保存').click()
    await tick()
    expect(footerArea.textContent).toContain('更正金额、日期或归属月必须填写原因')
    expect(footerArea.textContent).toContain('最终客户合计：3,500.00 元')
    expect(footerArea.textContent).toContain('快捷键：Esc 返回月份列表')

    // 修改更正原因 -> 错误提示自动清除, 实时合计仍在
    const reasonInp = footerArea.querySelector<HTMLInputElement>('input[aria-label="更正原因"]')!
    reasonInp.value = '客户确认调增'
    reasonInp.dispatchEvent(new Event('input'))
    await tick()
    expect(footerArea.textContent).not.toContain('更正金额、日期或归属月必须填写原因')
    expect(footerArea.textContent).toContain('最终客户合计：3,500.00 元')

    // 2) 含税总额态填非法负数点保存 -> 报错与含税总额实时合计同屏, 改为合法值或改结算说明自动清除错误
    buttonIn(detail, '含税总额').click()
    await tick()
    const grossInp = detail.querySelector<HTMLInputElement>('input[aria-label="含税总额"]')!
    grossInp.value = '-10'
    grossInp.dispatchEvent(new Event('input'))
    await tick()
    buttonIn(footerArea as HTMLElement, '保存').click()
    await tick()
    expect(footerArea.textContent).toContain('含税总额须填写大于等于 0 的金额')
    expect(footerArea.textContent).toContain('含税总额：-10.00 元')

    grossInp.value = '4000'
    grossInp.dispatchEvent(new Event('input'))
    await tick()
    expect(footerArea.textContent).not.toContain('含税总额须填写大于等于 0 的金额')
    expect(footerArea.textContent).toContain('含税总额：4,000.00 元')

    // 3) 再次触发错误后修改明细数量或结算说明 -> 同样清除过期错误
    reasonInp.value = ''
    reasonInp.dispatchEvent(new Event('input'))
    await tick()
    buttonIn(footerArea as HTMLElement, '保存').click()
    await tick()
    expect(footerArea.textContent).toContain('更正金额、日期或归属月必须填写原因')
    const remarkInp = footerArea.querySelector<HTMLInputElement>('input[aria-label="结算说明"]')!
    remarkInp.value = '补充说明'
    remarkInp.dispatchEvent(new Event('input'))
    await tick()
    expect(footerArea.textContent).not.toContain('更正金额、日期或归属月必须填写原因')
  })
})
