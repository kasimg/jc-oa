// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive } from 'vue'

// 行为钉显式降 mock 轨 (drawer-migrate-k7 同款): 字典/通讯录种子只在 mock 轨落位
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

// B5 计价抽屉两修 (定案 6/7) + 计价配置回旧版平铺表单 (2026-12-16):
// ① 客户栏只读 —— 值从项目自身带出, 不吃 CUSTOMERS 目录 (PM 被整键拒→候选空→空白); 保存载荷恒=项目原客户
// ② 计价区 = 旧版平铺: 顶部客户环节多选 → 每块自动空行 → 块内多条计价行 (队列/AR/预估量/人数/备注) +
//    按本块客户环节的执行环节拆执行价/手填完成量; 自定义维度项目警示并禁保存; 锁定行只读/禁删。
// 口径锚点: docs/任务计划-计价配置回旧版-2026-12-16.md §3.1
const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project } from '@/data/projects'

const STAGE_SEED = JSON.parse(JSON.stringify(PRICING_CONFIG.customerStages)) as typeof PRICING_CONFIG.customerStages

/** 确定性客户环节字典: 标+检 (标/检) / 复检 (复检) / 共享检 (检/验收, 与 标+检 重叠) */
function stubCustomerStages(): void {
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '标+检', stages: ['标', '检'], sortNo: 0 },
    { id: '2', name: '复检', stages: ['复检'], sortNo: 1 },
    { id: '3', name: '共享检', stages: ['检', '验收'], sortNo: 2 })
}

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  stubCustomerStages()
})
afterEach(() => {
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length, ...STAGE_SEED.map((r) => ({ ...r, stages: [...r.stages] })))
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

/** 最小项目行: 客户 id 刻意不在 CUSTOMERS 种子里 = PM 场景 (CUSTOMERS 候选空) */
function fixture(over: Partial<Project> = {}): Project {
  return {
    id: 'project-20261019-90', name: 'B5 测试项目', pm: '沈枭雄', state: '执行中',
    customer: 'CX-B5', customerName: 'B5 专属客户全称',
    started: '2026-01-01', deadline: '', accuracy: '', createdAt: '2026-01-01',
    parties: [], pricing: [], stages: [], tags: [], insiders: 0, logs: [], ...over,
  }
}

/** 基础必填齐的行: 让保存走到客户环节/计价判定, 不被基础闸先拦 */
const ready = (over: Partial<Project> = {}): Project => fixture({ pms: ['沈枭雄'], bizOwners: ['林川'], ...over })

/** 照真实开抽屉序列挂载: 父壳渲染函数吃 reactive 态, 先有抽屉(open=false)再置值 */
async function mountDrawer(project: Project): Promise<{ app: ReturnType<typeof createApp>, el: HTMLElement }> {
  const { default: ProjEditDrawer } = await import('@/components/ProjEditDrawer.vue')
  const state = reactive<{ open: boolean, project: Project | null }>({ open: false, project: null })
  const app = createApp({
    setup() {
      return () => h(ProjEditDrawer as never, { open: state.open, project: state.project })
    },
  })
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  state.project = project
  state.open = true
  await settle()
  return { app, el }
}

async function settle(): Promise<void> {
  for (let i = 0; i < 5; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

function btn(el: ParentNode, text: string): HTMLButtonElement | undefined {
  return [...el.querySelectorAll('button')].find((b) => b.textContent?.includes(text))
}

/** label 词面 → 所在字段块 (label 的祖父块) */
function fieldBlock(root: ParentNode, labelText: string): HTMLElement {
  const label = [...root.querySelectorAll('label')].find((l) => (l.textContent ?? '').trim().startsWith(labelText))
  if (!label?.parentElement?.parentElement) throw new Error(`label「${labelText}」不在场`)
  return label.parentElement.parentElement
}

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

/** MultiSelect 壳里打字并点选候选 */
async function pickMulti(root: ParentNode, labelText: string, optionText: string): Promise<void> {
  const ppk = fieldBlock(root, labelText).querySelector<HTMLElement>('.ppk')
  if (!ppk) throw new Error(`字段「${labelText}」的 MultiSelect 不在场`)
  ppk.click()
  await settle()
  const inp = ppk.querySelector<HTMLInputElement>('.ppk-inp')
  if (!inp) throw new Error('多选输入框不在场')
  inp.value = optionText
  inp.dispatchEvent(new Event('input'))
  await settle()
  const pop = popOf(ppk) ?? ppk
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').includes(optionText))
  if (!opt) throw new Error(`候选项「${optionText}」不在场`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await settle()
}

/** 多选壳里点掉一个已选 chip */
async function dropMulti(root: ParentNode, labelText: string, optionText: string): Promise<void> {
  const ppk = fieldBlock(root, labelText).querySelector<HTMLElement>('.ppk')
  if (!ppk) throw new Error(`字段「${labelText}」的 MultiSelect 不在场`)
  const chip = [...ppk.querySelectorAll<HTMLElement>('.ppk-chip')].find((c) => (c.textContent ?? '').includes(optionText))
  if (!chip) throw new Error(`已选 chip「${optionText}」不在场`)
  const x = chip.querySelector<HTMLButtonElement>('button.x-tag')
  if (!x) throw new Error(`chip「${optionText}」的 × 不在场`)
  x.click()
  await settle()
}

/** 选中客户计价行 (上表行, 排除表头) */
function rowEls(root: ParentNode): HTMLElement[] {
  return [...root.querySelectorAll<HTMLElement>('[data-testid="proj-pricing-table"] > div > div:not(:first-child)')]
}

/** 选中执行计价明细行 (下表行, 排除表头和空状态行) */
function execRowEls(root: ParentNode): HTMLElement[] {
  return [...root.querySelectorAll<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')]
    .filter((d) => !d.textContent?.includes('暂无执行计价明细'))
}

/** 块 (客户环节 N · 名称) 容器 */
function blockEl(root: ParentNode, index: number): HTMLElement {
  const title = [...root.querySelectorAll<HTMLElement>('span')].find((s) => (s.textContent ?? '').trim().startsWith(`客户环节 ${index} ·`))
  const block = title?.closest<HTMLElement>('.rounded-\\[10px\\].border.border-line-2')
  if (!block) throw new Error(`客户环节块 ${index} 不在场`)
  return block
}

/** label 所在字段 div 的 input */
function inputOf(root: ParentNode, labelText: string): HTMLInputElement {
  const label = [...root.querySelectorAll('label')].find((l) => (l.textContent ?? '').trim().startsWith(labelText))
  const inp = label?.parentElement?.querySelector<HTMLInputElement>('input')
  if (!inp) throw new Error(`字段「${labelText}」的输入框不在场`)
  return inp
}

/** 文本输入 (v-model) */
async function typeInto(inp: HTMLInputElement, value: string): Promise<void> {
  inp.value = value
  inp.dispatchEvent(new Event('input'))
  await settle()
}

/** OaSelect 壳里选第一个非空候选 */
async function pickOaFirst(box: HTMLElement): Promise<void> {
  const inp = box.querySelector<HTMLInputElement>('.oas-inp')
  if (inp) inp.dispatchEvent(new FocusEvent('focus'))
  else box.click()
  await settle()
  const pop = popOf(box) ?? box
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').trim() !== '')
  if (!opt) throw new Error('OaSelect 无非空候选')
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await settle()
}

describe('客户选择与缺目录兜底 (ticket 05)', () => {
  it('客户不在 CUSTOMERS 种子也照常显示原值 (值从项目行兜底, 不清空原数据)', async () => {
    const { app, el } = await mountDrawer(fixture())
    expect(el.textContent).toContain('B5 专属客户全称')
    app.unmount()
    el.remove()
  })

  it('源码钉: 客服从客户目录出候选并在缺目录时兜底原值; 切客户清旧对接人并裁剪商务负责人', () => {
    const src = read('src/components/ProjEditDrawer.vue')
    expect(src).toContain(':options="customerOptions"')
    expect(src).toContain(':disabled="customerDisabled"')
    expect(src).toContain('custOptionText(c)')
    expect(src).toContain('p.customerName || custShortText(p.customerShort, p.customer)')
    expect(src).toContain('form.customerContacts = []')
    expect(src).toContain('bizOwnersForCustomer(form.bizOwners, cur ? cur.bizOwners ?? [] : null)')
    expect(src).toContain('customer: p.customer,')
    expect(src).toContain('customer: form.customer,')
    expect(src).toContain("import { CUSTOMERS } from '@/data/customers'")
  })
})

describe('所属客户锁定展示 (ADR 0014 / ticket 02)', () => {
  it('已锁定项目展示锁定原因与新建指引; 缺客户目录仍展示原客户与人员/对接人', async () => {
    const p = ready({
      customer: 'CX-B5', customerName: 'B5 专属客户全称', customerShort: 'B5专属',
      customerContacts: [{ id: 'c1', name: '原对接人' }],
      customerLocked: true,
      customerLockReasons: ['已填报项目日报', '项目手填完成量曾大于零'],
      customerChangeGuide: '如需为新客户开展业务，请新建项目；原项目继续保留历史工作与单据。',
      pms: ['沈枭雄'], bizOwners: ['林川'],
    })
    const { app, el } = await mountDrawer(p)
    expect(el.textContent).toContain('所属客户已锁定')
    expect(el.textContent).toContain('已填报项目日报')
    expect(el.textContent).toContain('项目手填完成量曾大于零')
    expect(el.textContent).toContain('新建项目')
    expect(el.textContent).toContain('B5 专属客户全称')
    expect(el.textContent).toContain('沈枭雄')
    expect(el.textContent).toContain('林川')
    expect(el.textContent).toContain('原对接人')
    app.unmount()
    el.remove()
  })
})

describe('回旧版平铺计价 UI: 客户环节多选分块 + 自动空行', () => {
  it('未选客户环节: 无计价块, 保存被客户环节必选闸拦下 (PRJ-0040 同文案)', async () => {
    const { app, el } = await mountDrawer(ready())
    expect(el.innerHTML).not.toContain('计价行 1')
    expect(el.textContent).toContain('尚未选择客户环节')
    btn(el, '保存')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(el.textContent).toContain('请先选择客户环节')
    app.unmount()
    el.remove()
  })

  it('选两个客户环节按勾选顺序分块, 每块初始默认零条执行明细; 快捷拆分区按行展示预设', async () => {
    const { app, el } = await mountDrawer(ready())
    await pickMulti(el, '客户环节', '标+检')
    await pickMulti(el, '客户环节', '复检')
    expect(el.textContent).toContain('客户环节 1 · 标+检')
    expect(el.textContent).toContain('客户环节 2 · 复检')
    expect(rowEls(el).length).toBe(2)
    expect(execRowEls(el).length).toBe(0)
    expect(el.textContent).toContain('暂无执行计价明细')
    const quick = el.querySelector<HTMLElement>('[data-testid="quick-split-section"]')!
    expect(quick.textContent).toContain('标')
    expect(quick.textContent).toContain('检')
    expect(quick.textContent).toContain('复检')
    expect(btn(blockEl(el, 1), '增加计价行')).toBeTruthy()
    app.unmount()
    el.remove()
  })

  it('已选 [标+检] 再选共享执行环节「检」的客户环节: 允许同时选择', async () => {
    const { app, el } = await mountDrawer(ready())
    await pickMulti(el, '客户环节', '标+检')
    await pickMulti(el, '客户环节', '共享检')
    expect(el.textContent).toContain('客户环节 1 · 标+检')
    expect(el.textContent).toContain('客户环节 2 · 共享检')
    expect(rowEls(el).length).toBe(2)
    app.unmount()
    el.remove()
  })

  it('取消勾选客户环节: 先弹 ConfirmBox; 取消保留原块, 确认才删块', async () => {
    const { app, el } = await mountDrawer(ready())
    await pickMulti(el, '客户环节', '标+检')
    await dropMulti(el, '客户环节', '标+检')
    expect(el.textContent).toContain('取消勾选客户环节')
    expect(el.textContent).toContain('客户环节 1 · 标+检')
    btn(el, '再想想')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(el.textContent).not.toContain('取消勾选客户环节')
    expect(el.textContent).toContain('客户环节 1 · 标+检')
    // 再取消并确认: 块被删
    await dropMulti(el, '客户环节', '标+检')
    btn(el, '确认取消勾选')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(el.textContent).not.toContain('客户环节 1 · 标+检')
    expect(el.textContent).toContain('尚未选择客户环节')
    app.unmount()
    el.remove()
  })

  it('含已挂载或有完成量计价行的客户环节: 取消勾选被拒, 块与勾选保留', async () => {
    const p = ready({
      customerStageIds: ['1'], customerStageNames: ['标+检'], stages: ['标', '检'],
      pricingRows: [{
        customerStageId: '1', type: '语音', unit: '条', est: 1, people: 0,
        stages: [{ stage: '标', doneManual: 5, done: 5 }, { stage: '检', doneManual: 0, done: 0 }],
      }],
    })
    const { app, el } = await mountDrawer(p)
    await dropMulti(el, '客户环节', '标+检')
    await settle()
    expect(el.textContent).toContain('不能移除')
    expect(el.textContent).toContain('已有完成量')
    expect(el.textContent).not.toContain('取消勾选客户环节')
    expect(el.textContent).toContain('客户环节 1 · 标+检')
    app.unmount()
    el.remove()
  })

  it('既有项目按原样还原且字典后到不按预设自动补齐', async () => {
    PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length)
    const p = ready({
      customerStageIds: ['1'], customerStageNames: ['标+检'], stages: ['标'],
      pricingRows: [{
        customerStageId: '1', type: '语音', unit: '条', est: 1, people: 0,
        stages: [
          { stage: '标', comboId: 'C1', ap: 6, baseDone: 0, doneManual: 2, done: 2 },
        ],
      }],
    })
    const { app, el } = await mountDrawer(p)
    const apInputsBefore = [...el.querySelectorAll<HTMLInputElement>('[data-testid="proj-exec-table"] input')].filter((i) => i.placeholder === '项目 → 供应商')
    expect(apInputsBefore.map((i) => i.value)).toEqual(['6'])
    PRICING_CONFIG.customerStages.push({ id: '1', name: '标+检', stages: ['标', '检'], sortNo: 0 })
    await settle()
    const apInputsAfter = [...el.querySelectorAll<HTMLInputElement>('[data-testid="proj-exec-table"] input')].filter((i) => i.placeholder === '项目 → 供应商')
    expect(apInputsAfter.map((i) => i.value)).toEqual(['6'])
    app.unmount()
    el.remove()
  })

  it('增加计价行: 第二行出现删除钮; 同块两条重复 数据类型+单位 保存拒 (PRJ-0043)', async () => {
    const { app, el } = await mountDrawer(ready())
    await pickMulti(el, '客户环节', '标+检')
    const b = blockEl(el, 1)
    btn(b, '增加计价行')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(rowEls(el).length).toBe(2)
    // 两行都选同一 数据类型+单位
    for (const r of rowEls(el)) {
      const selects = [...r.querySelectorAll<HTMLElement>('.oas')]
      await pickOaFirst(selects[0]!)
      await pickOaFirst(selects[1]!)
    }
    btn(el, '保存')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(el.textContent).toContain('重复')
    app.unmount()
    el.remove()
  })

  it('保存落盘: 快捷补齐预设环节后拆 AP/手填完成量 + 更多队列, API 提交体键为 customerStages/pricingRows', async () => {
    const before = PROJECTS.length
    const p = ready()
    PROJECTS.push(p)
    const { app, el } = await mountDrawer(p)
    await pickMulti(el, '客户环节', '标+检')
    const r = rowEls(el)[0]!
    const selects = [...r.querySelectorAll<HTMLElement>('.oas')]
    await pickOaFirst(selects[0]!)
    await pickOaFirst(selects[1]!)
    const typeText = (selects[0]!.querySelector('.oas-cur')?.textContent ?? '').trim()
    const unitText = (selects[1]!.querySelector('.oas-cur')?.textContent ?? '').trim()
    btn(r, '更多')!.click()
    await settle()
    await typeInto(inputOf(r, '队列'), '加急')
    const rowInputs = [...r.querySelectorAll<HTMLInputElement>('input')]
    await typeInto(rowInputs.find((i) => i.placeholder === '客户 → 我司')!, '10')
    const numInputs = [...r.querySelectorAll<HTMLInputElement>('.grid input.inp')]
    // [AR, est, people]
    await typeInto(numInputs[1]!, '100')
    await typeInto(numInputs[2]!, '12')
    // 快捷补齐缺失预设环节 (标、检)
    btn(el.querySelector('[data-testid="quick-split-section"]')!, '补齐缺失环节')!.click()
    await settle()
    const execRows = execRowEls(el)
    expect(execRows.length).toBe(2)
    const apInputs = [...el.querySelectorAll<HTMLInputElement>('[data-testid="proj-exec-table"] input')].filter((i) => i.placeholder === '项目 → 供应商')
    await typeInto(apInputs[0]!, '6')
    await typeInto(apInputs[1]!, '4')
    const execNum0 = [...execRows[0]!.querySelectorAll<HTMLInputElement>('input.inp')]
    const execNum1 = [...execRows[1]!.querySelectorAll<HTMLInputElement>('input.inp')]
    await typeInto(execNum0[1]!, '30')
    await typeInto(execNum1[1]!, '20')
    btn(el, '保存')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(el.textContent).not.toContain('请填写')
    const saved = PROJECTS.find((x) => x.id === p.id)!
    expect(saved.customerStageIds).toEqual(['1'])
    expect(saved.stages).toEqual(['标', '检'])
    expect(saved.pricingRows?.[0]).toMatchObject({
      customerStageId: '1', type: typeText, unit: unitText, queue: '加急', ar: 10, est: 100, people: 12,
    })
    expect(saved.pricingRows?.[0]?.stages).toEqual([
      expect.objectContaining({ stage: '标', ap: 6, doneManual: 30, done: 30 }),
      expect.objectContaining({ stage: '检', ap: 4, doneManual: 20, done: 20 }),
    ])
    const combos = saved.lines?.flatMap((l) => l.combos) ?? []
    expect(combos.length).toBe(2)
    expect(combos.every((c) => c.queue === '加急' && c.ar === null && c.people === 0)).toBe(true)
    expect(saved.pricingRows?.[0]).toMatchObject({ ar: 10, est: 100, people: 12 })
    app.unmount()
    el.remove()
    PROJECTS.splice(before)
  })

  it('队列超 100 字: maxlength 限输入 + 判定单源也拒 (flatPricingMissing)', async () => {
    const src = read('src/biz/pricing.ts')
    expect(src).toContain("if ((r.queue ?? '').length > QUEUE_MAX) out.push('队列过长')")
    const workspace = read('src/components/ProjPricingWorkspace.vue')
    expect(workspace).toContain('maxlength="100"')
    const drawer = read('src/components/ProjEditDrawer.vue')
    expect(drawer).toContain('flatPricingMissing(rows, nameOf)')
  })
})

describe('自定义维度项目 (PRJ-0062) 与锁定行 (PRJ-0044)', () => {
  it('含自定义模板组合行: 警示横幅 + 保存按钮禁用', async () => {
    const p = ready({
      customerStageIds: ['1'], customerStageNames: ['标+检'], stages: ['标'],
      lines: [{ id: 'L1', stage: '标', templateId: '9', templateName: '数据类型×难度', combos: [{ id: 'C9', vals: { data_type: '语音', difficulty: '高' }, est: 1 }] }],
    })
    const { app, el } = await mountDrawer(p)
    expect(el.textContent).toContain('该项目含自定义维度组合行，旧表单暂不支持保存')
    expect(btn(el, '保存')?.disabled).toBe(true)
    app.unmount()
    el.remove()
  })

  it('双侧解耦锁定: 客户行 keyLocked 只看客户结算引用; 执行明细 done>0 锁改类型/单位且客户行不可删', async () => {
    const p = ready({
      customerStageIds: ['1'], customerStageNames: ['标+检'], stages: ['标', '检'],
      pricingRows: [
        {
          customerStageId: '1', customerStageName: '标+检', type: '语音', unit: '条', est: 10, people: 1,
          keyLocked: false, deleteLocked: true, deleteLockReasons: ['下属执行计价明细已有完成量'],
          stages: [
            { stage: '标', ap: 6, baseDone: 0, doneManual: 5, done: 5, details: [{ type: '语音', unit: '条', ap: 6, doneManual: 5, done: 5, keyLocked: true, keyLockReasons: ['已有完成量'], deleteLocked: true, deleteLockReasons: ['已有完成量'] }] },
            { stage: '检', ap: 4, baseDone: 0, doneManual: 0, done: 0 },
          ],
        },
        {
          customerStageId: '1', customerStageName: '标+检', type: '文本', unit: '篇', est: 1, people: 1,
          keyLocked: false, deleteLocked: false,
          stages: [{ stage: '标', ap: 2, baseDone: 0, doneManual: 0, done: 0 }, { stage: '检', ap: 1, baseDone: 0, doneManual: 0, done: 0 }],
        },
      ],
    })
    const { app, el } = await mountDrawer(p)
    const rows = rowEls(el)
    expect(rows.length).toBe(2)
    // 第一行: 客户行本身未受客户结算引用, 无删除钮(下属明细已有完成量); 其下执行明细「标」在下表只读锁定
    const execRows = execRowEls(el)
    expect(execRows[0]!.querySelectorAll('input[readonly]').length).toBe(2)
    expect(execRows[0]!.querySelectorAll('button.text-down').length).toBe(0)
    expect(execRows[0]!.textContent).toContain('已有完成量')
    expect(rows[0]!.querySelectorAll('button.text-down').length).toBe(0)
    expect(rows[0]!.textContent).toContain('下属执行计价明细已有完成量')
    // 第二行: 未锁行可删、下拉可交互
    expect(rows[1]!.querySelectorAll('.oas').length).toBe(2)
    expect(rows[1]!.querySelectorAll('button.text-down').length).toBe(1)
    // 点未锁行删除钮 → 只剩一行 (块内至少留一条)
    rows[1]!.querySelector<HTMLButtonElement>('button.text-down')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(rowEls(el).length).toBe(1)
    app.unmount()
    el.remove()
  })

  it('源码钉: 平铺提交体 customerStages/pricingRows, 不发旧 lines/customerStage/ar/pricing; 不再有模板选择', () => {
    const src = read('src/components/ProjEditDrawer.vue')
    expect(src).toContain('void loadPricingConfig().catch(() => {})')
    expect(src).toContain('customerStages: [...form.customerStages],')
    expect(src).toContain('pricingRows: rows,')
    expect(src).toContain('v-model="stageSel"')
    expect(src).toContain('flatPricingMissing(rows, nameOf)')
    expect(src).toContain('isCustomDimProject(props.project)')
    expect(src).not.toContain('templateOpts')
    expect(src).not.toContain('SysPricingComboDrawer')
    expect(src).not.toContain('v-model="form.stages"')
    expect(src).not.toContain('\n      lines,')
    expect(src).not.toContain('customerStage: form.customerStage')
  })
})
