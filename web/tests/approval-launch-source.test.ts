// @vitest-environment jsdom
// 审批发起单源守卫 (2026-11-16 审批发起单源化切片 2; 计划例子表 3.1):
// ① 发起下拉选项集 ≡ 流程列表选项集 ≡ 中心列表筛选项集 (码与名逐项相等, 同一份 customtype 缓存折出);
// ② 停发/隐藏行 (apply_hidden=true → launchable=false) 不进发起清单, 但流程列表仍可见、类型名仍回显;
// ②b 退役行 (V279 retired=true) 不进流程设计清单 (designableTemplates) 与发起清单, 全量缓存/类型名仍回显;
// ③ 改名两表面同步 (mock 行注入非硬编码 name, 改缓存两处同变 —— 名称所见即所得);
// ④ 硬编码码表退役: src 全目录零 FORM_TYPE_OPTIONS / allFormTypeOptions 引用 (注释提及也算)。
// createApp 直挂 (仓内无 @vue/test-utils), mock @/api/http —— 照 approval-apply-custom-types 同族形态。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import ApprovalTemplateList from '@/components/ApprovalTemplateList.vue'
import { vOaTip } from '@/components/oaTip'
import { get, post } from '@/api/http'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES, createCustomType, designableTemplates, loadCustomTypes } from '@/data/approvalCustom'
import { endRequiredOf, formTypeLabel, launchTypeOptions, templatesOrdered } from '@/data/approval'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

/** 服务端 customtype 下发行 fixture (launchable/retired/endRequired = 服务端单源字段):
 *  1 录用可发起 / 10 外出停发 (launchable=false) / 11 出差改名「出差申请」/ 2001 自建可发起 /
 *  41 资产租借退役 (V279 retired=true) */
const ROWS = [
  { id: 'p1', formType: 1, name: '录用', enabled: true, controls: [], meta: {}, component: 'hire', preset: true, launchable: true, retired: false, endRequired: false },
  { id: 'p10', formType: 10, name: '外出', enabled: true, controls: [], meta: {}, component: 'outing', preset: true, launchable: false, retired: false, endRequired: false },
  { id: 'p11', formType: 11, name: '出差申请', enabled: true, controls: [], meta: {}, component: 'trip', preset: true, launchable: true, retired: false, endRequired: true, sort: 1 },
  { id: 'p41', formType: 41, name: '资产租借', enabled: true, controls: [], meta: {}, component: 'assetLoan', preset: true, launchable: false, retired: true, endRequired: false },
  { id: '9', formType: 2001, name: '合同会签', enabled: true, controls: ['amount'], meta: {}, component: null, preset: false, launchable: true, retired: false, endRequired: false },
]

let app: App | null = null
let host: HTMLElement

const clearCaches = (): void => {
  Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
}

function stubGet(): void {
  getMock.mockImplementation((path: string) => Promise.resolve(ok(
    path.startsWith('/approval/customtype') ? { rows: ROWS, hiddenColumns: {} } : { rows: [], hiddenColumns: {} })))
}

/** 挂组件到新宿主 (open 由 false 翻 true 驱动弹窗打开钩子; extra 供 initialType 等入口预选) */
function mount(component: Parameters<typeof h>[0], extra: Record<string, unknown> = {}): { state: { open: boolean } } {
  const state = reactive({ open: false })
  app = createApp({
    render: () => h(component, {
      ...extra,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.directive('oa-tip', vOaTip) // OaTable 模板内 v-oa-tip
  app.mount(host)
  return { state }
}

/** 类型下拉展开读词面后收起 (每次调用都是新鲜展开, 顺序 = 内置段在前 · 自定义段在后) */
async function dropdownWords(): Promise<string[]> {
  const box = host.querySelector('.oas')
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const popId = box?.getAttribute('aria-controls')
  const pop = popId ? document.getElementById(popId) : null
  const words = [...(pop?.querySelectorAll('.oa-opt') ?? [])].map((o) => (o.textContent ?? '').trim())
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  return words
}

beforeEach(async () => {
  getMock.mockReset()
  stubGet()
  clearCaches()
  // 走真实灌装路径 (customtype 读端点 → 双缓存), 不在测试里手灌缓存
  await loadCustomTypes()
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  clearCaches()
})

it.each([
  ['成功', ok({ rows: ROWS })],
  ['失败', { code: 'TEMPORARY_ERROR', message: '读取失败', data: null }],
])('新建成功后，先发出的读取迟到%s也不会让模板从设计列表消失', async (outcome, response) => {
  if (outcome === '成功') clearCaches() // 首次读列表时，原有模板同样必须显示
  let respond!: (value: unknown) => void
  getMock.mockReturnValueOnce(new Promise((resolve) => { respond = resolve }))
  const earlierRead = loadCustomTypes()
  const created = { ...ROWS[4], id: '10', formType: 2002, name: '新建验收模板' }
  vi.mocked(post).mockResolvedValueOnce(ok(created))
  await createCustomType(created.name, '')
  respond(response)
  await earlierRead
  mount(ApprovalTemplateList)
  expect(host.textContent).toContain('新建验收模板')
  expect(host.textContent).toContain('合同会签')
  getMock.mockResolvedValueOnce(ok({ rows: [{ ...created, name: '刷新后的模板' }] }))
  await loadCustomTypes()
  await nextTick()
  expect(host.textContent).toContain('刷新后的模板')
})

describe('同源性: 发起下拉 ≡ 流程列表 (码与名逐项相等)', () => {
  it('两者同出模板缓存: launchable 行为同一投影, 码/名逐项相等', () => {
    const launchRows = launchTypeOptions()
    const listRows = templatesOrdered()
    // 发起清单 = 流程列表的 launchable 子集 (同序, 码与名逐项相等)
    expect(launchRows).toEqual(
      listRows.filter((t) => t.launchable).map((t) => ({
        code: t.formType, label: t.name, endRequired: t.endRequired, custom: !t.preset,
      })))
    expect(launchRows.map((t) => [t.code, t.label])).toEqual([[11, '出差申请'], [1, '录用'], [2001, '合同会签']])
  })

  it('发起弹窗下拉词面 ≡ 同源投影 (只显示流程名, 无「内置 · / 自定义 ·」前缀 —— D7)', async () => {
    const { state } = mount(ApprovalApplyModal)
    state.open = true
    await nextTick()
    const words = await dropdownWords()
    expect(words).toEqual(
      launchTypeOptions().filter((t) => !t.custom).map((t) => t.label)
        .concat(launchTypeOptions().filter((t) => t.custom).map((t) => t.label)))
    expect(words).toContain('出差申请')
    expect(words).not.toContain('出差')
    expect(words.some((w) => w.includes('内置 ·') || w.includes('自定义 ·'))).toBe(false)
  })

  it('流程列表表面同吃行 name (含隐藏行; 设计器仍可维护外出)', async () => {
    mount(ApprovalTemplateList)
    await nextTick()
    expect(host.textContent).toContain('出差申请')
    expect(host.textContent).toContain('外出')
    expect(host.textContent).toContain('合同会签')
  })

  it('两表面 DOM 逐项相等: 流程列表里可发起行的名 (同序) == 发起下拉的名', async () => {
    mount(ApprovalTemplateList)
    await nextTick()
    // 模板名列 (首列); 行序 = templatesOrdered, 与发起下拉同源同序
    const listNames = [...host.querySelectorAll('tbody tr')]
      .map((tr) => (tr.querySelector('td')?.textContent ?? '').trim())
    const launchNames = launchTypeOptions().map((t) => t.label)
    expect(listNames.filter((n) => launchNames.includes(n))).toEqual(launchNames)
    // 隐藏行只在流程列表出现
    expect(listNames).toContain('外出')
  })
})

describe('停发/隐藏行: 不出现在发起清单, 但名称仍能回显', () => {
  it('launchable=false 行不进发起下拉, 类型名照常回显 (历史单一列不空白)', async () => {
    expect(launchTypeOptions().some((t) => t.code === 10)).toBe(false)
    expect(formTypeLabel(10)).toBe('外出')
    const { state } = mount(ApprovalApplyModal)
    state.open = true
    await nextTick()
    const words = await dropdownWords()
    expect(words.some((w) => w.includes('外出'))).toBe(false)
  })

  it('停用行 (enabled=false 且 launchable=false) 同理: 不发起、名可回显', async () => {
    APPROVAL_TEMPLATES['2001'] = { ...APPROVAL_TEMPLATES['2001']!, name: '合同会签（停用）', enabled: false, launchable: false }
    expect(launchTypeOptions().some((t) => t.code === 2001)).toBe(false)
    expect(formTypeLabel(2001)).toBe('合同会签（停用）')
  })
})

describe('退役行 (V279): 只藏可见清单, 历史名与提交口照旧', () => {
  it('loadCustomTypes 折 retired: 41 退役 true / 11 保留 false', () => {
    expect(APPROVAL_TEMPLATES['41']?.retired).toBe(true)
    expect(APPROVAL_TEMPLATES['11']?.retired).toBe(false)
  })

  it('designableTemplates 排除退役行; templatesOrdered 仍含 (历史名回显), 发起清单同排除', () => {
    expect(designableTemplates().map((t) => t.formType)).not.toContain(41)
    expect(templatesOrdered().map((t) => t.formType)).toContain(41)
    expect(formTypeLabel(41)).toBe('资产租借')
    expect(launchTypeOptions().some((t) => t.code === 41)).toBe(false)
  })

  it('流程设计清单不显示退役行', async () => {
    mount(ApprovalTemplateList)
    await nextTick()
    expect(host.textContent).toContain('外出') // 停发行仍可见 (对照: 藏的是退役不是停发)
    expect(host.textContent).not.toContain('资产租借')
  })

  it('模块入口显式预选退役型不被清空 (D10: 资产页 initialType=41 照旧发起)', async () => {
    const { state } = mount(ApprovalApplyModal, { initialType: 41 })
    state.open = true
    await nextTick()
    // 类型仍在 = 下拉补一行当前行名 (下拉清单本身仍不含退役型)
    expect(await dropdownWords()).toContain('资产租借')
  })
})

describe('改名两表面同步 (同一缓存行驱动)', () => {
  it('改行 name 后: 发起下拉与流程列表同步显示新名', async () => {
    const { state } = mount(ApprovalApplyModal)
    state.open = true
    await nextTick()
    // 先确认初始名
    expect((await dropdownWords())[0]).toBe('出差申请')
    // 模板管理改名 (回显行灌缓存)
    APPROVAL_TEMPLATES['11'] = { ...APPROVAL_TEMPLATES['11']!, name: '出差异动' }
    await nextTick()
    // 弹窗下拉同步 (面板重开取最新缓存)
    expect(await dropdownWords()).toContain('出差异动')
    app?.unmount()
    app = null
    host.remove()
    // 流程列表同步
    host = document.createElement('div')
    document.body.appendChild(host)
    mount(ApprovalTemplateList)
    await nextTick()
    expect(host.textContent).toContain('出差异动')
  })
})

describe('endRequired / 硬编码码表退役', () => {
  it('结束日期必填吃下发字段 (11 真 / 10 与纯自定义 false)', () => {
    expect(endRequiredOf(11)).toBe(true)
    expect(endRequiredOf(10)).toBe(false)
    expect(endRequiredOf(2001)).toBe(false)
  })

  it('src 全目录零 FORM_TYPE_OPTIONS / allFormTypeOptions 引用 (硬编码码表不得回潮)', () => {
    // jsdom 环境下 import.meta.url 非 file 协议, 用仓内既有相对路径读法 (cwd = web/)
    const files: string[] = []
    const walk = (dir: string): void => {
      for (const name of readdirSync(dir)) {
        const rel = join(dir, name).split(/[\\/]/).join('/')
        if (statSync(rel).isDirectory()) walk(rel)
        else if (name.endsWith('.ts') || name.endsWith('.vue')) files.push(rel)
      }
    }
    walk('src')
    const bad = files.filter((f) => {
      const text = readFileSync(f, 'utf8')
      return text.includes('FORM_TYPE_OPTIONS') || text.includes('allFormTypeOptions')
    })
    expect(bad).toEqual([])
  })
})
