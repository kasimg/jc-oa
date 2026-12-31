// @vitest-environment jsdom
// 刀5 表单改版·领用明细行 + 请假 range 一行 (2026-11-15 拍板, 例子表 3.1):
// ① ApprovalLinesField: qty 默认 1 / 增删行 / asset 子格候选 = 台账「闲置」收紧;
// ② ApprovalApplyModal 领用型: 旧资产下拉不出、明细行走模板 lines 控件、行值提交
//    ext.lines、qty<1 与未填行前置拦不发请求;
// ③ ApprovalLeaveFields: 起止 OaRangeField 一行 (kind=date 首用) + 半天档承接 range 值
//    (改起日驱动试算) + range 双绑回写父态。createApp 直挂, mock @/api/http。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import ApprovalLeaveFields from '@/components/ApprovalLeaveFields.vue'
import ApprovalLinesField from '@/components/ApprovalLinesField.vue'
import { get, post } from '@/api/http'
import { APPROVAL_TEMPLATES } from '@/data/approvalCustom'
import { ASSET_ITEMS, ASSET_LOGS } from '@/data/assetStore'
import type { AssetItem } from '@/data/assets'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const ISSUE_CHILDREN = [
  { t: 'asset', name: '资产', required: true },
  { t: 'number', name: '数量', required: true },
]

/** 领用预设模板行 (V267 形状; 名称照企微「物品领用」) */
const ISSUE_ROW = {
  id: '40', formType: 40, name: '物品领用', remark: '', enabled: true,
  controls: ['lines'],
  meta: { lines: { name: '领用明细', required: true, hint: '', content: '', children: ISSUE_CHILDREN } },
  component: 'assetIssue', preset: true, fields: [], controlsFirst: false,
  launchable: true, retired: false, endRequired: false,
}

let app: App | null = null
let host: HTMLElement

/** 领用型 40 启用定义 (单 approver 节点 members, 无自选 → 手选链不出, 提交闸只剩 buildExt) */
const ISSUE_DEF = {
  id: 'd40', formType: 40, name: '资产领用默认审批', tree: JSON.stringify(
    [{ kind: 'approver', mode: 'sequence', source: 'members', userIds: ['7'] }]),
  dedupMode: 0, emptyNodeMode: 0, enabled: true,
}

function stubGet(): void {
  getMock.mockImplementation((path: string) =>
    Promise.resolve(ok(path.startsWith('/approval/customtype')
      ? { rows: [ISSUE_ROW], hiddenColumns: {} }
      : path.startsWith('/approval/flowdef')
      ? { rows: { def: path.includes('formType=40') ? ISSUE_DEF : null }, hiddenColumns: {} }
      : path.startsWith('/assetItems')
      ? { rows: SEEDED_ITEMS, hiddenColumns: {} }
      : path.startsWith('/assetLogs')
      ? { rows: SEEDED_LOGS, hiddenColumns: {} }
      : path.startsWith('/attendance/self/leave-estimate')
      ? { rows: { hours: '7.5', days: '1', minutes: 450, naturalDays: 1, restDays: 0, hasGroup: true }, hiddenColumns: {} }
      : { rows: [], hiddenColumns: {} })))
}

/** 台账注入行 (弹窗 open 即拉 ensureAssetBoot 整组覆写 —— stub 回同形状, 注入才不被清) */
const SEEDED_ITEMS = [
  { id: 'AST-IDLE-1', name: '闲置笔记本' },
  { id: 'AST-IDLE-2', name: '闲置显示器' },
  { id: 'AST-USED-1', name: '在用投影仪' },
]
const SEEDED_LOGS = [
  { id: 'AL9', assetId: 'AST-USED-1', kind: '领用', who: '张三', at: '2026-11-01', note: '' },
]

function seedAssets(): void {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length)
  ASSET_LOGS.splice(0, ASSET_LOGS.length)
  ASSET_ITEMS.push(...SEEDED_ITEMS.map((r) => ({ ...r }) as AssetItem))
  ASSET_LOGS.push(...SEELED())
}

function SEELED(): never[] {
  return SEEDED_LOGS.map((r) => ({ ...r })) as never[]
}

/** 挂载明细行编辑器 (领用形状), 回传行值串收集器 */
function mountLines(): { changes: string[] } {
  const changes: string[] = []
  app = createApp({
    render: () => h(ApprovalLinesField, {
      name: '领用明细',
      children: ISSUE_CHILDREN,
      value: '',
      onChange: (v: string) => { changes.push(v) },
    }),
  })
  app.mount(host)
  return { changes }
}

/** 挂载发起弹窗 (领用预设行已在 APPROVAL_TEMPLATES 缓存) */
function mountModal(): { state: { open: boolean } } {
  const state = reactive({ open: false })
  app = createApp({
    render: () => h(ApprovalApplyModal, {
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(host)
  return { state }
}

function popOf(box: Element | null | undefined): Element | null {
  const id = box?.getAttribute('aria-controls')
  return id ? document.getElementById(id) : null
}

async function pickDate(combo: HTMLElement | null | undefined, ymd: string): Promise<void> {
  expect(combo, '未找到日期选择框').toBeTruthy()
  combo!.click()
  await nextTick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  expect(pop, '日期弹层未打开').toBeTruthy()
  for (let i = 0; i < 48; i += 1) {
    const dayBtn = pop!.querySelector<HTMLButtonElement>(`[data-date="${ymd}"]`)
    if (dayBtn) {
      dayBtn.click()
      await nextTick()
      return
    }
    const cells = pop!.querySelectorAll<HTMLButtonElement>('[data-date]')
    const curYm = (cells[15] ?? cells[0])?.getAttribute('data-date')?.slice(0, 7) ?? ''
    const navBtn = pop!.querySelector<HTMLButtonElement>(
      ymd.slice(0, 7) > curYm ? 'button[aria-label="下个月"]' : 'button[aria-label="上个月"]',
    )
    if (!navBtn) break
    navBtn.click()
    await nextTick()
  }
  throw new Error(`未在日历弹层中找到日期 ${ymd}`)
}

/** 类型下拉选「物品领用」(D7 无来源前缀) */
async function pickAssetIssue(): Promise<void> {
  const box = host.querySelector('.oas')
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const opt = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])]
    .find((o) => (o.textContent ?? '').trim() === '物品领用')
  opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await nextTick()
}

/** 填申请事由与开始日期 (领用型起止两栏照旧, 开始日期预检必填) */
async function fillReason(): Promise<void> {
  const reason = host.querySelector('textarea')
  if (reason) {
    reason.value = '新员工入职领用'
    reason.dispatchEvent(new Event('input'))
  }
  const startCombo = host.querySelector<HTMLElement>('[role="combobox"]')
  if (startCombo) await pickDate(startCombo, '2026-11-15')
  await nextTick()
}

/** 点提交审批单 */
async function clickSubmit(): Promise<void> {
  const btn = [...host.querySelectorAll('button')]
    .find((b) => (b.textContent ?? '').includes('提交审批单'))
  btn?.click()
  await vi.advanceTimersByTimeAsync(350)
}

const settle = (): Promise<unknown> => vi.advanceTimersByTimeAsync(350)

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  postMock.mockReset()
  stubGet()
  seedAssets()
  Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  APPROVAL_TEMPLATES['40'] = {
    ...ISSUE_ROW,
    meta: { lines: { ...ISSUE_ROW.meta.lines, children: ISSUE_CHILDREN.map((c) => ({ ...c })) } },
  } as typeof ISSUE_ROW
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('领用明细行 (ApprovalLinesField)', () => {
  it('新行数量默认 1', async () => {
    mountLines()
    await nextTick()
    const qtyInputs = [...host.querySelectorAll('input[type="number"]')]
    expect(qtyInputs).toHaveLength(1)
    expect((qtyInputs[0] as HTMLInputElement).value).toBe('1')
  })

  it('添加一行也默认 1; 只剩一行时删除钮禁用 (至少保留一行)', async () => {
    mountLines()
    await nextTick()
    const addBtn = [...host.querySelectorAll('button')].find((b) => b.textContent?.includes('添加一行'))
    addBtn?.click()
    await nextTick()
    expect([...host.querySelectorAll('input[type="number"]')].map((i) => (i as HTMLInputElement).value))
      .toEqual(['1', '1'])
    const delBtns = [...host.querySelectorAll('button')].filter((b) => (b.title ?? '').includes('删除本行'))
    delBtns[0]?.click()
    await nextTick()
    expect([...host.querySelectorAll('input[type="number"]')]).toHaveLength(1)
    const last = [...host.querySelectorAll('button')].find((b) => (b.title ?? '').includes('至少保留一行'))
    expect(last?.disabled).toBe(true)
  })

  it('资产子格候选只出台账「闲置」行 (领用型 allowedFrom 收紧)', async () => {
    mountLines()
    await nextTick()
    // 行内资产格 = 第二个 .oas (第一个无; LinesField 单挂无类型下拉, 首个 .oas 即资产格)
    const box = host.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const pageText = popOf(box)?.textContent ?? ''
    expect(pageText).toContain('AST-IDLE-1')
    expect(pageText).toContain('AST-IDLE-2')
    expect(pageText).not.toContain('AST-USED-1')
  })

  it('同型两列 text: 列头缺名折默认名 (不露 text#2), 行内两格各自独立填写', async () => {
    const changes: string[] = []
    app = createApp({
      render: () => h(ApprovalLinesField, {
        name: '费用明细',
        children: [
          { t: 'text', name: '', required: false },
          { t: 'text#2', name: '', required: false },
        ],
        value: '',
        onChange: (v: string) => { changes.push(v) },
      }),
    })
    app.mount(host)
    await nextTick()
    expect((host.textContent ?? '').match(/单行输入/g), '两列各显默认名').toHaveLength(2)
    expect(host.textContent).not.toContain('text#2')
    const inputs = [...host.querySelectorAll<HTMLInputElement>('input.inp')]
    expect(inputs).toHaveLength(2)
    inputs[0].value = '甲'
    inputs[0].dispatchEvent(new Event('input'))
    await nextTick()
    inputs[1].value = '乙'
    inputs[1].dispatchEvent(new Event('input'))
    await nextTick()
    expect(JSON.parse(changes.at(-1) ?? '[]')).toEqual([{ text: '甲', 'text#2': '乙' }])
  })
})

describe('发起弹窗·领用型 (模板 lines 控件渲染)', () => {
  it('选 40 出领用明细控件, 旧资产下拉不出; 未填行提交被前置拦不发请求', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(60)
    await pickAssetIssue()
    await fillReason()

    // 明细行控件在 (列头 资产/数量), 旧四型「（选择资产编号）」下拉不出
    expect(host.textContent).toContain('数量')
    expect(host.textContent).not.toContain('（选择资产编号）')

    // 行未选资产 (asset 格空): 提交 → 行内必填前置闸, 不发请求
    await clickSubmit()
    expect(postMock.mock.calls.filter((c) => String(c[0]).includes('/approval/form/apply'))).toHaveLength(0)
  })

  it('填一行资产与数量: 提交载荷 ext.lines 带 asset/number 行', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(60)
    await pickAssetIssue()
    await fillReason()

    // 行资产格: 弹窗内第一个行内下拉 (类型下拉已收起; 领用型不出其他 OaSelect 前置件)
    const cell = [...host.querySelectorAll('.oas')].at(-1)
    cell?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const opt = [...(popOf(cell)?.querySelectorAll('.oa-opt') ?? [])]
      .find((o) => (o.textContent ?? '').includes('AST-IDLE-1'))
    opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()

    postMock.mockImplementationOnce(() => Promise.resolve(ok({ form: { id: '501' } })))
    await clickSubmit()
    const call = postMock.mock.calls.find((c) => String(c[0]).includes('/approval/form/apply'))
    expect(call).toBeTruthy()
    const ext = JSON.parse(String((call?.[1] as { ext: string }).ext))
    expect(ext.lines).toHaveLength(1)
    expect(ext.lines[0].rows[0].asset).toBe('AST-IDLE-1')
    expect(ext.lines[0].rows[0].number).toBe('1')
  })

  it('qty<1 前置拦: 数量清 0 提交不发请求', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(60)
    await pickAssetIssue()
    await fillReason()

    // 行资产格选值
    const cell = [...host.querySelectorAll('.oas')].at(-1)
    cell?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    const opt = [...document.querySelectorAll('.oa-opt')]
      .find((o) => (o.textContent ?? '').includes('AST-IDLE-1'))
    opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    // 数量清 0
    const qty = host.querySelector('input[type="number"]') as HTMLInputElement
    qty.value = '0'
    qty.dispatchEvent(new Event('input'))
    await nextTick()

    await clickSubmit()
    expect(postMock.mock.calls.filter((c) => String(c[0]).includes('/approval/form/apply'))).toHaveLength(0)
  })
})

describe('请假起止 range 一行 (ApprovalLeaveFields)', () => {
  const mountLeave = (): { state: { startDate: string, endDate: string } } => {
    const state = reactive({
      leaveType: 0, startSlot: 0, endSlot: 0, leaveHours: '',
      startDate: '2026-08-05', endDate: '2026-08-05',
    })
    app = createApp({
      render: () => h(ApprovalLeaveFields, {
        leaveType: state.leaveType,
        startSlot: state.startSlot,
        endSlot: state.endSlot,
        leaveHours: state.leaveHours,
        startDate: state.startDate,
        endDate: state.endDate,
        'onUpdate:startDate': (v: string) => { state.startDate = v },
        'onUpdate:endDate': (v: string) => { state.endDate = v },
        'onUpdate:over': () => {},
      }),
    })
    app.mount(host)
    return { state }
  }

  it('四行形态渲染 (2026-11-16 请假收敛: 类型/开始时间/结束时间/请假时长)', async () => {
    mountLeave()
    await nextTick()
    expect(host.textContent).toContain('请假类型')
    expect(host.textContent).toContain('开始时间')
    expect(host.textContent).toContain('结束时间')
    expect(host.textContent).toContain('请假时长')
    // 起与止各一个自绘日期触发框 (时段并入时间行, 不再另起「起止日期」块)
    expect(host.querySelectorAll('[role="combobox"]').length).toBe(2)
  })

  it('半天档承接 range 值: 改起止驱动试算请求带新日期', async () => {
    const { state } = mountLeave()
    await settle()
    state.startDate = '2026-08-07'
    state.endDate = '2026-08-10'
    await settle()
    const calls = getMock.mock.calls.map((c) => String(c[0])).filter((p) => p.includes('leave-estimate'))
    expect(calls.at(-1)).toContain('2026-08-07')
    expect(calls.at(-1)).toContain('2026-08-10')
  })

  it('range 双绑回写: 起日格输入新值父态跟随', async () => {
    const { state } = mountLeave()
    await nextTick()
    await pickDate(host.querySelector<HTMLElement>('[role="combobox"]'), '2026-08-09')
    expect(state.startDate).toBe('2026-08-09')
  })
})
