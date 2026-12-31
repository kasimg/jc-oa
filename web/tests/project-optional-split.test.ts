// @vitest-environment jsdom
// 项目宽屏计价配置与可选拆分 · 核心交互行为测试 (spec 第一层):
// 1) 新建只填客户计价行提交零执行明细
// 2) 单一来源自动选中, 多来源未选不能手动添加
// 3) 手选预设外「质检」填价 1.20 后再快捷补齐预设环节, 重复补齐不新增/不覆盖/不动另一来源行
// 4) 同来源同环节重复维度报错、移除最后一条可删明细后允许空配置
// 5) 维护入口 focus="pricing" 折叠基础信息优先展示计价区
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, reactive } from 'vue'
import { createPinia } from 'pinia'
import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import ProjNewModal from '@/components/ProjNewModal.vue'
import { CUSTOMERS } from '@/data/customers'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, type Project } from '@/data/projects'
import { findDictRow } from '@/data/system'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const stageSeed = JSON.parse(JSON.stringify(PRICING_CONFIG.customerStages)) as typeof PRICING_CONFIG.customerStages
const acceptSeed = JSON.parse(JSON.stringify(findDictRow('acceptStage')?.values ?? [])) as string[]
const personSeed = PERSON_ACCOUNTS.slice()
const cust0BizOrig = CUSTOMERS[0]?.bizOwners
let projectsBefore = 0

async function settle(): Promise<void> {
  for (let i = 0; i < 4; i++) {
    await Promise.resolve()
    await nextTick()
  }
}

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

async function pickOa(container: HTMLElement, text: string): Promise<void> {
  const shell = container.classList.contains('oas') ? container : container.querySelector<HTMLElement>('.oas')
  const inp = container.querySelector<HTMLInputElement>('.oas-inp')!
  inp.dispatchEvent(new FocusEvent('focus'))
  await settle()
  const pop = popOf(shell) ?? container
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.includes(text))
  expect(opt, `未找到选项: ${text}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown'))
  await settle()
}

async function pickMulti(container: HTMLElement, text: string): Promise<void> {
  const shell = container.classList.contains('ppk') ? container : container.querySelector<HTMLElement>('.ppk')
  const inp = container.querySelector<HTMLInputElement>('.ppk-inp')!
  inp.value = ''
  inp.dispatchEvent(new Event('input'))
  inp.dispatchEvent(new FocusEvent('focus'))
  await settle()
  const pop = popOf(shell) ?? container
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.includes(text))
  expect(opt, `未找到多选: ${text}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown'))
  await settle()
}

function execRows(root: ParentNode): HTMLElement[] {
  return [...root.querySelectorAll<HTMLElement>('[data-testid="proj-exec-table"] > div > div:not(:first-child)')]
    .filter((d) => !d.textContent?.includes('暂无执行计价明细'))
}

beforeEach(() => {
  projectsBefore = PROJECTS.length
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length, {
    employeeId: 'e-opt-1', empName: '沈枭雄', departmentId: 'd-1', departmentName: '交付部',
    userId: 'u-opt-1', nickname: '沈枭雄', workStatus: 1, jobPositionId: 'p-1', jobPositionName: '项目经理',
  })
  if (CUSTOMERS[0]) CUSTOMERS[0].bizOwners = ['沈枭雄']
  PRICING_CONFIG.customerStages.splice(
    0, PRICING_CONFIG.customerStages.length,
    { id: 'CS-1', name: '数据采集+标注', stages: ['数据采集', '标注'], sortNo: 1 },
    { id: 'CS-2', name: '质检+验收', stages: ['质检', '验收'], sortNo: 2 },
  )
  const accept = findDictRow('acceptStage')
  if (accept) accept.values.splice(0, accept.values.length, '数据采集', '标注', '质检', '验收')
})

afterEach(() => {
  document.body.innerHTML = ''
  PROJECTS.splice(projectsBefore)
  PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length, ...personSeed)
  if (CUSTOMERS[0]) CUSTOMERS[0].bizOwners = cust0BizOrig
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length, ...stageSeed.map((r) => ({ ...r, stages: [...r.stages] })))
  const accept = findDictRow('acceptStage')
  if (accept) accept.values.splice(0, accept.values.length, ...acceptSeed)
  vi.unstubAllGlobals()
})

function fixtureProject(over: Partial<Project> = {}): Project {
  return {
    id: 'project-opt-01', name: '可选拆分测试项目', pm: '沈枭雄', state: '执行中',
    customer: 'C101', customerName: '测试客户', started: '2026-09-01', deadline: '', accuracy: '',
    createdAt: '2026-09-01', parties: [], pricing: [], stages: [], tags: [], insiders: 0, logs: [],
    pms: ['沈枭雄'], bizOwners: ['沈枭雄'],
    ...over,
  }
}

describe('项目宽屏计价可选拆分行为', () => {
  it('单一来源自动选中, 多来源未选不能手动添加; 手选预设外质检填价 1.20 后再快捷补齐不覆盖且重复补齐幂等', async () => {
    const state = reactive({ open: false, project: fixtureProject() })
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(() => h(ProjEditDrawer as never, { open: state.open, project: state.project, focus: 'pricing' }))
    app.use(createPinia())
    app.directive('oa-tip', {})
    app.mount(el)
    state.open = true
    await settle()

    // focus="pricing" 折叠基础信息优先展示计价区
    const headers = [...el.querySelectorAll<HTMLElement>('section[data-card-tone="section"] [role="button"]')]
    expect(headers[0]?.getAttribute('aria-expanded')).toBe('false')
    expect(headers[1]?.getAttribute('aria-expanded')).toBe('true')

    // 选第一个客户环节 -> 单一来源自动选中
    const stageField = [...el.querySelectorAll<HTMLElement>('label')].find((l) => l.textContent?.includes('客户环节'))!.parentElement!.parentElement!
    await pickMulti(stageField, '数据采集+标注')
    const srcSelect = el.querySelector<HTMLElement>('[data-testid="exec-source-select"]')!
    expect(srcSelect.textContent).toContain('#1 · 数据采集+标注')

    // 选第二个客户环节 -> 由 1 条扩为多条时自动重置为未选, 不能直接手动添加
    await pickMulti(stageField, '质检+验收')
    const addBtn = el.querySelector<HTMLButtonElement>('[data-testid="exec-manual-add-btn"]')!
    addBtn.click()
    await settle()
    expect(el.textContent).toContain('请先选择来源客户计价行')
    expect(execRows(el).length).toBe(0)

    // 选中来源 #1, 手选预设外「质检」, 填参考价 1.20
    await pickOa(srcSelect, '#1 · 数据采集+标注')
    await pickOa(el.querySelector<HTMLElement>('[data-testid="exec-stage-select"]')!, '质检')
    addBtn.click()
    await settle()
    expect(execRows(el).length).toBe(1)
    expect(execRows(el)[0]!.textContent).toContain('预设外')
    const apInp = execRows(el)[0]!.querySelector<HTMLInputElement>('input[placeholder="项目 → 供应商"]')!
    apInp.value = '1.20'
    apInp.dispatchEvent(new Event('input'))
    await settle()

    // 快捷补齐来源 #1 缺失环节 (数据采集, 标注) -> 共 3 条, 质检参考价仍 1.20, 来源 #2 未被修改
    const quickRows = [...el.querySelectorAll<HTMLButtonElement>('[data-testid="quick-split-section"] button.btn.sm')]
    expect(quickRows.length).toBe(2)
    quickRows[0]!.click()
    await settle()
    expect(execRows(el).length).toBe(3)
    expect(quickRows[0]!.disabled).toBe(true)
    expect(quickRows[0]!.textContent).toContain('预设已齐备')
    // 再次点击补齐无变化
    quickRows[0]!.click()
    await settle()
    expect(execRows(el).length).toBe(3)
    const qcRow = execRows(el).find((r) => r.textContent?.includes('质检'))!
    expect(qcRow.querySelector<HTMLInputElement>('input[placeholder="项目 → 供应商"]')!.value).toBe('1.20')
    expect(quickRows[1]!.disabled).toBe(false)

    // 移除全部 3 条未受保护明细 -> 回到零执行明细
    while (execRows(el).length > 0) {
      execRows(el)[0]!.querySelector<HTMLButtonElement>('button.text-down')!.click()
      await settle()
    }
    expect(el.textContent).toContain('暂无执行计价明细')
    app.unmount()
  })

  it('新建项目只填客户计价行可直接保存零条执行明细', async () => {
    const state = reactive({ open: false })
    const saved = vi.fn()
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(() => h(ProjNewModal as never, { open: state.open, onSaved: saved }))
    app.use(createPinia())
    app.directive('oa-tip', {})
    app.mount(el)
    state.open = true
    await settle()

    const field = (label: string) => [...el.querySelectorAll<HTMLElement>('[data-card-tone="section"] .min-w-0')]
      .find((c) => c.querySelector('label')?.textContent?.replace('*', '').trim() === label)!
    const nameInp = field('项目名称').querySelector<HTMLInputElement>('input.inp')!
    nameInp.value = 'OPT-仅报价一期'
    nameInp.dispatchEvent(new Event('input'))
    await pickOa(field('客户'), CUSTOMERS[0]!.short)
    const pmField = field('项目负责人')
    const pmShell = pmField.querySelector<HTMLElement>('.ppk')
    const pmInp = pmField.querySelector<HTMLInputElement>('.ppk-inp')!
    pmInp.dispatchEvent(new FocusEvent('focus'))
    await settle()
    ;(popOf(pmShell) ?? pmField).querySelector<HTMLElement>('.oa-opt')!.dispatchEvent(new MouseEvent('mousedown'))
    await settle()
    await pickMulti(el.querySelector('[data-testid="proj-pricing-section"]')!, '数据采集+标注')
    const upperSelects = [...el.querySelectorAll<HTMLElement>('[data-testid="proj-pricing-table"] .oas')]
    for (const s of upperSelects) {
      const inp = s.querySelector<HTMLInputElement>('.oas-inp')!
      inp.dispatchEvent(new FocusEvent('focus'))
      await settle()
      const opt = [...(popOf(s) ?? s).querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.trim())!
      opt.dispatchEvent(new MouseEvent('mousedown'))
      await settle()
    }
    const createBtn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('创建项目'))!
    createBtn.click()
    await settle()
    expect(saved).toHaveBeenCalledTimes(1)
    const created = PROJECTS[PROJECTS.length - 1]!
    expect(created.stages).toEqual([])
    expect(created.pricingRows?.[0]?.stages).toEqual([])
    app.unmount()
  })
})
