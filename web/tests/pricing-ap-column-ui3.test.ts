// @vitest-environment jsdom
// 计价配置主表形状: 客户侧 (环节/类型/单位/队列/备注/承接价/预估量/人数, 每客户计价行只显示一次) 与
// 执行侧 (环节/类型/单位/队列/备注/执行价/完成量, 每条执行计价明细一行) 分列; 无三层数据老项目回退旧 pricing[];
// 「供应商价格」段照旧按 comboId 对齐组合行名 (V297 挂载键不改)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import ProjPricingTab from '@/components/ProjPricingTab.vue'
import type { PricingRow, ProjLine, ProjPricingRow, Project } from '@/data/projects'

const project = (over: Partial<Project> = {}): Project =>
  ({
    id: 'P1', name: '假项目', pricing: [], parties: [], lines: [], pricingRows: [], pricingLogs: [], ...over,
  }) as unknown as Project

let mounted: { app: VueApp, host: HTMLElement } | null = null

function mount(p: Project): HTMLElement {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(ProjPricingTab, { project: p })
  app.use(createPinia())
  app.mount(host)
  mounted = { app, host }
  return host
}

/** 主表第一条数据行的逐格文本 (列序 = rowCols) */
function cellsOf(p: Project): string[] {
  const host = mount(p)
  const tr = host.querySelector('.tbl tbody tr')
  return tr ? Array.from(tr.querySelectorAll('td')).map((td) => td.textContent?.trim() ?? '') : []
}

beforeEach(() => {
  mounted = null
})
afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
})

const flatRow = (over: Partial<ProjPricingRow> = {}): ProjPricingRow => ({
  customerStageId: '1', customerStageName: '标+检', type: '语音', unit: '条', queue: '加急', ar: 10, est: 100, people: 12,
  remark: '备注', stages: [{ stage: '标', ap: 6, doneManual: 30, done: 30 }, { stage: '检', ap: 4, doneManual: 20, done: 20 }],
  ...over,
})

describe('计价配置主表 = 执行价格条目表 (2026-12-17 口径统一)', () => {
  it('表列: 客户侧 8 列 (每客户计价行只出一次) + 执行侧 7 列 (每明细一行)', () => {
    expect(cellsOf(project({ pricingRows: [flatRow()] }))).toEqual([
      '标+检', '语音', '条', '加急', '备注', '10.00', '100', '12', '标', '语音', '条', '加急', '6.00', '30', '备注',
    ])
    const host = mount(project({ pricingRows: [flatRow()] }))
    const trs = [...host.querySelectorAll('.tbl tbody tr')]
    expect(trs.length).toBe(2)
    expect([...trs[1]!.querySelectorAll('td')].map((td) => td.textContent?.trim() ?? '')).toEqual([
      '', '', '', '', '', '', '', '', '检', '语音', '条', '加急', '4.00', '20', '备注',
    ])
    const heads = [...host.querySelectorAll('.tbl thead th')].map((th) => th.textContent?.trim() ?? '')
    expect(heads).toEqual([
      '客户环节', '客户类型', '客户单位', '客户队列', '客户备注', '承接价', '预估量', '人数',
      '执行环节', '执行类型', '执行单位', '执行队列', '执行价（AP）', '完成量', '执行备注',
    ])
  })

  it('4 位小数单价按 effectiveText 完整展示 (不截断两位)', () => {
    const cells = cellsOf(project({ pricingRows: [flatRow({ ar: 0.0055, stages: [{ stage: '标', ap: 0.0055, doneManual: 0, done: 0 }] })] }))
    expect(cells[5]).toBe('0.0055')
    expect(cells[12]).toBe('0.0055')
  })

  it('执行价留空显「价未定」, 空值显「—」; 客户侧字段只在客户计价行首条明细出现', () => {
    const cells = cellsOf(project({
      pricingRows: [flatRow({ ar: null, est: '', people: 0, queue: null, remark: null, stages: [{ stage: '标', ap: null, doneManual: 0, done: 0 }] })],
    }))
    expect(cells).toEqual(['标+检', '语音', '条', '—', '—', '价未定', '—', '0', '标', '语音', '条', '—', '价未定', '0', '—'])
  })

  it('同环节/同类型/同单位但备注不同 (单镜头 20 / 多镜头 24): 两条都显示不合并, 各自客户侧字段', () => {
    const host = mount(project({
      customerStageIds: ['1'], pricingRows: [
        flatRow({ remark: '单镜头', stages: [{ stage: '标注', ap: 20, doneManual: 0, done: 0 }] }),
        flatRow({ remark: '多镜头', stages: [{ stage: '标注', ap: 24, doneManual: 0, done: 0 }] }),
      ],
    }))
    const trs = [...host.querySelectorAll('.tbl tbody tr')]
    expect(trs.length).toBe(2)
    const c0 = [...trs[0]!.querySelectorAll('td')].map((td) => td.textContent?.trim() ?? '')
    const c1 = [...trs[1]!.querySelectorAll('td')].map((td) => td.textContent?.trim() ?? '')
    expect(c0).toEqual(['标+检', '语音', '条', '加急', '单镜头', '10.00', '100', '12', '标注', '语音', '条', '加急', '20.00', '0', '单镜头'])
    expect(c1).toEqual(['标+检', '语音', '条', '加急', '多镜头', '10.00', '100', '12', '标注', '语音', '条', '加急', '24.00', '0', '多镜头'])
  })

  it('排序: 客户环节块序 -> 执行环节序 -> 组合行原序', () => {
    const lines: ProjLine[] = [
      { id: 'L1', stage: '数据采集', templateId: '1', combos: [
        { id: 'C1', vals: { data_type: '语音', unit: '条' }, est: 1, ap: 2, remark: '单镜头' },
        { id: 'C2', vals: { data_type: '语音', unit: '条' }, est: 1, ap: 3, remark: '多镜头' },
      ] },
      { id: 'L2', stage: '标注', templateId: '1', combos: [{ id: 'C3', vals: { data_type: '语音', unit: '条' }, est: 1, ap: 4, remark: '单镜头' }] },
    ]
    const host = mount(project({ customerStageId: '1', customerStageIds: ['1'], customerStageNames: ['数据采集+标注'], lines }))
    const rows = [...host.querySelectorAll('.tbl tbody tr')].map((tr) => [...tr.querySelectorAll('td')].map((td) => td.textContent?.trim() ?? ''))
    expect(rows.map((r) => r[8])).toEqual(['数据采集', '数据采集', '标注'])
    expect(rows.map((r) => r[12])).toEqual(['2.00', '3.00', '4.00'])
    expect(rows.map((r) => r[14])).toEqual(['单镜头', '多镜头', '单镜头'])
  })

  it('无三层/无平铺数据老项目回退旧 pricing[] (一行一条); 两者皆空显空态', () => {
    const legacy: PricingRow[] = [{ type: '文本情感', unit: '条', stage: '标注', est: 40, ap: 5, ar: 8, done: 3, people: 2 }]
    const host = mount(project({ pricing: legacy }))
    const tr = host.querySelector('.tbl tbody tr')
    expect(tr?.textContent).toContain('文本情感')
    expect(tr?.textContent).toContain('5.00')
    expect(host.textContent).not.toContain('还没有计价行')
    mounted!.app.unmount()
    mounted!.host.remove()
    const empty = mount(project())
    expect(empty.textContent).toContain('还没有计价行')
  })

  it('只有三层 lines 的老行: 按维度组聚合平铺行, 每条执行价格一行', () => {
    const lines: ProjLine[] = [
      { id: 'L1', stage: '数据采集', templateId: '1', combos: [{ id: 'C1', vals: { data_type: '语音', unit: '条' }, est: 10, ap: 2, baseDone: 1, doneManual: 2, done: 3 }] },
      { id: 'L2', stage: '标注', templateId: '1', combos: [{ id: 'C2', vals: { data_type: '语音', unit: '条' }, est: 10, ap: 3, baseDone: 0, doneManual: 0, done: 0 }] },
    ]
    const host = mount(project({ customerStageId: '1', customerStageName: '数据采集+标注', lines }))
    const rows = [...host.querySelectorAll('.tbl tbody tr')]
    expect(rows.length).toBe(2)
    expect(rows[0]?.textContent).toContain('数据采集+标注')
    expect(rows[0]?.textContent).toContain('数据采集')
    expect(rows[0]?.textContent).toContain('2.00')
    expect(rows[1]?.textContent).toContain('标注')
    expect(rows[1]?.textContent).toContain('3.00')
  })
})

describe('供应商挂载行按 comboId 对齐组合行 (V297 挂载键不改)', () => {
  const line: ProjLine = {
    id: 'L1', stage: '标注', templateId: '1', templateName: '数据类型×单位',
    combos: [{ id: 'C1', vals: { data_type: '文本情感', unit: '条' }, est: 100, baseDone: 5, doneManual: 3, done: 8, remark: 'Q4 调价' }],
  }
  it('挂载行显 comboId 解析出的组合名 (非 legacy 三元组)', () => {
    const parties: Project['parties'] = [{
      sup: 'S001',
      items: [{ type: '旧类型', unit: '旧单位', stage: '旧环节', ap: 2.5, done: 8, comboId: 'C1' }],
    }]
    const host = mount(project({ lines: [line], parties }))
    expect(host.textContent).toContain('标注 · 文本情感 · 条')
    expect(host.textContent).not.toContain('旧类型 · 旧单位 · 旧环节')
  })

  it('区间弹窗的条目名也吃 comboId 解析值 (comboLabel prop, 不再是 legacy 拼串)', async () => {
    const parties: Project['parties'] = [{
      sup: 'S001',
      items: [{ type: '旧类型', unit: '旧单位', stage: '旧环节', ap: 2.5, done: 0, comboId: 'C1' }],
    }]
    const host = mount(project({ lines: [line], parties }))
    const add = [...host.querySelectorAll('button')].find((b) => b.textContent?.includes('新增区间'))
    expect(add, '新增区间钮不在场 (按钮闸)').toBeTruthy()
    add!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(host.textContent).toContain('标注 · 文本情感 · 条')
    expect(host.textContent).toContain('新增价格区间')
  })
})
