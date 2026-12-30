// @vitest-environment jsdom
// 任务计划-供应商计价明细重排-2026-12-17 §3.1 例子表:
// 两弹窗明细区改「项目执行价格条目勾选表」(行源 = biz/pricing pricingItemsOf, 按客户环节分组),
// 新增: 勾选 comboId + ap / 留空 null / 未勾拒 / 无组合空态 / 已选徽标 / 双备注;
// 维护: 回填 / 已完成量 / 取消勾选不提交 / legacy 三键提交。
import { createApp, h, nextTick, reactive } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjAddSupplierModal from '@/components/ProjAddSupplierModal.vue'
import ProjSupplierPricingModal from '@/components/ProjSupplierPricingModal.vue'
import { PROJECTS, addParty, createProject, type ProjComboInput, type Project } from '@/data/projects'
import { SUPPLIERS } from '@/data/suppliers'
import { toasts } from '@/stores/toast'

const WEB = process.cwd() // jsdom 环境 import.meta.url 非 file 协议, 照 drawer-migrate-k5 用 cwd
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8').replace(/\r\n/g, '\n')

const SUP = SUPPLIERS.find((s) => s.id === 'S004')!
const SUP_NAME = SUP.name

/** 建一个带组合行树的测试项目 (默认 combo-1-1 文本情感/条, combo-1-2 语音转写/小时) */
async function makeProject(combos: ProjComboInput[] = [
  { vals: { data_type: '文本情感', unit: '条' }, est: 100, doneManual: 0 },
  { vals: { data_type: '语音转写', unit: '小时' }, est: 20, doneManual: 0 },
]): Promise<Project> {
  return createProject({
    name: '供应商组合行测试项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-15', deadline: '',
    accuracy: '', insiders: 0, members: [], tags: [], stages: ['标注'],
    customerStage: '2', customerStageName: '标注+质检', ar: 10,
    lines: [{ stage: '标注', templateId: '1', combos }],
  })
}

const flush = async (): Promise<void> => {
  for (let i = 0; i < 4; i++) { await nextTick(); await Promise.resolve() }
}

async function mountPricingModal(project: Project, supId: string): Promise<HTMLDivElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const props = reactive({ open: false, project, supId })
  createApp({ render: () => h(ProjSupplierPricingModal, props) }).mount(el)
  props.open = true
  await flush()
  return el
}

async function mountAddModal(project: Project): Promise<HTMLDivElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const props = reactive({ open: false, project })
  createApp({ render: () => h(ProjAddSupplierModal, props) }).mount(el)
  props.open = true
  await flush()
  return el
}

const rowEls = (el: HTMLElement): HTMLElement[] => [...el.querySelectorAll<HTMLElement>('.pricing-row')]
const rowByText = (el: HTMLElement, text: string): HTMLElement => {
  const r = rowEls(el).find((x) => (x.textContent ?? '').includes(text))
  if (!r) throw new Error(`没有找到行: ${text}`)
  return r
}
const rowCheckbox = (row: HTMLElement): HTMLInputElement => row.querySelector<HTMLInputElement>('input[type=checkbox]')!
const rowApInput = (row: HTMLElement): HTMLInputElement => row.querySelector<HTMLInputElement>('input.inp')!
const setAp = (row: HTMLElement, v: string): void => {
  const inp = rowApInput(row)
  inp.value = v
  inp.dispatchEvent(new Event('input'))
}
const checkRow = async (el: HTMLElement, text: string): Promise<HTMLElement> => {
  const r = rowByText(el, text)
  rowCheckbox(r).click()
  await flush()
  return rowByText(el, text)
}
/** 候选清单里按供应商名勾选 (候选 checkbox 在 label 内) */
const toggleSupplier = async (el: HTMLElement, name: string): Promise<void> => {
  const lab = [...el.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes(name))
  if (!lab) throw new Error(`候选里没有 ${name}`)
  lab.querySelector<HTMLInputElement>('input[type=checkbox]')!.click()
  await flush()
}
const setReason = (el: HTMLElement, value: string): void => {
  const lab = [...el.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes('调价原因'))
  const inp = lab?.parentElement?.querySelector<HTMLInputElement>('input')
  if (!inp) throw new Error('调价原因输入框不在场')
  inp.value = value
  inp.dispatchEvent(new Event('input'))
}
const clickPrimary = async (el: HTMLElement): Promise<void> => {
  el.querySelector<HTMLButtonElement>('button.btn.primary')!.click()
  await flush()
}

describe('源码钉: 两弹窗明细区 = pricingItemsOf 勾选表', () => {
  const pricing = read('src/components/ProjSupplierPricingModal.vue')
  const addSup = read('src/components/ProjAddSupplierModal.vue')
  const data = read('src/data/projects.ts')

  /** 按 Drawer lg 1120px − px-8 双侧 = 1056px 内容宽核算 1fr 备注列宽 (表头/行模板同形, gap-2 = 8px) */
  function remarkWidthOf(src: string): number {
    const templates = [...src.matchAll(/grid-cols-\[([^\]]+)\]/g)].map((m) => m[1]!)
    expect(templates.length).toBe(2)
    expect(new Set(templates).size).toBe(1)
    expect(src).toContain('gap-2')
    const cols = templates[0]!.split('_')
    expect(cols.filter((c) => c === '1fr')).toHaveLength(1)
    const fixed = cols.filter((c) => c !== '1fr').reduce((n, c) => n + Number(c.replace('px', '')), 0)
    return 1120 - 32 * 2 - fixed - (cols.length - 1) * 8
  }

  it('列宽模板核算: 两弹窗抽屉走 lg (1056px 内容宽), 队列列 160px, 备注列 ≥150px', () => {
    expect(addSup).toContain('size="lg"')
    expect(pricing).toContain('size="lg"')
    expect(addSup).toContain('grid-cols-[28px_80px_80px_40px_160px_1fr_92px_112px]')
    expect(pricing).toContain('grid-cols-[28px_80px_80px_40px_160px_1fr_92px_112px_76px]')
    expect(remarkWidthOf(addSup)).toBeGreaterThanOrEqual(150)
    expect(remarkWidthOf(pricing)).toBeGreaterThanOrEqual(150)
  })

  it('长文本三列 (执行环节/数据类型/队列) 折行显示完整 + :title 兜底; 备注列仍单行截断 + :title', () => {
    for (const src of [addSup, pricing]) {
      // 三列不再 truncate, 改 min-w-0 break-words 格内折行 (三处)
      expect((src.match(/min-w-0 break-words text-\[13px\] text-ink/g) ?? []).length).toBe(3)
      for (const key of ['stage', 'type', 'queue']) {
        expect(src).not.toContain(`truncate text-[13px] text-ink">{{ x.row.${key} || '—' }}</span>`)
        expect(src).toContain(`:title="x.row.${key} || undefined"`)
      }
      // 备注列保持现状: 单行截断 + 原生悬停 (只此一处 truncate)
      expect((src.match(/min-w-0 truncate text-\[13px\] text-ink/g) ?? []).length).toBe(1)
      expect(src).toContain(':title="x.row.remark || undefined"')
    }
  })

  it('列头每个供应商块/维护弹窗只出一份 (移出客户环节分组循环)', () => {
    expect((addSup.match(/<span>勾选<\/span>/g) ?? []).length).toBe(1)
    expect(addSup.indexOf('<span>勾选</span>')).toBeLessThan(addSup.indexOf('v-for="g in b.groups"'))
    expect((pricing.match(/<span>勾选<\/span>/g) ?? []).length).toBe(1)
    expect(pricing.indexOf('<span>勾选</span>')).toBeLessThan(pricing.indexOf('v-for="g in blocks"'))
  })

  it('维护弹窗顶部黄底警示只留区间抹平一句', () => {
    expect(pricing).toContain('<span>已有价格区间的条目，在这里改一次就把整条调价历史抹平成一个数了。</span>')
    expect(pricing).not.toContain('执行价留空 = 价未定')
    expect(pricing).not.toContain('0 会被结算')
  })

  it('行源 = pricingItemsOf + 模板因子序; 去 OaSelect 下拉与长标签', () => {
    for (const src of [pricing, addSup]) {
      expect(src).toContain('pricingItemsOf(')
      expect(src).toContain('PRICING_CONFIG.templates.find')
      expect(src).not.toContain('OaSelect')
      expect(src).not.toContain('comboOptionLabel')
      expect(src).not.toContain('加一条明细')
      expect(src).toContain("placeholder=\"留空=价未定\"")
    }
  })

  it('新增弹窗: 已选徽标 / 空态 / 头部提示整段删 / 无已完成量列', () => {
    expect(addSup).toContain('已选 {{ b.picked }} 条')
    expect(addSup).toContain('没有可勾选的执行价格条目')
    expect(addSup).toContain("rowOf(r, drafts[r.key]?.ap ?? '')")
    expect(addSup).not.toContain('执行价留空 = 价未定')
    expect(addSup).not.toContain('已完成量')
  })

  it('维护弹窗: 已完成量列 / 历史条目分组 / legacy 三键 / 黄底区间警示', () => {
    expect(pricing).toContain('已完成量')
    expect(pricing).toContain('历史条目')
    expect(pricing).toContain('comboOf(')
    expect(pricing).toContain('bg-warn-soft')
    expect(pricing).toContain(':disabled="!x.draft.checked"')
    expect(pricing).toContain('{{ x.draft.checked ? x.row.done : \'—\' }}')
  })

  it('数据层: SupItemInput 契约不动 (comboId + 三键 + ap)', () => {
    expect(data).toContain('export interface SupItemInput {\n  comboId?: string')
    expect(data).toContain("apiRow('新增供应商', '/project/party-add', { id, sup, items: rows.map(supItemFields) })")
    expect(data).toContain("apiRow('维护计价明细', '/project/pricing-save', {")
    expect(data).toContain('items: rows.map(supItemFields)')
    expect(data).toContain('reason: reason.trim()')
    expect(data).toContain("const supItemFields = (r: SupItemInput): Pick<ProjItem, 'comboId' | 'type' | 'unit' | 'stage' | 'ap'> =>")
  })
})

describe('ProjAddSupplierModal: §3.1 新增例子表', () => {
  beforeEach(() => { document.body.innerHTML = ''; toasts.splice(0) })

  it('#1/#4 勾 1 条填 18.5 → comboId + 三键 + ap 18.5; 勾 2 条按表格行序提交 + 已选徽标', async () => {
    const before = PROJECTS.length
    const row = await makeProject([
      { vals: { data_type: '默认', unit: '条' }, est: 100, doneManual: 0, queue: '队列一', remark: '单镜头', ap: 20 },
      { vals: { data_type: '语音转写', unit: '小时' }, est: 20, doneManual: 0 },
    ])
    const cids = row.lines![0]!.combos.map((c) => c.id!)
    const el = await mountAddModal(row)
    await toggleSupplier(el, SUP_NAME)
    expect(el.textContent).toContain('已选 0 条')

    await checkRow(el, '单镜头')
    setAp(rowEls(el)[0]!, '18.5')
    await flush()
    expect(el.textContent).toContain('已选 1 条')
    await clickPrimary(el)
    const first = row.parties[0]?.items ?? []
    expect(first).toHaveLength(1)
    expect(first[0]).toMatchObject({ comboId: cids[0], type: '默认', unit: '条', stage: '标注', ap: 18.5 })

    // #4: 先勾第二行再勾第一行 → 提交顺序仍 = 表格行序
    row.parties.splice(0)
    const el2 = await mountAddModal(row)
    await toggleSupplier(el2, SUP_NAME)
    await checkRow(el2, '语音转写')
    setAp(rowEls(el2)[1]!, '9')
    await flush()
    await checkRow(el2, '单镜头')
    setAp(rowEls(el2)[0]!, '18.5')
    await flush()
    expect(el2.textContent).toContain('已选 2 条')
    await clickPrimary(el2)
    const second = row.parties[0]?.items ?? []
    expect(second.map((i) => i.comboId)).toEqual([cids[0], cids[1]])
    expect(second[0]).toMatchObject({ comboId: cids[0], ap: 18.5 })
    expect(second[1]).toMatchObject({ comboId: cids[1], type: '语音转写', unit: '小时', stage: '标注', ap: 9 })
    PROJECTS.splice(before)
  })

  it('#2 本次执行价留空 → 提交 ap: null', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const cid = row.lines![0]!.combos[0]!.id!
    const el = await mountAddModal(row)
    await toggleSupplier(el, SUP_NAME)
    await checkRow(el, '文本情感')
    await clickPrimary(el)
    const items = row.parties[0]?.items ?? []
    expect(items).toHaveLength(1)
    expect(items[0]).toMatchObject({ comboId: cid, type: '文本情感', unit: '条', stage: '标注', ap: null })
    PROJECTS.splice(before)
  })

  it('#3 同类型/单位仅备注不同 (单镜头 20 / 多镜头 24): 两行各显备注, 各勾各填各自提交', async () => {
    const before = PROJECTS.length
    const row = await makeProject([
      { vals: { data_type: '默认', unit: '条' }, est: 100, doneManual: 0, remark: '单镜头', ap: 20 },
      { vals: { data_type: '默认', unit: '条' }, est: 100, doneManual: 0, remark: '多镜头', ap: 24 },
    ])
    const cids = row.lines![0]!.combos.map((c) => c.id!)
    const el = await mountAddModal(row)
    await toggleSupplier(el, SUP_NAME)
    // 表格两行各显自己备注 + 执行价两位小数
    const rA = rowByText(el, '单镜头')
    const rB = rowByText(el, '多镜头')
    expect(rA.textContent).toContain('20.00')
    expect(rB.textContent).toContain('24.00')
    await checkRow(el, '单镜头')
    await checkRow(el, '多镜头')
    setAp(rowByText(el, '单镜头'), '18')
    setAp(rowByText(el, '多镜头'), '22')
    await flush()
    await clickPrimary(el)
    const items = row.parties[0]?.items ?? []
    expect(items).toHaveLength(2)
    expect(items.find((i) => i.comboId === cids[0])).toMatchObject({ comboId: cids[0], type: '默认', unit: '条', stage: '标注', ap: 18 })
    expect(items.find((i) => i.comboId === cids[1])).toMatchObject({ comboId: cids[1], type: '默认', unit: '条', stage: '标注', ap: 22 })
    PROJECTS.splice(before)
  })

  it('#5 勾了供应商但 0 条组合 → 不调 addParty, 报「至少填一条计价明细」+ toast err', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const el = await mountAddModal(row)
    await toggleSupplier(el, SUP_NAME)
    await clickPrimary(el)
    expect(row.parties).toHaveLength(0)
    expect(el.textContent).toContain(`${SUP_NAME} 至少填一条计价明细（没有组合挂不进项目）`)
    expect(toasts.some((t) => t.kind === 'err' && t.msg.includes('至少填一条计价明细'))).toBe(true)
    PROJECTS.splice(before)
  })

  it('#6 一个供应商都没勾 → 不调 addParty, 报「请选择供应商」+ toast err', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const el = await mountAddModal(row)
    await clickPrimary(el)
    expect(row.parties).toHaveLength(0)
    expect(el.textContent).toContain('请选择供应商')
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '请选择供应商')).toBe(true)
    PROJECTS.splice(before)
  })

  it('#7 项目无组合行 → 明细区出空态, 无行可勾', async () => {
    const before = PROJECTS.length
    const row = await createProject({
      name: '无组合项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-17', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: ['标注'],
      customerStage: '2', customerStageName: '标注+质检', ar: 10,
    })
    const el = await mountAddModal(row)
    await toggleSupplier(el, SUP_NAME)
    expect(el.textContent).toContain('没有可勾选的执行价格条目')
    expect(rowEls(el)).toHaveLength(0)
    PROJECTS.splice(before)
  })

  it('#8 取消勾选供应商 → 整块 (含已勾组合与已填价) 一起丢', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const el = await mountAddModal(row)
    await toggleSupplier(el, SUP_NAME)
    await checkRow(el, '文本情感')
    setAp(rowByText(el, '文本情感'), '18')
    await flush()
    expect(el.textContent).toContain('已选 1 条')
    await toggleSupplier(el, SUP_NAME)
    expect(el.querySelectorAll('.supplier-block')).toHaveLength(0)
    await toggleSupplier(el, SUP_NAME)
    // 重新勾上: 草稿重置 (0 条, 输入为空)
    expect(el.textContent).toContain('已选 0 条')
    expect(rowApInput(rowByText(el, '文本情感')).value).toBe('')
    PROJECTS.splice(before)
  })

  it('#9 空队列/空备注显「—」, 项目执行价 null 显价未定、数值显两位小数', async () => {
    const before = PROJECTS.length
    const row = await makeProject([
      { vals: { data_type: '文本情感', unit: '条' }, est: 100, doneManual: 0, queue: '', remark: '', ap: 20 },
      { vals: { data_type: '语音转写', unit: '小时' }, est: 20, doneManual: 0, ap: null },
    ])
    const el = await mountAddModal(row)
    await toggleSupplier(el, SUP_NAME)
    const r1 = rowByText(el, '文本情感')
    expect(r1.textContent).toContain('20.00')
    const r2 = rowByText(el, '语音转写')
    expect(r2.textContent).toContain('价未定')
    // 队列/备注列空 → 「—」 (行文本里出现 ≥2 个 —)
    expect((r1.textContent ?? '').match(/—/g)?.length ?? 0).toBeGreaterThanOrEqual(2)
    PROJECTS.splice(before)
  })
})

describe('ProjSupplierPricingModal: §3.1 维护例子表', () => {
  beforeEach(() => { document.body.innerHTML = ''; toasts.splice(0) })

  it('#10/#15 已挂载组合预勾选回填 20.00 + 已完成量; 未挂载行不勾/输入框置灰/「—」; 组合行不重复', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const cids = row.lines![0]!.combos.map((c) => c.id!)
    await addParty(row.id, 'S001', '成都云标', [
      { comboId: cids[0], type: '文本情感', unit: '条', stage: '标注', ap: 20 },
    ])
    row.parties[0]!.items[0]!.done = 76420
    const el = await mountPricingModal(row, 'S001')
    expect(rowEls(el).filter((r) => (r.textContent ?? '').includes('文本情感'))).toHaveLength(1)
    const mounted = rowByText(el, '文本情感')
    expect(rowCheckbox(mounted).checked).toBe(true)
    expect(rowApInput(mounted).value).toBe('20')
    expect(rowApInput(mounted).disabled).toBe(false)
    expect(mounted.textContent).toContain('76420')

    const unmounted = rowByText(el, '语音转写')
    expect(rowCheckbox(unmounted).checked).toBe(false)
    expect(rowApInput(unmounted).disabled).toBe(true)
    expect(unmounted.textContent).toContain('—')
    expect(unmounted.textContent).not.toContain('76420')
    PROJECTS.splice(before)
  })

  it('#11 取消勾选已挂载组合并保存 → 提交体不含该 comboId', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const cids = row.lines![0]!.combos.map((c) => c.id!)
    await addParty(row.id, 'S001', '成都云标', [
      { comboId: cids[0], type: '文本情感', unit: '条', stage: '标注', ap: 20 },
    ])
    const el = await mountPricingModal(row, 'S001')
    // 另勾一条未挂载组合保证提交非空, 再取消已挂载组合
    await checkRow(el, '语音转写')
    setAp(rowByText(el, '语音转写'), '5')
    await flush()
    setReason(el, '供应商调价')
    rowCheckbox(rowByText(el, '文本情感')).click()
    await flush()
    await clickPrimary(el)
    const items = row.parties[0]?.items ?? []
    expect(items.some((i) => i.comboId === cids[0])).toBe(false)
    expect(items.find((i) => i.comboId === cids[1])).toMatchObject({ comboId: cids[1], ap: 5 })
    PROJECTS.splice(before)
  })

  it('#12 新勾一条未挂载组合并填 3 → 提交体新增该条, 已完成量显 0', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const cids = row.lines![0]!.combos.map((c) => c.id!)
    await addParty(row.id, 'S001', '成都云标', [
      { comboId: cids[0], type: '文本情感', unit: '条', stage: '标注', ap: 20 },
    ])
    const el = await mountPricingModal(row, 'S001')
    const unmounted = rowByText(el, '语音转写')
    expect(rowApInput(unmounted).disabled).toBe(true)
    await checkRow(el, '语音转写')
    const checked = rowByText(el, '语音转写')
    expect(rowApInput(checked).disabled).toBe(false)
    expect(checked.textContent).toContain('0')
    setAp(checked, '3')
    setReason(el, '新增条目调价')
    await flush()
    await clickPrimary(el)
    const items = row.parties[0]?.items ?? []
    expect(items).toHaveLength(2)
    expect(items.find((i) => i.comboId === cids[1])).toMatchObject({ comboId: cids[1], type: '语音转写', unit: '小时', stage: '标注', ap: 3 })
    PROJECTS.splice(before)
  })

  it('#13 缺 comboId 旧挂载行 → 表尾「历史条目」预勾选、可改价、已完成量 3200、提交无 comboId', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    await addParty(row.id, 'S001', '成都云标', [
      { type: '内容审核', unit: '条', stage: '标注', ap: 1 },
    ])
    row.parties[0]!.items[0]!.done = 3200
    const el = await mountPricingModal(row, 'S001')
    expect(el.textContent).toContain('历史条目')
    // 组合分组 + 历史条目分组共两组, 列头仍只出一份
    expect([...el.querySelectorAll('span')].filter((s) => s.textContent === '勾选')).toHaveLength(1)
    const legacy = rowByText(el, '内容审核')
    expect(rowCheckbox(legacy).checked).toBe(true)
    expect(rowApInput(legacy).value).toBe('1')
    expect(legacy.textContent).toContain('3200')
    setAp(legacy, '2')
    setReason(el, '供应商调价')
    await flush()
    await clickPrimary(el)
    const items = row.parties[0]?.items ?? []
    expect(items).toHaveLength(1)
    expect(items[0]).toMatchObject({ type: '内容审核', unit: '条', stage: '标注', ap: 2 })
    expect(items[0]?.comboId).toBeUndefined()
    PROJECTS.splice(before)
  })

  it('#14 取消勾选「历史条目」旧行并保存 → 该 legacy 条目不再提交', async () => {
    const before = PROJECTS.length
    const row = await makeProject()
    const cid = row.lines![0]!.combos[0]!.id!
    await addParty(row.id, 'S001', '成都云标', [
      { comboId: cid, type: '文本情感', unit: '条', stage: '标注', ap: 20 },
      { type: '内容审核', unit: '条', stage: '标注', ap: 1 },
    ])
    const el = await mountPricingModal(row, 'S001')
    setReason(el, '取消旧条目')
    rowCheckbox(rowByText(el, '内容审核')).click()
    await flush()
    await clickPrimary(el)
    const items = row.parties[0]?.items ?? []
    expect(items.some((i) => i.type === '内容审核')).toBe(false)
    expect(items).toHaveLength(1)
    expect(items[0]).toMatchObject({ comboId: cid, ap: 20 })
    PROJECTS.splice(before)
  })

  it('#16 没有任何组合行也无旧条目 → 空态提示, 保存提交空数组 (数据层拒绝)', async () => {
    const before = PROJECTS.length
    const row = await createProject({
      name: '无组合维护项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-17', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: ['标注'],
      customerStage: '2', customerStageName: '标注+质检', ar: 10,
    })
    await addParty(row.id, 'S001', '成都云标', [
      { type: '内容审核', unit: '条', stage: '标注', ap: 1 },
    ])
    // 清掉旧条目, 构造「无组合行也无旧条目」
    row.parties[0]!.items.splice(0)
    const el = await mountPricingModal(row, 'S001')
    expect(el.textContent).toContain('没有可勾选的执行价格条目')
    expect(rowEls(el)).toHaveLength(0)
    await clickPrimary(el)
    // save() 仍把空数组交给 saveSupplierPricing (现版允许清空到数据层拒因)
    expect(el.textContent).toContain('至少保留一条计价明细')
    expect(toasts.some((t) => t.kind === 'err' && t.msg.includes('至少保留一条计价明细'))).toBe(true)
    PROJECTS.splice(before)
  })
  it('#17 4 位小数单价: 已挂载值原样去尾零回显 (0.0055 不截断为两位) 且保存原样保留', async () => {
    const before = PROJECTS.length
    const row = await makeProject([
      { vals: { data_type: '文本情感', unit: '条' }, est: 100, doneManual: 0, ap: 0.0055 },
      { vals: { data_type: '语音转写', unit: '小时' }, est: 20, doneManual: 0, ap: 0.5 },
    ])
    const cid = row.lines![0]!.combos[0]!.id!
    await addParty(row.id, 'S001', '成都云标', [
      { comboId: cid, type: '文本情感', unit: '条', stage: '标注', ap: 0.0055 },
    ])
    const el = await mountPricingModal(row, 'S001')
    const mounted = rowByText(el, '文本情感')
    expect(rowApInput(mounted).value).toBe('0.0055')
    expect(mounted.textContent).toContain('0.0055')
    // 只读项目价 0.5 按 effectiveText 补足两位, 不截断 4 位
    expect(rowByText(el, '语音转写').textContent).toContain('0.50')
    setAp(mounted, '0.0045')
    setReason(el, '供应商调价')
    await flush()
    await clickPrimary(el)
    expect(row.parties[0]?.items[0]?.ap).toBe(0.0045)
    PROJECTS.splice(before)
  })

})
