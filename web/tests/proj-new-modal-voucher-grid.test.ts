// @vitest-environment jsdom
// 工单 03 · ProjNewModal ADR 0025 预设 1（4 组可折叠细框卡片 + 有序色盘 + 上方标签 + 计价明细表格 + 报错分工）行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import ProjNewModal from '@/components/ProjNewModal.vue'
import { CUSTOMERS } from '@/data/customers'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS } from '@/data/projects'
import * as projectsData from '@/data/projects'
import { clearToasts, toasts } from '@/stores/toast'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

function mountModal(opts: { initialOpen?: boolean } = {}) {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const pinia = createPinia()
  setActivePinia(pinia)
  const open = ref(opts.initialOpen ?? false)
  const onClose = vi.fn(() => { open.value = false })
  const onSaved = vi.fn(() => { open.value = false })
  const app = createApp(defineComponent(() => () => h(ProjNewModal, {
    open: open.value,
    onClose,
    onSaved,
  })))
  app.use(pinia)
  app.directive('oa-tip', {})
  app.mount(host)
  return {
    host,
    open,
    onClose,
    onSaved,
    unmount: () => app.unmount(),
  }
}

async function openAndFlush(m: ReturnType<typeof mountModal>): Promise<void> {
  m.open.value = true
  await nextTick()
  await nextTick()
}

function getFieldByLabel(host: HTMLElement, label: string): HTMLElement | undefined {
  return [...host.querySelectorAll<HTMLElement>('[data-card-tone="section"] .min-w-0')]
    .find((c) => c.querySelector('label')?.textContent?.replace('*', '').trim() === label)
}

function getCardByTitle(host: HTMLElement, title: string): HTMLElement | undefined {
  return [...host.querySelectorAll<HTMLElement>('section[data-card-tone="section"]')]
    .find((c) => c.querySelector('[role="button"]')?.textContent?.includes(title))
}

function popOf(shell: Element | null | undefined): Element | null {
  const id = shell?.getAttribute('aria-controls')
  return (id ? document.getElementById(id) : null) ?? shell?.querySelector('.oa-pop') ?? null
}

async function pickOaSelect(field: HTMLElement, matchText: string): Promise<void> {
  const shell = field.classList.contains('oas') ? field : field.querySelector<HTMLElement>('.oas')
  const inp = field.querySelector<HTMLInputElement>('.oas-inp')!
  inp.dispatchEvent(new FocusEvent('focus'))
  await nextTick()
  const pop = popOf(shell) ?? field
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
    .find((o) => o.textContent?.includes(matchText))
  expect(opt, `未找到选项: ${matchText}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown'))
  await nextTick()
}

async function pickMultiSelectFirst(container: HTMLElement, matchText?: string): Promise<string> {
  const shell = container.classList.contains('ppk') ? container : container.querySelector<HTMLElement>('.ppk')
  const inp = container.querySelector<HTMLInputElement>('.ppk-inp')!
  inp.dispatchEvent(new FocusEvent('focus'))
  await nextTick()
  const pop = popOf(shell) ?? container
  const opts = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
  const target = matchText ? opts.find((o) => o.textContent?.includes(matchText)) : opts[0]
  expect(target, `未找到多选选项: ${matchText ?? '第一项'}`).toBeTruthy()
  const txt = target!.textContent?.trim() ?? ''
  target!.dispatchEvent(new MouseEvent('mousedown'))
  await nextTick()
  inp.dispatchEvent(new FocusEvent('blur'))
  await nextTick()
  return txt
}

const origLocalStorage = globalThis.localStorage
const stageSeed = JSON.parse(JSON.stringify(PRICING_CONFIG.customerStages)) as typeof PRICING_CONFIG.customerStages
const personSeed = PERSON_ACCOUNTS.slice()
const cust0BizOrig = CUSTOMERS[0]?.bizOwners
let projectsBefore = 0

beforeEach(() => {
  clearToasts()
  projectsBefore = PROJECTS.length
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
  PERSON_ACCOUNTS.splice(
    0,
    PERSON_ACCOUNTS.length,
    {
      employeeId: 'e-t03-1',
      empName: '沈枭雄',
      departmentId: 'd-1',
      departmentName: '交付部',
      userId: 'u-t03-1',
      nickname: '沈枭雄',
      workStatus: 1,
      jobPositionId: 'p-1',
      jobPositionName: '项目经理',
    },
  )
  if (CUSTOMERS[0]) CUSTOMERS[0].bizOwners = ['沈枭雄']
  PRICING_CONFIG.customerStages.splice(
    0,
    PRICING_CONFIG.customerStages.length,
    { id: 'CS-T03-A', name: '标注验收', stages: ['标注', '质检'], sortNo: 1 },
    { id: 'CS-T03-B', name: '采集交付', stages: ['采集'], sortNo: 2 },
  )
})

afterEach(() => {
  document.body.innerHTML = ''
  PROJECTS.splice(projectsBefore)
  PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length, ...personSeed)
  if (CUSTOMERS[0]) CUSTOMERS[0].bizOwners = cust0BizOrig
  PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length, ...stageSeed.map((r) => ({ ...r, stages: [...r.stages] })))
  vi.stubGlobal('localStorage', origLocalStorage)
  vi.restoreAllMocks()
})

describe('ProjNewModal ADR 0025 预设 1 结构与有序色盘', () => {
  it('主业务湖蓝顶栏 + 零凭证栅格 + 4 张可折叠细框分组卡依次轮取有序色盘', async () => {
    const m = mountModal()
    await openAndFlush(m)

    const panel = m.host.querySelector<HTMLElement>('[role="dialog"] .sd-print-surface')!
    expect(panel.getAttribute('data-module-color')).toBe('business')
    expect(m.host.querySelector('.oa-vgrid')).toBeNull()
    expect(m.host.querySelector('.oa-vcell')).toBeNull()
    expect(m.host.querySelector('.oa-vsec')).toBeNull()
    expect(m.host.querySelectorAll('fieldset').length).toBe(0)

    const cards = [...m.host.querySelectorAll<HTMLElement>('section[data-card-tone="section"]')]
    expect(cards.length).toBe(4)
    expect(cards.map((c) => c.getAttribute('data-palette-key'))).toEqual(['business', 'admin', 'personal', 'finance'])

    for (const title of ['立项与客户', '内部团队', '排期与质量', '客户环节与计价明细']) {
      const card = getCardByTitle(m.host, title)
      expect(card, `缺少分组卡 ${title}`).toBeTruthy()
      expect(card!.querySelector('[role="button"][aria-expanded="true"]')).not.toBeNull()
    }

    // 多选胶囊与准确率后缀保留
    for (const lbl of ['客户对接人', '项目负责人', '商务负责人', '项目助理', '项目标签']) {
      const field = getFieldByLabel(m.host, lbl)
      expect(field, `缺少字段 ${lbl}`).toBeTruthy()
      expect(field!.querySelector('.ppk'), `${lbl} 应使用多选胶囊`).not.toBeNull()
    }
    const accField = getFieldByLabel(m.host, '要求准确率')!
    expect(accField.querySelector('.oanf-suf')?.textContent).toBe('%')

    m.unmount()
  })
})

describe('ProjNewModal 动态计价明细表格与校验报错分工', () => {
  it('选择客户环节生成表格形态计价块，增删计价行与执行环节明细交互正常', async () => {
    const m = mountModal()
    await openAndFlush(m)

    const pricingSec = m.host.querySelector<HTMLElement>('[data-testid="proj-pricing-section"]')!
    expect(pricingSec.textContent).toContain('尚未选择客户环节')

    await pickMultiSelectFirst(pricingSec, '标注验收')

    expect(pricingSec.textContent).toContain('客户环节 1 · 标注验收')
    expect(pricingSec.textContent).toContain('1 条报价行')
    const pricingTbl = pricingSec.querySelector('[data-testid="proj-pricing-table"]')
    expect(pricingTbl).not.toBeNull()
    expect(pricingTbl?.textContent).toContain('承接单价（AR）')
    // 初始零条执行明细 (可选拆分)
    const execTbl = pricingSec.querySelector('[data-testid="proj-exec-table"]')!
    expect(execTbl.textContent).toContain('暂无执行计价明细')

    // 增加计价行
    const addRowBtn = [...pricingSec.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('增加计价行'))!
    addRowBtn.click()
    await nextTick()
    expect(pricingSec.textContent).toContain('2 条报价行')

    // 删除计价行（至少保留 1 条）
    const delRowBtns = [...pricingSec.querySelectorAll<HTMLButtonElement>('[data-testid="proj-pricing-table"] button.text-down')]
    expect(delRowBtns.length).toBeGreaterThanOrEqual(1)
    delRowBtns[0]!.click()
    await nextTick()
    expect(pricingSec.textContent).toContain('1 条报价行')

    // 收起快捷拆分后仍能手动添加执行环节
    const quickToggle = pricingSec.querySelector<HTMLButtonElement>('[data-testid="quick-split-toggle"]')!
    quickToggle.click()
    await nextTick()
    const stageSel = pricingSec.querySelector<HTMLElement>('[data-testid="exec-stage-select"]')!
    const stageInp = stageSel.querySelector<HTMLInputElement>('.oas-inp')!
    stageInp.dispatchEvent(new FocusEvent('focus'))
    await nextTick()
    const stageOpt = [...(popOf(stageSel) ?? stageSel).querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.includes('标注'))!
    stageOpt.dispatchEvent(new MouseEvent('mousedown'))
    await nextTick()
    pricingSec.querySelector<HTMLButtonElement>('[data-testid="exec-manual-add-btn"]')!.click()
    await nextTick()
    expect(pricingSec.querySelector('[data-testid="proj-exec-table"]')?.textContent).toContain('标注')

    // 同一执行环节增加第二条明细
    const addDetailBtn = [...pricingSec.querySelectorAll<HTMLButtonElement>('[data-testid="proj-exec-table"] button')]
      .find((b) => b.textContent?.includes('明细'))!
    addDetailBtn.click()
    await nextTick()
    expect(pricingSec.querySelectorAll('[data-testid="proj-exec-table"] button.text-down').length).toBe(2)

    m.unmount()
  })

  it('空提交时收起卡头显示红点错项数，自动展开首错分组并聚焦，底栏展示首错摘要且不弹 toast', async () => {
    const m = mountModal()
    await openAndFlush(m)

    // 先手动收起「立项与客户」分组
    const baseCard = getCardByTitle(m.host, '立项与客户')!
    const baseHeader = baseCard.querySelector<HTMLElement>('[role="button"]')!
    baseHeader.click()
    await nextTick()
    expect(baseHeader.getAttribute('aria-expanded')).toBe('false')

    // 手动收起「内部团队」分组，验证收起态错项红标
    const teamCard = getCardByTitle(m.host, '内部团队')!
    const teamHeader = teamCard.querySelector<HTMLElement>('[role="button"]')!
    teamHeader.click()
    await nextTick()
    expect(teamHeader.getAttribute('aria-expanded')).toBe('false')

    const createBtn = [...m.host.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('创建项目'))!
    createBtn.click()
    await nextTick()
    await nextTick()

    // 前端校验不弹 toast
    expect(toasts.length).toBe(0)
    // 首错分组自动展开
    expect(baseHeader.getAttribute('aria-expanded')).toBe('true')
    // 其他仍收起且含错的分组展示红点错项计数
    expect(teamHeader.textContent).toContain('错')
    expect(teamCard.getAttribute('data-has-error')).toBe('true')

    // 字段下方红字
    expect(getFieldByLabel(m.host, '项目名称')?.getAttribute('data-error')).toBe('true')
    expect(getFieldByLabel(m.host, '客户')?.getAttribute('data-error')).toBe('true')
    expect(m.host.textContent).toContain('请填写：')
    expect(PROJECTS.length).toBe(projectsBefore)
    expect(m.onSaved).not.toHaveBeenCalled()

    // 输入项目名称后即时清除对应字段错误
    const nameInp = getFieldByLabel(m.host, '项目名称')!.querySelector<HTMLInputElement>('input.inp')!
    nameInp.value = 'T03-语音质检一期'
    nameInp.dispatchEvent(new Event('input'))
    await nextTick()
    expect(getFieldByLabel(m.host, '项目名称')?.getAttribute('data-error')).toBeNull()

    m.unmount()
  })

  it('客户撞名阻断（BR-PRO-9）: 字段红字 + 底栏摘要 + 不弹重复 toast + 阻断提交', async () => {
    const cust = CUSTOMERS[0]!
    const m = mountModal()
    await openAndFlush(m)

    const nameField = getFieldByLabel(m.host, '项目名称')!
    const nameInp = nameField.querySelector<HTMLInputElement>('input.inp')!
    nameInp.value = `${cust.name}-语音项目`
    nameInp.dispatchEvent(new Event('input'))
    await nextTick()

    expect(nameField.getAttribute('data-error')).toBe('true')
    expect(nameField.querySelector('.oa-field-error')?.textContent).toBeTruthy()

    await pickOaSelect(getFieldByLabel(m.host, '客户')!, cust.short)
    await pickMultiSelectFirst(getFieldByLabel(m.host, '项目负责人')!)
    expect(getFieldByLabel(m.host, '商务负责人')!.textContent).toContain('沈枭雄')

    const pricingSec = m.host.querySelector<HTMLElement>('[data-testid="proj-pricing-section"]')!
    await pickMultiSelectFirst(pricingSec, '采集交付')
    for (const sel of [...pricingSec.querySelectorAll<HTMLElement>('.oas')]) {
      const inp = sel.querySelector<HTMLInputElement>('.oas-inp')!
      inp.dispatchEvent(new FocusEvent('focus'))
      await nextTick()
      const nonEmptyOpt = [...(popOf(sel) ?? sel).querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.trim())
      nonEmptyOpt?.dispatchEvent(new MouseEvent('mousedown'))
      await nextTick()
    }

    const createBtn = [...m.host.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('创建项目'))!
    createBtn.click()
    await nextTick()

    expect(m.onSaved).not.toHaveBeenCalled()
    expect(PROJECTS.length).toBe(projectsBefore)
    expect(toasts.length).toBe(0)
    expect(m.host.textContent).toContain(nameField.querySelector('.oa-field-error')!.textContent!)

    m.unmount()
  })

  it('dirty 判脏确认与 busy 锁关 + 成功 submitWithToast', async () => {
    const m = mountModal()
    await openAndFlush(m)

    const nameInp = getFieldByLabel(m.host, '项目名称')!.querySelector<HTMLInputElement>('input.inp')!
    nameInp.value = '未保存项目'
    nameInp.dispatchEvent(new Event('input'))
    await nextTick()

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await nextTick()
    expect(document.querySelector('[role="alertdialog"]')).not.toBeNull()
    expect(m.onClose).not.toHaveBeenCalled()

    const keepBtn = [...document.querySelectorAll<HTMLButtonElement>('[role="alertdialog"] button')]
      .find((b) => !b.textContent?.includes('放弃'))!
    keepBtn.click()
    await nextTick()

    let resolveCreate!: () => void
    const createSpy = vi.spyOn(projectsData, 'createProject').mockImplementation(() => new Promise((resolve) => {
      resolveCreate = () => resolve({} as Awaited<ReturnType<typeof projectsData.createProject>>)
    }))

    nameInp.value = 'T03-挂起测试项目'
    nameInp.dispatchEvent(new Event('input'))
    await pickOaSelect(getFieldByLabel(m.host, '客户')!, CUSTOMERS[0]!.short)
    await pickMultiSelectFirst(getFieldByLabel(m.host, '项目负责人')!)
    expect(getFieldByLabel(m.host, '商务负责人')!.textContent).toContain('沈枭雄')

    const pricingSec = m.host.querySelector<HTMLElement>('[data-testid="proj-pricing-section"]')!
    await pickMultiSelectFirst(pricingSec, '采集交付')
    for (const sel of [...pricingSec.querySelectorAll<HTMLElement>('.oas')]) {
      const inp = sel.querySelector<HTMLInputElement>('.oas-inp')!
      inp.dispatchEvent(new FocusEvent('focus'))
      await nextTick()
      const nonEmptyOpt = [...(popOf(sel) ?? sel).querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.trim())
      nonEmptyOpt?.dispatchEvent(new MouseEvent('mousedown'))
      await nextTick()
    }

    const createBtn = [...m.host.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('创建项目'))!
    createBtn.click()
    await nextTick()
    expect(createSpy).toHaveBeenCalledTimes(1)
    expect(createBtn.disabled).toBe(true)

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await nextTick()
    expect(document.querySelector('[role="alertdialog"]')).toBeNull()
    expect(m.onClose).not.toHaveBeenCalled()

    resolveCreate()
    await nextTick()
    await nextTick()
    expect(m.onSaved).toHaveBeenCalledTimes(1)
    expect(toasts.some((t) => t.msg === '项目已创建')).toBe(true)

    m.unmount()
  })
})
