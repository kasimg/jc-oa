// @vitest-environment jsdom
// 01 计价修改与调价历史 Web 侧: 已有报价调价必填原因 (编辑/供应商计价/区间)、失败留原值、
// 队列备注独立修改免原因、历史台账展示原价/新价/时间/经办人/原因与缺失「未知」。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import ProjRangeEditModal from '@/components/ProjRangeEditModal.vue'
import ProjSupplierPricingModal from '@/components/ProjSupplierPricingModal.vue'
import PricingHistoryPage from '@/views/pricinghistory/index.vue'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PRICE_CHANGE_REASON_MSG, projectPricingNeedsReason } from '@/biz/pricing'
import {
  PROJECTS, addParty, createProject, deleteRange, saveRange,
  saveSupplierPricing, updateProject, type ProjPricingRow, type Project,
} from '@/data/projects'
import { PRICING_HISTORY_ROWS, pricingHistoryPriceText, pricingHistoryRowOf } from '@/data/pricingHistory'

const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const flush = async (): Promise<void> => {
  for (let i = 0; i < 6; i++) { await nextTick(); await Promise.resolve() }
}

const STAGE_SEED = JSON.parse(JSON.stringify(PRICING_CONFIG.customerStages)) as typeof PRICING_CONFIG.customerStages

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '标+检', stages: ['标', '检'], sortNo: 0 })
  document.body.innerHTML = ''
  PRICING_HISTORY_ROWS.splice(0, PRICING_HISTORY_ROWS.length)
})

afterEach(() => {
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    ...STAGE_SEED.map((r) => ({ ...r, stages: [...r.stages] })))
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

function pricingRow(over: Partial<ProjPricingRow> = {}): ProjPricingRow {
  return {
    id: 'CP1', customerPricingId: 'CP1', customerStageId: '1', customerStageName: '标+检',
    type: '语音转写', unit: '条', queue: '旧队列', remark: '旧备注', ar: 10, est: 100, people: 1,
    stages: [{
      stage: '标',
      details: [{
        id: 'D1', comboId: 'D1', type: '语音转写', unit: '条', queue: '旧队列', remark: '旧备注',
        ap: 2.5, doneManual: 0, done: 0,
      }],
    }],
    ...over,
  }
}

async function makeDataProject(row: ProjPricingRow = pricingRow()): Promise<Project> {
  return createProject({
    name: '调价数据测试' + Math.random().toString(36).slice(2), customer: 'C101', pm: '沈枭雄',
    pms: ['沈枭雄'], bizOwners: ['林川'], started: '2026-01-01', deadline: '', accuracy: '',
    insiders: 0, members: [], tags: [], stages: ['标'],
    customerStages: ['1'], pricingRows: [row],
  })
}

function baseInput(p: Project, rows: ProjPricingRow[], reason?: string) {
  return {
    name: p.name, customer: p.customer, pm: p.pm, pms: p.pms, bizOwners: p.bizOwners,
    started: p.started, deadline: p.deadline, accuracy: p.accuracy, insiders: p.insiders,
    members: p.members ?? [], tags: p.tags, stages: p.stages,
    customerStages: p.customerStageIds ?? ['1'], pricingRows: rows, reason,
  }
}

function inputByLabel(root: ParentNode, labelText: string): HTMLInputElement {
  const label = [...root.querySelectorAll('label')].find((l) => (l.textContent ?? '').trim().startsWith(labelText))
  const inp = label?.parentElement?.querySelector<HTMLInputElement>('input')
  if (!inp) throw new Error(`字段「${labelText}」输入框不在场`)
  return inp
}

async function typeInto(inp: HTMLInputElement, value: string): Promise<void> {
  inp.value = value
  inp.dispatchEvent(new Event('input'))
  await flush()
}

describe('01 调价原因数据层与历史台账展示', () => {
  it('更新已有承接单价/执行参考价缺原因拒绝且原值不变; 队列备注免原因; 带原因成功', async () => {
    const before = PROJECTS.length
    const p = await makeDataProject()
    const created = PROJECTS.find((x) => x.id === p.id)!
    expect(created.pricingRows?.[0]?.ar).toBe(10)
    const changed = [{ ...pricingRow({ ar: 12, stages: [{ stage: '标', details: [{ id: 'D1', comboId: 'D1', type: '语音转写', unit: '条', queue: '旧队列', remark: '旧备注', ap: 3, doneManual: 0, done: 0 }] }] }) }]
    await expect(updateProject(p.id, baseInput(created, changed))).rejects.toThrow(PRICE_CHANGE_REASON_MSG)
    expect(created.pricingRows?.[0]?.ar).toBe(10)
    expect(created.pricingRows?.[0]?.stages?.[0]?.details?.[0]?.ap).toBe(2.5)

    // 只改队列/备注: 原因选填
    const queueOnly = [{ ...pricingRow({ queue: '新队列', remark: '新备注' }) }]
    expect(projectPricingNeedsReason(created, queueOnly)).toBe(false)
    await updateProject(p.id, baseInput(created, queueOnly))
    expect(created.pricingRows?.[0]?.queue).toBe('新队列')
    expect(created.pricingRows?.[0]?.remark).toBe('新备注')
    expect(created.pricingRows?.[0]?.ar).toBe(10)

    await updateProject(p.id, baseInput(created, changed, '客户议价上调'))
    expect(created.pricingRows?.[0]?.ar).toBe(12)
    expect(created.pricingRows?.[0]?.stages?.[0]?.details?.[0]?.ap).toBe(3)
    PROJECTS.splice(before)
  })

  it('首次填写价格免原因; 供应商改价/删区间缺原因拒绝', async () => {
    const before = PROJECTS.length
    const p = await makeDataProject(pricingRow({ ar: null, stages: [{ stage: '标', details: [{ id: 'D1', comboId: 'D1', type: '语音转写', unit: '条', queue: '旧队列', remark: '旧备注', ap: null, doneManual: 0, done: 0 }] }] }))
    const created = PROJECTS.find((x) => x.id === p.id)!
    const fillPrice = [{ ...pricingRow({ ar: 8, stages: [{ stage: '标', details: [{ id: 'D1', comboId: 'D1', type: '语音转写', unit: '条', queue: '旧队列', remark: '旧备注', ap: 1.5, doneManual: 0, done: 0 }] }] }) }]
    expect(projectPricingNeedsReason(created, fillPrice)).toBe(false)
    await updateProject(p.id, baseInput(created, fillPrice))
    expect(created.pricingRows?.[0]?.ar).toBe(8)

    const cid = created.lines![0]!.combos[0]!.id!
    await addParty(p.id, 'S001', '成都云标', [
      { comboId: cid, type: '语音转写', unit: '条', stage: '标', ap: 20 },
    ])
    await expect(saveSupplierPricing(p.id, 'S001', '成都云标', [
      { comboId: cid, type: '语音转写', unit: '条', stage: '标', ap: 22 },
    ])).rejects.toThrow(PRICE_CHANGE_REASON_MSG)
    expect(created.parties[0]?.items[0]?.ap).toBe(20)
    await saveSupplierPricing(p.id, 'S001', '成都云标', [
      { comboId: cid, type: '语音转写', unit: '条', stage: '标', ap: 22 },
    ], '供应商调价')
    expect(created.parties[0]?.items[0]?.ap).toBe(22)

    // 已有报价时新增/编辑区间: 仅留区间备注不填独立原因拒绝; 独立原因与区间备注分别保存
    await expect(saveRange(p.id, 'S001', '成都云标', 0, 'add', -1,
      { ap: 25, ar: null, from: '2026-02-01', to: '2099-12-31', note: '起始价格' }))
      .rejects.toThrow(PRICE_CHANGE_REASON_MSG)
    await saveRange(p.id, 'S001', '成都云标', 0, 'add', -1,
      { ap: 25, ar: null, from: '2026-02-01', to: '2099-12-31', note: '新增档位' }, '补充档位')
    expect(created.parties[0]?.items[0]?.ranges?.at(-1)).toMatchObject({ note: '新增档位' })
    await expect(deleteRange(p.id, 'S001', '成都云标', 0, 0)).rejects.toThrow(PRICE_CHANGE_REASON_MSG)
    const rangeCount = created.parties[0]?.items[0]?.ranges?.length ?? 0
    expect(rangeCount).toBeGreaterThan(1)
    await deleteRange(p.id, 'S001', '成都云标', 0, 0, '取消区间')
    expect(created.parties[0]?.items[0]?.ranges?.length).toBe(rangeCount - 1)
    // 修改已有区间价缺原因拒绝 (备注非空也不能代替原因)
    await expect(saveRange(p.id, 'S001', '成都云标', 0, 'add', -1,
      { ap: 26, ar: null, from: '2026-02-01', to: '2099-12-31', note: '旧备注' }))
      .rejects.toThrow(PRICE_CHANGE_REASON_MSG)
    PROJECTS.splice(before)
  })

  it('历史台账展示调价前后、经办人、时间、原因; 缺失原价标为未知', () => {
    const change = pricingHistoryRowOf({
      id: '1', side: 'customer', sideText: '客户侧', entryKind: 'price_change', entryKindText: '价格变动',
      bizDate: '2026-12-01', priceField: 'ar_price', priceBefore: '10', priceAfter: '12',
      effectiveAt: '2026-12-01 10:00:00', operatorName: '商务甲', changeReason: '客户议价上调',
      projectCode: 'PRJ-A', missing: [],
    })
    expect(pricingHistoryPriceText(change, 'priceBefore')).toBe('10')
    expect(pricingHistoryPriceText(change, 'priceAfter')).toBe('12')
    const missing = pricingHistoryRowOf({
      id: '2', side: 'customer', entryKind: 'customer_pricing', projectCode: 'PRJ-A',
      arPrice: '', missing: ['ar_price'],
    })
    expect(pricingHistoryPriceText(missing, 'arPrice')).toBe('未知')
    const legacySettle = pricingHistoryRowOf({
      id: '3', side: 'execution', entryKind: 'execution_settlement', projectCode: 'PRJ-A',
      execRefPrice: '', missing: ['exec_ref_price', 'price_source'],
    })
    expect(pricingHistoryPriceText(legacySettle, 'execRefPrice')).toBe('未知')
  })

  it('历史台账页面: 列与详情含原价/新价/经办人/时间/原因, 缺失报价显示未知', async () => {
    const src = read('src/views/pricinghistory/index.vue')
    for (const key of ['priceBefore', 'priceAfter', 'operatorName', 'changeReason', 'pricingHistoryPriceText']) {
      expect(src).toContain(key)
    }
    PRICING_HISTORY_ROWS.splice(0, PRICING_HISTORY_ROWS.length,
      pricingHistoryRowOf({
        id: '1', side: 'customer', sideText: '客户侧', entryKind: 'price_change', entryKindText: '价格变动',
        bizDate: '2026-12-01', priceField: 'ar_price', priceBefore: '10', priceAfter: '12',
        effectiveAt: '2026-12-01 10:00:00', operatorName: '商务甲', changeReason: '客户议价上调',
        projectCode: 'PRJ-A', missing: [],
      }),
      pricingHistoryRowOf({
        id: '2', side: 'customer', sideText: '客户侧', entryKind: 'customer_pricing', entryKindText: '承接报价',
        bizDate: '2026-11-01', projectCode: 'PRJ-A', arPrice: '', missing: ['ar_price'],
      }))
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/:pathMatch(.*)*', component: { render: () => h('div') } }],
    })
    await router.push('/pricinghistory')
    await router.isReady()
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(PricingHistoryPage)
    app.use(createPinia())
    app.use(router)
    app.mount(el)
    await flush()
    await flush()
    const text = el.textContent ?? ''
    expect(text).toContain('原价')
    expect(text).toContain('新价')
    expect(text).toContain('经办人')
    expect(text).toContain('变更原因')
    expect(text).toContain('10')
    expect(text).toContain('12')
    expect(text).toContain('商务甲')
    expect(text).toContain('客户议价上调')
    expect(text).toContain('未知')
    app.unmount()
    el.remove()
  })
})

describe('01 价格编辑 UI: 缺原因错误提示与补原因保存', () => {
  it('ProjEditDrawer: 调高已有承接单价缺原因报错且不保存, 填原因后保存成功', async () => {
    const before = PROJECTS.length
    const p: Project = {
      id: 'PRJ-RC-1', name: '调价抽屉项目', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['林川'],
      state: '执行中', customer: 'C101', customerName: '客户', started: '2026-01-01', deadline: '',
      accuracy: '', createdAt: '2026-01-01', tags: [], insiders: 0, stages: ['标'],
      customerStageIds: ['1'], customerStageNames: ['标+检'], pricing: [], parties: [], logs: [],
      pricingRows: [pricingRow()],
    }
    PROJECTS.push(p)
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project: p })
    const app = createApp({ render: () => h(ProjEditDrawer, props) })
    app.use(createPinia())
    app.mount(el)
    props.open = true
    await flush()

    const arInput = [...el.querySelectorAll<HTMLInputElement>('label')]
      .find((l) => (l.textContent ?? '').startsWith('承接单价（AR）'))!
      .parentElement!.querySelector<HTMLInputElement>('input')!
    await typeInto(arInput, '12')
    const saveBtn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('保存'))!
    saveBtn.click()
    await flush()
    expect(el.textContent).toContain(PRICE_CHANGE_REASON_MSG)
    expect(PROJECTS.find((x) => x.id === p.id)?.pricingRows?.[0]?.ar).toBe(10)

    await typeInto(inputByLabel(el, '调价原因'), '客户议价上调')
    saveBtn.click()
    await flush()
    expect(el.textContent).not.toContain(PRICE_CHANGE_REASON_MSG)
    expect(PROJECTS.find((x) => x.id === p.id)?.pricingRows?.[0]?.ar).toBe(12)
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('ProjSupplierPricingModal: 改已有执行参考价缺原因报错, 填原因后保存', async () => {
    const before = PROJECTS.length
    const p = await createProject({
      name: '供应商调价弹窗' + Math.random().toString(36).slice(2), customer: 'C101', pm: '沈枭雄',
      started: '2026-12-15', deadline: '', accuracy: '', insiders: 0, members: [], tags: [], stages: ['标'],
      customerStage: '1', customerStageName: '标+检', ar: 10,
      lines: [{ stage: '标', templateId: '1', combos: [{ vals: { data_type: '语音转写', unit: '条' }, est: 10, doneManual: 0 }] }],
    })
    const cid = p.lines![0]!.combos[0]!.id!
    await addParty(p.id, 'S001', '成都云标', [
      { comboId: cid, type: '语音转写', unit: '条', stage: '标', ap: 20 },
    ])
    const el = document.createElement('div')
    document.body.appendChild(el)
    const props = reactive({ open: false, project: p, supId: 'S001' })
    createApp({ render: () => h(ProjSupplierPricingModal, props) }).mount(el)
    props.open = true
    await flush()

    const row = [...el.querySelectorAll<HTMLElement>('.pricing-row')]
      .find((x) => (x.textContent ?? '').includes('语音转写'))!
    const apInput = row.querySelector<HTMLInputElement>('input.inp')!
    await typeInto(apInput, '22')
    const saveBtn = el.querySelector<HTMLButtonElement>('button.btn.primary')!
    saveBtn.click()
    await flush()
    expect(el.textContent).toContain(PRICE_CHANGE_REASON_MSG)
    expect(p.parties[0]?.items[0]?.ap).toBe(20)

    const reasonInput = inputByLabel(el, '调价原因')
    await typeInto(reasonInput, '供应商调价')
    saveBtn.click()
    await flush()
    expect(p.parties[0]?.items[0]?.ap).toBe(22)
    el.remove()
    PROJECTS.splice(before)
  })

  it('ProjRangeEditModal: 区间备注回显且调价原因默认留空, 仅留旧备注被拦, 独立原因与备注分别提交', async () => {
    const item = {
      type: '语音转写', unit: '条', stage: '标', ap: 5, done: 0,
      ranges: [{ ap: 5, ar: null, from: '2026-01-01', to: '2099-12-31', note: '原备注' }],
    }
    const el = document.createElement('div')
    document.body.appendChild(el)
    let saved: unknown = null
    let savedReason: unknown = null
    const props = reactive({
      open: false, mode: 'edit' as const, idx: 0, supName: '成都云标', comboLabel: '语音转写 · 条 · 标', item,
    })
    createApp({
      render: () => h(ProjRangeEditModal, {
        ...props,
        onSaved: (rg: unknown, reason: unknown) => { saved = rg; savedReason = reason },
      }),
    }).mount(el)
    props.open = true
    await flush()
    const noteInput = inputByLabel(el, '区间备注')
    const reasonInput = inputByLabel(el, '调价原因')
    expect(noteInput.value).toBe('原备注')
    expect(reasonInput.value).toBe('')
    const okBtn = [...el.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('确定'))!
    okBtn.click()
    await flush()
    expect(saved).toBeNull()
    expect(savedReason).toBeNull()
    expect(el.textContent).toContain(PRICE_CHANGE_REASON_MSG)
    await typeInto(noteInput, '新区间备注')
    okBtn.click()
    await flush()
    expect(saved).toBeNull()
    await typeInto(reasonInput, '二次调价')
    okBtn.click()
    await flush()
    expect(saved).toMatchObject({ note: '新区间备注' })
    expect(savedReason).toBe('二次调价')
    el.remove()
  })
})
