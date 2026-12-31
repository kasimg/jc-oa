// @vitest-environment jsdom
// 环节计价快捷入口 + 平铺表单客户环节多选分块 (2026-12-16 回旧版):
// 项目表单客户环节「＋ 新增」入口 (仅 dict 权限可见) → 复用 SysPricingStageDrawer 新增客户环节, 保存后自动选中
// 并生成一块计价配置; 取消勾选客户环节先 ConfirmBox 确认; 共享执行环节的新选前端回退并提示。
// 口径锚点: docs/任务计划-计价配置回旧版-2026-12-16.md §3.1
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createPinia } from 'pinia'
import { createApp, h, nextTick, reactive, shallowRef, type App, type VNode } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import MultiSelect from '@/components/MultiSelect.vue'
import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import ProjNewModal from '@/components/ProjNewModal.vue'
import SysPricingComboDrawer from '@/components/SysPricingComboDrawer.vue'
import SysPricingStageDrawer from '@/components/SysPricingStageDrawer.vue'
import { PRICING_CONFIG, type PricingConfig } from '@/data/pricingConfig'
import { findDictRow } from '@/data/system'
import type { Project } from '@/data/projects'
import { useAuthStore } from '@/stores/auth'

const WEB = process.cwd()
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

/** 台账种子 (每例从同一初值起步, 用例间不互相污染) */
const SEED = JSON.parse(JSON.stringify({
  customerStages: PRICING_CONFIG.customerStages,
  factors: PRICING_CONFIG.factors,
  templates: PRICING_CONFIG.templates,
})) as PricingConfig
const acceptSeed = JSON.parse(JSON.stringify(findDictRow('acceptStage')?.values ?? [])) as string[]
const acceptKeysSeed = JSON.parse(JSON.stringify(findDictRow('acceptStage')?.keys ?? [])) as string[]

function restorePricing(): void {
  PRICING_CONFIG.customerStages.splice(
    0, PRICING_CONFIG.customerStages.length,
    ...SEED.customerStages.map((r) => ({ ...r, stages: [...r.stages] })),
  )
  PRICING_CONFIG.customerStages.splice(
    0, PRICING_CONFIG.customerStages.length,
    { id: '1', name: '数据采集+标注', stages: ['数据采集', '标注'], sortNo: 0 },
    { id: '2', name: '复检', stages: ['复检'], sortNo: 1 },
  )
  PRICING_CONFIG.factors.splice(
    0, PRICING_CONFIG.factors.length,
    ...SEED.factors.map((r) => ({ ...r })),
  )
  PRICING_CONFIG.templates.splice(
    0, PRICING_CONFIG.templates.length,
    ...SEED.templates.map((r) => ({ ...r, factorCodes: [...r.factorCodes] })),
  )
  const dict = findDictRow('acceptStage')
  if (dict) {
    dict.values.splice(0, dict.values.length, ...acceptSeed)
    if (dict.keys) dict.keys.splice(0, dict.keys.length, ...acceptKeysSeed)
  }
}

beforeEach(() => {
  restorePricing()
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
})
afterEach(() => {
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

/** 刷微任务 + 组件渲染 (写链 submitWithToast 有多层 await) */
async function settle(): Promise<void> {
  for (let i = 0; i < 5; i += 1) {
    await Promise.resolve()
    await nextTick()
  }
}

interface Mounted {
  app: App
  el: HTMLElement
}

function cleanup(m: Mounted): void {
  m.app.unmount()
  m.el.remove()
}

/** 挂载应用壳 (可带权限上下文: can 传数组 = 显式 can; 缺省 = mock 轨无阵恒放行) */
function mountShell(render: () => VNode, can?: string[]): Mounted {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  const app = createApp({ render })
  app.use(pinia)
  if (can) useAuthStore(pinia).account = { user: 'tester', name: '测试', role: '测试', can }
  app.mount(el)
  return { app, el }
}

function fixtureProject(): Project {
  return {
    id: 'project-20261216-01', name: '快捷入口测试项目', pm: '沈枭雄', state: '执行中',
    customer: 'C101', customerName: '测试客户', started: '2026-01-01', deadline: '', accuracy: '',
    createdAt: '2026-01-01', parties: [], pricing: [], stages: [], tags: [], insiders: 0, logs: [],
    pms: ['沈枭雄'], bizOwners: ['林川'],
  }
}

async function mountNewModal(can?: string[]): Promise<Mounted> {
  const state = reactive({ open: false })
  const m = mountShell(() => h(ProjNewModal as never, { open: state.open }), can)
  state.open = true
  await settle()
  return m
}

async function mountEditDrawer(can?: string[]): Promise<Mounted> {
  const state = reactive<{ open: boolean; project: Project | null }>({ open: false, project: null })
  const m = mountShell(() => h(ProjEditDrawer as never, { open: state.open, project: state.project }), can)
  state.project = fixtureProject()
  state.open = true
  await settle()
  return m
}

async function mountStageDrawer(): Promise<Mounted> {
  const state = reactive({ open: false })
  const m = mountShell(() => h(SysPricingStageDrawer as never, {
    row: null,
    open: state.open,
    'onUpdate:open': (v: boolean) => { state.open = v },
  }))
  state.open = true
  await settle()
  return m
}

async function mountComboDrawer(): Promise<Mounted> {
  const state = reactive({ open: false })
  const m = mountShell(() => h(SysPricingComboDrawer as never, {
    row: null,
    open: state.open,
    'onUpdate:open': (v: boolean) => { state.open = v },
  }))
  state.open = true
  await settle()
  return m
}

function buttonByText(root: ParentNode, text: string): HTMLButtonElement | undefined {
  return [...root.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(text))
}

/** 标题文本所在的浮层壳 (Drawer 根 .fixed) */
function drawerByTitle(root: ParentNode, title: string): HTMLElement | null {
  const hit = [...root.querySelectorAll('div')].find((d) => (d.textContent ?? '').trim() === title)
  return (hit?.closest('.fixed') as HTMLElement | null) ?? null
}

/** label 词面 → 所在块 (label 的祖父块, 含对应选择器/新增钮) */
function fieldBlock(root: ParentNode, labelText: string): HTMLElement {
  const label = [...root.querySelectorAll('label')].find((l) => (l.textContent ?? '').trim().startsWith(labelText))
  if (!label?.parentElement?.parentElement) throw new Error(`label「${labelText}」不在场`)
  return label.parentElement.parentElement
}

/** 多选壳里打字并按候选/快捷新增落一项 */
async function typePickMulti(ppk: HTMLElement, text: string): Promise<void> {
  ppk.click()
  await settle()
  const inp = ppk.querySelector<HTMLInputElement>('.ppk-inp')
  if (!inp) throw new Error('多选输入框不在场')
  inp.value = text
  inp.dispatchEvent(new Event('input'))
  await settle()
}

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

function multiAdd(ppk: HTMLElement): HTMLElement | null {
  return (popOf(ppk) ?? ppk).querySelector<HTMLElement>('.oa-add')
}

/** 走一遍「客户环节 ＋ 新增」抽屉: 填名称、多选一个执行环节、保存 */
async function createStageViaDrawer(root: HTMLElement, name: string, stage: string): Promise<void> {
  const addBtn = [...root.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('＋ 新增'))
  if (!addBtn) throw new Error('客户环节「＋ 新增」入口不在场')
  addBtn.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await settle()
  const drawer = drawerByTitle(root, '新增客户环节')
  if (!drawer) throw new Error('新增客户环节抽屉未打开')
  const nameInp = drawer.querySelector<HTMLInputElement>('input.inp')
  if (!nameInp) throw new Error('客户环节名称输入框不在场')
  nameInp.value = name
  nameInp.dispatchEvent(new Event('input'))
  const ppk = drawer.querySelector<HTMLElement>('.ppk')
  if (!ppk) throw new Error('执行环节多选不在场')
  await typePickMulti(ppk, stage)
  const pop = popOf(ppk) ?? ppk
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').trim() === stage)
  if (opt) opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  else {
    const add = multiAdd(ppk)
    if (!add) throw new Error(`执行环节「${stage}」既无候选也无快捷新增项`)
    add.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  }
  await settle()
  const saveBtn = buttonByText(drawer, '保存')
  if (!saveBtn) throw new Error('客户环节抽屉保存钮不在场')
  saveBtn.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await settle()
}

/** MultiSelect 选一个客户环节 */
async function pickStage(root: ParentNode, text: string): Promise<void> {
  const ppk = fieldBlock(root, '客户环节').querySelector<HTMLElement>('.ppk')
  if (!ppk) throw new Error('客户环节 MultiSelect 不在场')
  await typePickMulti(ppk, text)
  const pop = popOf(ppk) ?? ppk
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').includes(text))
  if (!opt) throw new Error(`客户环节候选「${text}」不在场`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await settle()
}

/** MultiSelect 点掉已选 chip 的 × */
async function dropStage(root: ParentNode, text: string): Promise<void> {
  const chip = [...root.querySelectorAll<HTMLElement>('.ppk-chip')].find((c) => (c.textContent ?? '').includes(text))
  const x = chip?.querySelector<HTMLButtonElement>('button.x-tag')
  if (!x) throw new Error(`已选 chip「${text}」的 × 不在场`)
  x.click()
  await settle()
}

describe('MultiSelect quickAdd 显示条件 (有输入且候选无同名项才出)', () => {
  it('同名候选不出新增项; 无同名项才出且 act 吃到去空格输入', async () => {
    const act = vi.fn(async () => {})
    const picked = shallowRef<string[]>([])
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({
      render: () => h(MultiSelect, {
        options: ['标注', '质检'],
        modelValue: picked.value,
        quickAdd: { act },
        'onUpdate:modelValue': (v: string[]) => { picked.value = v },
      }),
    })
    app.mount(el)

    const ppk = el.querySelector<HTMLElement>('.ppk')!
    await typePickMulti(ppk, '标注')
    expect(multiAdd(ppk), '已有同名候选「标注」不该出新增项').toBeNull()

    const inp = ppk.querySelector<HTMLInputElement>('.ppk-inp')!
    inp.value = ' 的地方 '
    inp.dispatchEvent(new Event('input'))
    await settle()
    expect(multiAdd(ppk)?.textContent).toContain('新增「的地方」')
    multiAdd(ppk)!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await settle()
    expect(act).toHaveBeenCalledWith('的地方')

    app.unmount()
    el.remove()
  })
})

describe('「＋ 新增」入口权限闸 (仅 dict 权限可见)', () => {
  it('无 dict 权限 (空 can / 仅 dict.add): 新建弹窗与编辑抽屉都不渲染「＋ 新增」入口', async () => {
    for (const can of [[], ['dict.add'], ['project.edit']]) {
      const modal = await mountNewModal(can)
      expect(modal.el.textContent, `新建弹窗 ${JSON.stringify(can)}`).not.toContain('＋ 新增')
      cleanup(modal)
      const drawer = await mountEditDrawer(can)
      expect(drawer.el.textContent, `编辑抽屉 ${JSON.stringify(can)}`).not.toContain('＋ 新增')
      cleanup(drawer)
    }
  })

  it('持 dict 权限: 新建弹窗与编辑抽屉客户环节标签右侧可见「＋ 新增」; 组合模板选择已随旧表单撤掉', async () => {
    for (const m of [await mountNewModal(['dict']), await mountEditDrawer(['dict'])]) {
      const addBtn = [...m.el.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('＋ 新增'))
      expect(addBtn?.textContent).toContain('＋ 新增')
      expect(m.el.textContent).not.toContain('组合模板')
      cleanup(m)
    }
  })
})

describe('点开复用维护抽屉 + 保存后自动选中客户环节并生成计价块', () => {
  it('新建弹窗: 客户环节「＋ 新增」开 SysPricingStageDrawer 新增态, 保存后自动选中并生成块 (默认零执行明细)', async () => {
    const m = await mountNewModal(['dict'])
    await createStageViaDrawer(m.el, '复核专用环节', '复核')
    expect(PRICING_CONFIG.customerStages.some((c) => c.name === '复核专用环节')).toBe(true)
    expect(findDictRow('acceptStage')?.values).toContain('复核')
    expect(m.el.textContent).toContain('客户环节 1 · 复核专用环节')
    expect(m.el.textContent).toContain('1 条报价行')
    expect(m.el.textContent).toContain('暂无执行计价明细')
    expect(drawerByTitle(m.el, '新增客户环节')).toBeNull()
    cleanup(m)
  })

  it('编辑抽屉: 客户环节「＋ 新增」开抽屉, 保存后自动选中并生成块 (预设展示在快捷拆分中)', async () => {
    const m = await mountEditDrawer(['dict'])
    await createStageViaDrawer(m.el, '编辑专用环节', '质检')
    expect(m.el.textContent).toContain('客户环节 1 · 编辑专用环节')
    expect(m.el.textContent).toContain('质检')
    cleanup(m)
  })

  it('已选客户环节与存量重叠字典项共享执行环节: 允许同时选择', async () => {
    PRICING_CONFIG.customerStages.push({ id: '99', name: '重选标注环节', stages: ['标注'], sortNo: 9 })
    const m = await mountNewModal(['dict'])
    await pickStage(m.el, '数据采集+标注')
    await pickStage(m.el, '重选标注环节')
    expect(m.el.textContent).toContain('客户环节 1 · 数据采集+标注')
    expect(m.el.textContent).toContain('客户环节 2 · 重选标注环节')
    cleanup(m)
  })
})

describe('取消勾选客户环节丢块前确认 (ConfirmBox)', () => {
  it('新建弹窗: 取消勾选先弹确认; 再想想保留原块与已选', async () => {
    const m = await mountNewModal(['dict'])
    await pickStage(m.el, '数据采集+标注')
    await dropStage(m.el, '数据采集+标注')
    expect(m.el.textContent).toContain('取消勾选客户环节')
    expect(buttonByText(m.el, '再想想')).toBeTruthy()
    // 确认前不改已选与块
    expect(m.el.textContent).toContain('客户环节 1 · 数据采集+标注')
    buttonByText(m.el, '再想想')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(m.el.textContent).not.toContain('取消勾选客户环节')
    expect(m.el.textContent).toContain('客户环节 1 · 数据采集+标注')
    cleanup(m)
  })

  it('确认后才删块: 块与块内已填计价行一并丢弃', async () => {
    const m = await mountEditDrawer(['dict'])
    await pickStage(m.el, '数据采集+标注')
    expect(m.el.textContent).toContain('客户环节 1 · 数据采集+标注')
    await dropStage(m.el, '数据采集+标注')
    buttonByText(m.el, '确认取消勾选')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    expect(m.el.textContent).not.toContain('客户环节 1 · 数据采集+标注')
    expect(m.el.textContent).not.toContain('计价行 1')
    expect(m.el.textContent).toContain('尚未选择客户环节')
    cleanup(m)
  })
})

describe('SysPricingStageDrawer 执行环节多选就地新增 (写 acceptStage 字典)', () => {
  it('同名候选「标注」不出新增项; 无匹配「的地方」出虚线新增, 点击写字典并自动勾选', async () => {
    const m = await mountStageDrawer()
    const ppk = m.el.querySelector<HTMLElement>('.ppk')!
    await typePickMulti(ppk, '标注')
    expect(multiAdd(ppk), '已有同名候选「标注」不出新增项').toBeNull()

    const inp = ppk.querySelector<HTMLInputElement>('.ppk-inp')!
    inp.value = '的地方'
    inp.dispatchEvent(new Event('input'))
    await settle()
    expect(multiAdd(ppk)?.textContent).toContain('新增「的地方」')
    multiAdd(ppk)!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await settle()
    expect(findDictRow('acceptStage')?.values).toContain('的地方')
    expect(ppk.querySelector('.ppk-chip')?.textContent).toContain('的地方')
    cleanup(m)
  })
})

describe('SysPricingComboDrawer 因子多选就地新增 (预填因子抽屉并自动勾选)', () => {
  it('输入「难度」出「+ 新增因子」, 点击弹因子抽屉预填文案, 补标识与值域字典保存后自动勾选进模板', async () => {
    const m = await mountComboDrawer()
    const ppk = m.el.querySelector<HTMLElement>('.ppk')!
    await typePickMulti(ppk, '难度')
    const add = multiAdd(ppk)
    expect(add?.textContent).toContain('+ 新增因子「难度」')
    add!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await settle()

    const factorDrawer = drawerByTitle(m.el, '新增因子')
    expect(factorDrawer, '因子抽屉未弹出').toBeTruthy()
    const labelInp = factorDrawer!.querySelector<HTMLInputElement>('input[placeholder="如 数据类型"]')
    expect(labelInp?.value, '因子文案预填当前输入').toBe('难度')
    const codeInp = factorDrawer!.querySelector<HTMLInputElement>('input[placeholder="如 data_type"]')!
    codeInp.value = 'difficulty'
    codeInp.dispatchEvent(new Event('input'))
    const dictBox = factorDrawer!.querySelector<HTMLElement>('.oas')!
    dictBox.click()
    await settle()
    const dictPop = popOf(dictBox) ?? dictBox
    const opt = [...dictPop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').includes('dataType'))
    opt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await settle()
    buttonByText(factorDrawer!, '保存')!.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()

    expect(PRICING_CONFIG.factors.some((f) => f.code === 'difficulty' && f.label === '难度')).toBe(true)
    expect(drawerByTitle(m.el, '新增因子')).toBeNull()
    expect(ppk.querySelector('.ppk-chip')?.textContent).toContain('难度')
    cleanup(m)
  })
})

describe('源码钉: 两处表单同款接线 (复用客户环节抽屉 + 受控取消确认 + 重叠回退)', () => {
  const forms = ['src/components/ProjNewModal.vue', 'src/components/ProjEditDrawer.vue']

  it('两处表单都挂 SysPricingStageDrawer 新增态; 组合模板抽屉已随三层 UI 撤掉', () => {
    for (const f of forms) {
      const src = read(f)
      expect(src, f).toContain('<SysPricingStageDrawer')
      expect(src, f).toContain(':row="null"')
      expect(src, f).not.toContain('SysPricingComboDrawer')
    }
  })

  it('入口权限闸只认字典管理点 dict (与配置页写钮/保存接口同口径)', () => {
    for (const f of forms) {
      expect(read(f), f).toContain("auth?.hasPoint(PT['dict']) === true")
    }
  })

  it('取消确认复用 ConfirmBox (再想想 + 确认前不改 form.customerStages); 允许重叠预设', () => {
    for (const f of forms) {
      const src = read(f)
      expect(src, f).toContain('title="取消勾选客户环节"')
      expect(src, f).toContain('@ok="confirmUncheck"')
      expect(src, f).toContain('pendingUncheck.value = cand')
      expect(src, f).not.toContain('stageOverlap(')
      expect(src, f).toContain("v-model=\"stageSel\"")
    }
  })
})
