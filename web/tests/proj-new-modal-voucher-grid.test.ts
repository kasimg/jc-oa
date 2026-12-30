// @vitest-environment jsdom
// 工单 04 · ProjNewModal 迁入 2 列凭证栅格（三段范围划分 + 差异化控件 + 动态计价子表）行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import ProjNewModal from '@/components/ProjNewModal.vue'
import { CUSTOMERS } from '@/data/customers'
import { PERSON_ACCOUNTS } from '@/data/personSource'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS } from '@/data/projects'
import * as projectsData from '@/data/projects'
import { toast } from '@/stores/toast'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('@/stores/toast', async () => {
  const actual = await vi.importActual<typeof import('@/stores/toast')>('@/stores/toast')
  return {
    ...actual,
    toast: vi.fn(),
  }
})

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
  // v-oa-tip 是主站全局指令，组件挂载时注册空实现以免警告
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

function getCellByLabel(host: HTMLElement, label: string): HTMLElement | undefined {
  return [...host.querySelectorAll<HTMLElement>('.oa-vcell')]
    .find((c) => c.querySelector('.oa-vcell-lbl')?.textContent?.replace('*', '').trim() === label)
}

async function pickOaSelect(cell: HTMLElement, matchText: string): Promise<void> {
  const inp = cell.querySelector<HTMLInputElement>('.oas-inp')!
  inp.dispatchEvent(new FocusEvent('focus'))
  await nextTick()
  const opt = [...cell.querySelectorAll<HTMLElement>('.oa-opt')]
    .find((o) => o.textContent?.includes(matchText))
  expect(opt, `未找到选项: ${matchText}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown'))
  await nextTick()
}

async function pickMultiSelectFirst(cell: HTMLElement, matchText?: string): Promise<string> {
  const inp = cell.querySelector<HTMLInputElement>('.ppk-inp')!
  inp.dispatchEvent(new FocusEvent('focus'))
  await nextTick()
  const opts = [...cell.querySelectorAll<HTMLElement>('.oa-opt')]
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
  vi.clearAllMocks()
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
      employeeId: 'e-t04-1',
      empName: '沈枭雄',
      departmentId: 'd-1',
      departmentName: '交付部',
      userId: 'u-t04-1',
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
    { id: 'CS-T04-A', name: '标注验收', stages: ['标注', '质检'], sortNo: 1 },
    { id: 'CS-T04-B', name: '采集交付', stages: ['采集'], sortNo: 2 },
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

describe('ProjNewModal 凭证栅格结构与差异化控件', () => {
  it('基础信息 11 个字段收敛进单张 2 列凭证栅格，3 条子标题行分段，无 fieldset', async () => {
    const m = mountModal()
    await openAndFlush(m)

    const grids = m.host.querySelectorAll('.oa-vgrid')
    expect(grids.length).toBe(1)
    expect(grids[0]!.classList.contains('oa-vgrid-2')).toBe(true)

    const secs = [...grids[0]!.querySelectorAll('.oa-vsec .oa-vsec-title')]
      .map((el) => el.textContent?.trim())
    expect(secs).toEqual(['立项与客户', '内部团队', '排期与质量'])

    expect(grids[0]!.querySelectorAll('.oa-vcell').length).toBe(11)
    expect(m.host.querySelectorAll('fieldset').length).toBe(0)

    // 下方动态子表是独立于凭证栅格之外的区块
    const pricingSec = m.host.querySelector('[data-testid="proj-pricing-section"]')
    expect(pricingSec).not.toBeNull()
    expect(grids[0]!.contains(pricingSec!)).toBe(false)

    m.unmount()
  })

  it('字段控件按语义差异化呈现: 编号只读等宽、客户 search 图标、多选胶囊、准确率 % 后缀右对齐等宽', async () => {
    const m = mountModal()
    await openAndFlush(m)

    const codeCell = getCellByLabel(m.host, '项目编号')!
    expect(codeCell.classList.contains('is-readonly')).toBe(true)
    expect(codeCell.classList.contains('is-mono')).toBe(true)
    expect(codeCell.textContent).toContain('创建时自动生成')

    const custCell = getCellByLabel(m.host, '客户')!
    const custInp = custCell.querySelector<HTMLInputElement>('.oas-inp')!
    custInp.dispatchEvent(new FocusEvent('focus'))
    await nextTick()
    const custIcon = custCell.querySelector('.oas-chev')!
    // 非 chevron 图标展开时不翻转
    expect(custIcon.classList.contains('flip')).toBe(false)
    custInp.dispatchEvent(new FocusEvent('blur'))
    await nextTick()

    for (const lbl of ['客户对接人', '项目负责人', '商务负责人', '项目助理', '项目标签']) {
      const cell = getCellByLabel(m.host, lbl)
      expect(cell, `缺少单元格 ${lbl}`).toBeTruthy()
      expect(cell!.querySelector('.ppk'), `${lbl} 应使用多选胶囊 MultiSelect`).not.toBeNull()
    }

    const accCell = getCellByLabel(m.host, '要求准确率')!
    expect(accCell.querySelector('.oanf-suf')?.textContent).toBe('%')
    const accInp = accCell.querySelector<HTMLInputElement>('.oanf-inp')!
    expect(accInp.classList.contains('tabular-nums')).toBe(true)
    expect(accInp.classList.contains('text-right')).toBe(true)

    m.unmount()
  })
})

describe('ProjNewModal 动态计价子表与提交流程闭环', () => {
  it('选择客户环节生成计价块，增删计价行与执行环节明细交互正常', async () => {
    const m = mountModal()
    await openAndFlush(m)

    const pricingSec = m.host.querySelector<HTMLElement>('[data-testid="proj-pricing-section"]')!
    expect(pricingSec.textContent).toContain('尚未选择客户环节')

    const stageInp = pricingSec.querySelector<HTMLInputElement>('.ppk-inp')!
    stageInp.dispatchEvent(new FocusEvent('focus'))
    await nextTick()
    const opt = [...pricingSec.querySelectorAll<HTMLElement>('.oa-opt')]
      .find((o) => o.textContent?.includes('标注验收'))!
    opt.dispatchEvent(new MouseEvent('mousedown'))
    await nextTick()
    stageInp.dispatchEvent(new FocusEvent('blur'))
    await nextTick()

    expect(pricingSec.textContent).toContain('客户环节 1 · 标注验收')
    expect(pricingSec.textContent).toContain('1 条计价行')

    // 增加计价行
    const addRowBtn = [...pricingSec.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('增加计价行'))!
    addRowBtn.click()
    await nextTick()
    expect(pricingSec.textContent).toContain('2 条计价行')

    // 删除计价行（至少保留 1 条）
    const delRowBtns = [...pricingSec.querySelectorAll<HTMLButtonElement>('button.text-down')]
    expect(delRowBtns.length).toBeGreaterThanOrEqual(1)
    delRowBtns[0]!.click()
    await nextTick()
    expect(pricingSec.textContent).toContain('1 条计价行')

    // 执行环节增加明细
    const addDetailBtn = [...pricingSec.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('明细'))!
    expect(pricingSec.textContent).not.toContain('执行计价明细 2')
    addDetailBtn.click()
    await nextTick()
    expect(pricingSec.textContent).toContain('执行计价明细 2')

    m.unmount()
  })

  it('空提交触发格内报错胶囊 + 提示文案且不落库', async () => {
    const m = mountModal()
    await openAndFlush(m)

    const createBtn = [...m.host.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('创建项目'))!
    createBtn.click()
    await nextTick()

    expect(getCellByLabel(m.host, '项目名称')?.classList.contains('is-error')).toBe(true)
    expect(getCellByLabel(m.host, '客户')?.classList.contains('is-error')).toBe(true)
    expect(getCellByLabel(m.host, '项目负责人')?.classList.contains('is-error')).toBe(true)
    expect(getCellByLabel(m.host, '商务负责人')?.classList.contains('is-error')).toBe(true)
    expect(m.host.textContent).toContain('请填写：')
    expect(PROJECTS.length).toBe(projectsBefore)
    expect(m.onSaved).not.toHaveBeenCalled()

    // 输入项目名称后即时清除对应格错误
    const nameInp = getCellByLabel(m.host, '项目名称')!.querySelector<HTMLInputElement>('input.inp')!
    nameInp.value = 'T04-语音质检一期'
    nameInp.dispatchEvent(new Event('input'))
    await nextTick()
    expect(getCellByLabel(m.host, '项目名称')?.classList.contains('is-error')).toBe(false)

    m.unmount()
  })

  it('客户撞名阻断（BR-PRO-9）: 格内红框报错并阻断提交', async () => {
    const cust = CUSTOMERS[0]!
    const m = mountModal()
    await openAndFlush(m)

    const nameCell = getCellByLabel(m.host, '项目名称')!
    const nameInp = nameCell.querySelector<HTMLInputElement>('input.inp')!
    nameInp.value = `${cust.name}-语音项目`
    nameInp.dispatchEvent(new Event('input'))
    await nextTick()

    expect(nameCell.classList.contains('is-error')).toBe(true)
    expect(nameCell.querySelector('.oa-vcell-err')?.textContent).toBeTruthy()

    // 填齐其余必填 + 客户环节与计价行后仍被 BR-PRO-9 拦住
    await pickOaSelect(getCellByLabel(m.host, '客户')!, cust.short)
    await pickMultiSelectFirst(getCellByLabel(m.host, '项目负责人')!)
    expect(getCellByLabel(m.host, '商务负责人')!.textContent).toContain('沈枭雄')

    const pricingSec = m.host.querySelector<HTMLElement>('[data-testid="proj-pricing-section"]')!
    await pickMultiSelectFirst(pricingSec, '采集交付')
    const selects = [...pricingSec.querySelectorAll<HTMLElement>('.oas')]
    for (const sel of selects) {
      const inp = sel.querySelector<HTMLInputElement>('.oas-inp')!
      inp.dispatchEvent(new FocusEvent('focus'))
      await nextTick()
      const nonEmptyOpt = [...sel.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.trim())
      nonEmptyOpt?.dispatchEvent(new MouseEvent('mousedown'))
      await nextTick()
    }

    const createBtn = [...m.host.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('创建项目'))!
    createBtn.click()
    await nextTick()

    expect(m.onSaved).not.toHaveBeenCalled()
    expect(PROJECTS.length).toBe(projectsBefore)
    expect(vi.mocked(toast)).toHaveBeenCalled()

    m.unmount()
  })

  it('dirty 判脏确认与 busy 锁关', async () => {
    const m = mountModal()
    await openAndFlush(m)

    // 修改项目名称后按 Esc → 弹放弃修改确认框
    const nameInp = getCellByLabel(m.host, '项目名称')!.querySelector<HTMLInputElement>('input.inp')!
    nameInp.value = '未保存项目'
    nameInp.dispatchEvent(new Event('input'))
    await nextTick()

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await nextTick()
    expect(document.querySelector('[role="alertdialog"]')).not.toBeNull()
    expect(m.onClose).not.toHaveBeenCalled()

    // 取消放弃确认框
    const keepBtn = [...document.querySelectorAll<HTMLButtonElement>('[role="alertdialog"] button')]
      .find((b) => !b.textContent?.includes('放弃'))!
    keepBtn.click()
    await nextTick()

    // 模拟提交挂起 → busy 锁关，按钮禁用且 Esc 不关
    let resolveCreate!: () => void
    const createSpy = vi.spyOn(projectsData, 'createProject').mockImplementation(() => new Promise((resolve) => {
      resolveCreate = () => resolve({} as Awaited<ReturnType<typeof projectsData.createProject>>)
    }))

    nameInp.value = 'T04-挂起测试项目'
    nameInp.dispatchEvent(new Event('input'))
    await pickOaSelect(getCellByLabel(m.host, '客户')!, CUSTOMERS[0]!.short)
    await pickMultiSelectFirst(getCellByLabel(m.host, '项目负责人')!)
    expect(getCellByLabel(m.host, '商务负责人')!.textContent).toContain('沈枭雄')

    const pricingSec = m.host.querySelector<HTMLElement>('[data-testid="proj-pricing-section"]')!
    await pickMultiSelectFirst(pricingSec, '采集交付')
    for (const sel of [...pricingSec.querySelectorAll<HTMLElement>('.oas')]) {
      const inp = sel.querySelector<HTMLInputElement>('.oas-inp')!
      inp.dispatchEvent(new FocusEvent('focus'))
      await nextTick()
      const nonEmptyOpt = [...sel.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => o.textContent?.trim())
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

    // 提交完成 → 弹成功回执并触发 saved
    resolveCreate()
    await nextTick()
    await nextTick()
    expect(m.onSaved).toHaveBeenCalledTimes(1)
    expect(vi.mocked(toast)).toHaveBeenCalledWith('项目已创建')

    m.unmount()
  })
})
