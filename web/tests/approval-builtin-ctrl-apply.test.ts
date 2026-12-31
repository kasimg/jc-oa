// @vitest-environment jsdom
// 内置型自定义控件·发起页与详情回显 (2026-11-16 切片 3):
// ① 内置 11 出差模板配了 controls → 发起页渲染「同行人」; ② 内置 9 请假绑 leave 组件时
// customCtrlRenderList 头部注入的 leaveType 被拦 (顶层假种列不双轨);
// ③ 提交载荷 ext = 内置顶层时间键 (startTime/endTime, 时间三段式) 与 ctrls 快照合并共存;
// ④ 详情抽屉有快照自决: 存量旧内置单 (ext 无 ctrls) 不出控件块, 新单出。
// createApp 直挂, mock @/api/http —— 照 approval-apply-custom-types 同族形态。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import ApprovalAssetFields from '@/components/ApprovalAssetFields.vue'
import ApprovalDetailDrawer from '@/components/ApprovalDetailDrawer.vue'
import { get, post } from '@/api/http'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_TEMPLATES } from '@/data/approvalCustom'
import type { ApprovalCustomTypeRow } from '@/data/approvalCustom'
import { ATT_LEAVE_TYPES, LEAVE_CODES, LEAVE_UNITS, type LeaveTypeRow } from '@/data/leave'
import { PERSON_ACCOUNTS } from '@/data/personSource'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const TRIP_ROW: ApprovalCustomTypeRow = {
  id: 'p11', formType: 11, name: '出差', remark: '', enabled: true,
  controls: ['text'],
  meta: { text: { name: '同行人', required: false, hint: '', content: '' } },
  component: 'trip', preset: true, controlsFirst: false, launchable: true, retired: false, endRequired: true,
  fields: [
    { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: true, input: true },
    { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
    { key: 'duration', name: '外出时长', renameable: false, requiredLocked: false, input: false },
  ],
}

const LEAVE_ROW: ApprovalCustomTypeRow = {
  id: 'p9', formType: 9, name: '请假', remark: '', enabled: true,
  controls: ['text'],
  meta: { text: { name: '同行人', required: false, hint: '', content: '' } },
  component: 'leave', preset: true, controlsFirst: false, launchable: true, retired: false, endRequired: true,
  fields: [
    { key: 'leaveType', name: '请假类型', renameable: true, requiredLocked: false, input: true },
    { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: false, input: true },
    { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
  ],
}

/** v5 切片 C: 设计器把「请假类型」改名 + 勾必填 + 配填写提示 (leaveType 走 meta 设置) */
const LEAVE_SETTING_ROW: ApprovalCustomTypeRow = {
  ...LEAVE_ROW,
  id: 'p9s',
  meta: {
    ...LEAVE_ROW.meta,
    leaveType: { name: '假期名称', required: true, hint: '选择假期', content: '' },
  },
}

/** v5 切片 C: 资产维修 (43) 描述字段设置 —— 改名/勾必填/配提示 与 字段表 requiredLocked 并集 */
const ASSET_REPAIR_SETTING_ROW: ApprovalCustomTypeRow = {
  id: 'p43', formType: 43, name: '物品维修', remark: '', enabled: true,
  controls: [],
  meta: {
    vendor: { name: '维修商', required: true, hint: '填写承接门店', content: '' },
    fee: { name: '预计花费', required: false, hint: '待核准后补', content: '' },
    fault: { name: '异常现象', required: false, hint: '例如：无法开机', content: '' },
  },
  component: 'assetRepair', preset: true, controlsFirst: false, launchable: true, retired: false, endRequired: false,
  fields: [
    { key: 'asset', name: '资产', renameable: false, requiredLocked: true, input: true },
    { key: 'fault', name: '故障描述', renameable: true, requiredLocked: true, input: true },
    { key: 'sentOn', name: '送修日期', renameable: false, requiredLocked: true, input: true },
    { key: 'vendor', name: '送修厂商', renameable: true, requiredLocked: false, input: true },
    { key: 'fee', name: '费用预估', renameable: true, requiredLocked: false, input: true },
  ],
}

/** v5 切片 C: 资产归还 (42) 描述字段 —— 设计器勾必填 */
const ASSET_RETURN_SETTING_ROW: ApprovalCustomTypeRow = {
  id: 'p42', formType: 42, name: '资产归还', remark: '', enabled: true,
  controls: [],
  meta: { note: { name: '备注', required: true, hint: '留空即无说明', content: '' } },
  component: 'assetReturn', preset: true, controlsFirst: false, launchable: true, retired: false, endRequired: false,
  fields: [{ key: 'note', name: '归还说明', renameable: true, requiredLocked: false, input: true }],
}

let app: App | null = null
let host: HTMLElement
let templateRows: ApprovalCustomTypeRow[] = []

/** 假种字典读面桩 (切片2: 事假 = 小时档, 最小单位 60 分钟; get 兜底分支会返回空 rows) */
const PERSONAL_LEAVE_RAW: Record<string, unknown> = {
  code: 1, name: '事假', hasSalary: false, hasBalance: false, unit: 2, color: '',
  sortOrder: 10, isDefault: false, enabled: true, minMinutes: 60, ext: '',
}

function stubGet(): void {
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/approval/customtype')) return Promise.resolve(ok({ rows: templateRows, hiddenColumns: {} }))
    if (path.startsWith('/attendance/leave-types')) {
      return Promise.resolve(ok({ rows: { rows: [PERSONAL_LEAVE_RAW] }, hiddenColumns: {} }))
    }
    if (path.startsWith('/approval/flowdef')) return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
    if (path.startsWith('/approval/candidates')) {
      return Promise.resolve(ok({
        rows: [{ id: '7', displayName: '审批人甲', employeeId: '5', workStatus: 1 }],
        hiddenColumns: {},
      }))
    }
    if (path.startsWith('/attendance/self/leave-estimate')) {
      return Promise.resolve(ok({
        rows: { hours: '0', days: '0', minutes: 0, naturalDays: 1, restDays: 0, hasGroup: true },
        hiddenColumns: {},
      }))
    }
    if (path.startsWith('/approval/detail')) return Promise.resolve(ok(detailShell))
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
}

/** 详情桩 (默认 = 存量旧出差单 ext 无 ctrls; 新单用例覆写) */
let detailShell: { rows: Record<string, unknown>, hiddenColumns: Record<string, unknown> } = { rows: {}, hiddenColumns: {} }

function detailRow(ext: string): { rows: Record<string, unknown>, hiddenColumns: Record<string, unknown> } {
  return {
    rows: {
      form: {
        id: '501', formType: 11, formTypeText: '出差', status: 1, statusText: '审批中',
        applicantName: '张三', reason: '客户现场支持', startDate: '2026-11-20',
        endDate: '2026-11-22', ext, ccUserIds: [], attachments: '[]', createdAt: '2026-11-16 09:00:00',
      },
      steps: [],
    },
    hiddenColumns: {},
  }
}

/** 挂载组件 (单组件定义, vue/one-component-per-file); open 由 false 翻 true 驱动打开钩子 */
function mount(component: Parameters<typeof h>[0], props: Record<string, unknown>): { state: { open: boolean } } {
  const state = reactive({ open: false })
  app = createApp({
    render: () => h(component, {
      ...props,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(host)
  return { state }
}

/** 打开弹窗/抽屉并让打开钩子的异步拉取落地 */
async function openIt(state: { open: boolean }): Promise<void> {
  state.open = true
  await nextTick()
  await settle()
}

const settle = (): Promise<unknown> => vi.advanceTimersByTimeAsync(120)

const hasLabel = (t: string): boolean =>
  [...host.querySelectorAll('label')].some((l) => (l.textContent ?? '').includes(t))
const labelCount = (t: string): number =>
  [...host.querySelectorAll('label')].filter((l) => (l.textContent ?? '').includes(t)).length
/** 动态控件区文本输入 (按「同行人」标签所在行定位, 不锁灰字词面 —— 切片 B 灰字随必填/提示变) */
const ctrlTextInput = (): HTMLInputElement | undefined => {
  const label = [...host.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes('同行人'))
  return label?.parentElement?.querySelector('input') ?? undefined
}
/** 标签节点 (词面包含匹配; 星在 label 内的独立 span) */
const labelByText = (t: string): HTMLLabelElement | undefined =>
  [...host.querySelectorAll('label')].find((l) => (l.textContent ?? '').includes(t))
const starOn = (t: string): boolean => !!labelByText(t)?.querySelector('.text-down')
/** 标签所在块内的输入框 (input 或 textarea) */
const fieldByLabel = (t: string): HTMLInputElement | HTMLTextAreaElement | null =>
  labelByText(t)?.parentElement?.querySelector('input, textarea') ?? null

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

async function pickTime(combo: HTMLElement | null | undefined, hhmm: string): Promise<void> {
  const [hh, mm] = hhmm.split(':')
  expect(combo, '未找到时间选择框').toBeTruthy()
  combo!.click()
  await nextTick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  expect(pop, '时间弹层未打开').toBeTruthy()
  const hourBtn = pop!.querySelector<HTMLButtonElement>(`[data-hour="${hh}"]`)
  const minBtn = pop!.querySelector<HTMLButtonElement>(`[data-minute="${mm}"]`)
  expect(hourBtn, `未找到小时 ${hh}`).toBeTruthy()
  expect(minBtn, `未找到分钟 ${mm}`).toBeTruthy()
  hourBtn!.click()
  minBtn!.click()
  await nextTick()
  const confirmBtn = [...pop!.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => b.textContent?.trim() === '确定')
  expect(confirmBtn, '未找到确定按钮').toBeTruthy()
  confirmBtn!.click()
  await nextTick()
}

const dateCombos = (): HTMLElement[] =>
  [...host.querySelectorAll<HTMLElement>('[role="combobox"]')].filter((el) => el.querySelector('.lucide-calendar'))
const timeCombos = (): HTMLElement[] =>
  [...host.querySelectorAll<HTMLElement>('[role="combobox"]')].filter((el) => el.querySelector('.lucide-clock'))

/** 类型下拉点选指定词面 */
async function pickType(word: string): Promise<void> {
  const box = host.querySelector('.oas')
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const opt = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])].find((o) => (o.textContent ?? '').trim() === word)
  opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await nextTick()
}

/** 点开第 idx 个 OaSelect 并点中含词面的选项 */
async function pickOption(idx: number, word: string): Promise<void> {
  const box = host.querySelectorAll('.oas')[idx]
  box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await settle()
  const opt = [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])].find((o) => (o.textContent ?? '').includes(word))
  opt?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await nextTick()
}

function setInput(el: HTMLInputElement | HTMLTextAreaElement | undefined, value: string): void {
  if (!el) return
  el.value = value
  el.dispatchEvent(new Event('input', { bubbles: true }))
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  postMock.mockReset()
  templateRows = []
  detailShell = detailRow('{"place":"北京"}')
  stubGet()
  Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
  PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length)
  // 切片2: 假种单位字典 (事假 = 小时档, 最小单位 60 分钟) —— 发起页按单位分档
  const personal: LeaveTypeRow = {
    code: LEAVE_CODES.personal, name: '事假', hasSalary: false, hasBalance: false,
    unit: LEAVE_UNITS.hour, color: '', sortOrder: 10, isDefault: false, enabled: true,
    minMinutes: 60, ruleExt: '',
  }
  ATT_LEAVE_TYPES.splice(0, ATT_LEAVE_TYPES.length, personal)
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('发起弹窗 · 内置型模板配置的通用控件', () => {
  it('内置 11 出差模板配了文本控件: 选型后渲染「同行人」输入框', async () => {
    templateRows = [TRIP_ROW]
    const { state } = mount(ApprovalApplyModal, {})
    await openIt(state)
    await pickType('出差')
    expect(hasLabel('同行人')).toBe(true)
    expect(ctrlTextInput()).toBeTruthy()
  })

  it('内置 9 请假绑 leave 组件: 注入的假期类型控件被拦, 顶层请假类型仍只一处', async () => {
    templateRows = [LEAVE_ROW]
    const { state } = mount(ApprovalApplyModal, {})
    await openIt(state)
    await pickType('请假')
    // 模板真配的文本控件照常渲染 (动态区有内容才出)
    expect(hasLabel('同行人')).toBe(true)
    // customCtrlRenderList 头部注入的 leaveType 不得渲染 —— 顶层假种下拉是唯一一处
    expect(labelCount('请假类型')).toBe(1)
    expect(labelCount('假期类型')).toBe(0)
  })

  it('提交载荷 ext: 内置顶层时间键 startTime/endTime 与 ctrls 快照合并共存', async () => {
    templateRows = [TRIP_ROW]
    const { state } = mount(ApprovalApplyModal, {})
    await openIt(state)
    await pickType('出差')
    const dates = dateCombos()
    await pickDate(dates[0], '2026-11-20')
    await pickDate(dates[1], '2026-11-22')
    const times = timeCombos()
    await pickTime(times[0], '09:00')
    await pickTime(times[1], '12:00')
    setInput(ctrlTextInput(), '李四')
    setInput(host.querySelector('textarea') as HTMLTextAreaElement, '客户现场支持')
    // 手选审批链 (类型下拉之后第 2 个 OaSelect; 无流程定义 = 必须自选)
    await pickOption(1, '审批人甲')
    postMock.mockImplementationOnce(() => Promise.resolve(ok({ form: { id: '601' } })))
    ;(host.querySelector('button.primary') as HTMLButtonElement | null)?.click()
    await vi.advanceTimersByTimeAsync(350)
    const call = postMock.mock.calls.find((c) => String(c[0]).includes('/approval/form/apply'))
    expect(call).toBeTruthy()
    const ext = JSON.parse(String((call?.[1] as { ext: string }).ext)) as Record<string, unknown>
    expect(ext.startTime).toBe('09:00')
    expect(ext.endTime).toBe('12:00')
    expect(ext.ctrls).toEqual([{ k: 'text', v: '李四' }])
  })
})

describe('发起弹窗 · 事假日期+时刻自动时长 (计划档 §3.1 #13-#14)', () => {
  /** 打开弹窗选内置请假 → 事假, 填起止日期与两端时刻, 事由 + 手选审批链 */
  async function openPersonalLeave(times: [string, string]): Promise<void> {
    templateRows = [LEAVE_ROW]
    const { state } = mount(ApprovalApplyModal, {})
    await openIt(state)
    await pickType('请假')
    await pickOption(1, '事假')
    const dates = dateCombos()
    await pickDate(dates[0], '2026-11-20')
    await pickDate(dates[1], '2026-11-20')
    const timeInputs = timeCombos()
    await pickTime(timeInputs[0], times[0])
    await pickTime(timeInputs[1], times[1])
    await nextTick()
    setInput(host.querySelector('textarea') as HTMLTextAreaElement, '事假半天')
    await pickOption(2, '审批人甲')
  }

  it('#13 09:00~17:00 → ext.hours 8 且带 startTime/endTime (8.5h 非 60 分钟整数倍前端最小单位闸拦)', async () => {
    await openPersonalLeave(['09:00', '17:00'])
    postMock.mockImplementationOnce(() => Promise.resolve(ok({ form: { id: '701' } })))
    ;(host.querySelector('button.primary') as HTMLButtonElement | null)?.click()
    await vi.advanceTimersByTimeAsync(350)
    const call = postMock.mock.calls.find((c) => String(c[0]).includes('/approval/form/apply'))
    expect(call).toBeTruthy()
    const ext = JSON.parse(String((call?.[1] as { ext: string }).ext)) as Record<string, unknown>
    expect(ext).toEqual({ hours: 8, startTime: '09:00', endTime: '17:00' })
  })

  it('#14 09:00~09:00 → 行内提示禁提交 (不发 apply 请求)', async () => {
    await openPersonalLeave(['09:00', '09:00'])
    expect(host.textContent).toContain('结束时间须晚于开始时间，不能提交')
    ;(host.querySelector('button.primary') as HTMLButtonElement | null)?.click()
    await vi.advanceTimersByTimeAsync(350)
    expect(postMock.mock.calls.filter((c) => String(c[0]).includes('/approval/form/apply'))).toHaveLength(0)
  })
})

describe('发起弹窗 · 请假类型字段设置 (v5 样式单源)', () => {
  /** 打开弹窗选内置请假 */
  async function openLeave(templateRow: ApprovalCustomTypeRow): Promise<void> {
    templateRows = [templateRow]
    const { state } = mount(ApprovalApplyModal, {})
    await openIt(state)
    await pickType('请假')
  }
  /** 点开标签所在块内的 OaSelect, 返回弹层选项词面 */
  async function openLabelSelect(t: string): Promise<string[]> {
    const box = labelByText(t)?.parentElement?.querySelector('.oas')
    box?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await settle()
    return [...(popOf(box)?.querySelectorAll('.oa-opt') ?? [])].map((o) => (o.textContent ?? '').trim())
  }

  it('设计器改名 + 勾必填: 名字/星/提示按设置, 必填不出「不归假种」槽', async () => {
    await openLeave(LEAVE_SETTING_ROW)
    expect(hasLabel('假期名称')).toBe(true)
    expect(starOn('假期名称')).toBe(true)
    // 必填档 0 哨兵视同未填: 回显走 placeholder = 设置里的填写提示
    expect(fieldByLabel('假期名称')?.getAttribute('placeholder')).toBe('选择假期')
    const words = await openLabelSelect('假期名称')
    expect(words).not.toContain('不归假种')
    expect(words).toContain('事假')
  })

  it('选填行: 标签回退「请假类型」, 「不归假种」槽照旧', async () => {
    await openLeave(LEAVE_ROW)
    expect(hasLabel('请假类型')).toBe(true)
    expect(starOn('请假类型')).toBe(false)
    expect(await openLabelSelect('请假类型')).toContain('不归假种')
  })
})

/** 资产四型表单本体 (ApprovalAssetFields 直挂; 值键与 ApprovalApplyModal form 同形) */
interface AssetForm {
  formType: number | null
  assetCode: string
  assetUse: string
  assetDueOn: string
  assetFault: string
  assetSentOn: string
  assetVendor: string
  assetFee: string
  assetScrapReason: string
  assetScrapOn: string
  assetReturnNote: string
}

describe('资产四型 · 描述字段设置 (v5 样式单源)', () => {
  function mountAsset(formType: number): AssetForm {
    const form = reactive<AssetForm>({
      formType, assetCode: 'AL01', assetUse: '', assetDueOn: '', assetFault: '',
      assetSentOn: '', assetVendor: '', assetFee: '', assetScrapReason: '', assetScrapOn: '', assetReturnNote: '',
    })
    app = createApp({ render: () => h(ApprovalAssetFields, { form }) })
    app.mount(host)
    return form
  }

  it('43 维修: 名字/星/提示按设置; 故障描述星由字段表 requiredLocked 出, 锁定日期行不动', async () => {
    APPROVAL_TEMPLATES['43'] = ASSET_REPAIR_SETTING_ROW
    mountAsset(43)
    await nextTick()
    expect(hasLabel('维修商')).toBe(true)
    expect(starOn('维修商')).toBe(true)
    expect(fieldByLabel('维修商')?.getAttribute('placeholder')).toBe('填写承接门店')
    expect(hasLabel('预计花费')).toBe(true)
    expect(starOn('预计花费')).toBe(false)
    expect(fieldByLabel('预计花费')?.getAttribute('placeholder')).toBe('待核准后补')
    // fault 设计器只改名: 必填锁死 (requiredLocked=true) → 星照出, 提示吃设置的
    expect(hasLabel('异常现象')).toBe(true)
    expect(starOn('异常现象')).toBe(true)
    expect(fieldByLabel('异常现象')?.getAttribute('placeholder')).toBe('例如：无法开机')
    // 旧写死词面全被设置名替代
    expect(hasLabel('送修厂商')).toBe(false)
    expect(hasLabel('费用预估')).toBe(false)
    expect(hasLabel('故障描述')).toBe(false)
    // 锁定字段 (日期) 不动
    expect(starOn('送修日期')).toBe(true)
  })

  it('42 归还: 设计器勾必填 → 「备注*」与设置提示', async () => {
    APPROVAL_TEMPLATES['42'] = ASSET_RETURN_SETTING_ROW
    mountAsset(42)
    await nextTick()
    expect(hasLabel('备注')).toBe(true)
    expect(starOn('备注')).toBe(true)
    expect(fieldByLabel('备注')?.getAttribute('placeholder')).toBe('留空即无说明')
    expect(hasLabel('归还说明')).toBe(false)
  })

  it('模板行缺失: 回退现标签/现提示, 锁定字段的星不丢', async () => {
    const form = mountAsset(43)
    await nextTick()
    expect(hasLabel('送修厂商')).toBe(true)
    expect(starOn('送修厂商')).toBe(false)
    expect(hasLabel('费用预估（元）')).toBe(true)
    expect(fieldByLabel('费用预估（元）')?.getAttribute('placeholder')).toBe('可留空，只登记不对账')
    expect(fieldByLabel('送修厂商')?.getAttribute('placeholder')).toBe('可留空')
    expect(hasLabel('故障描述')).toBe(true)
    expect(starOn('故障描述')).toBe(true)
    expect(fieldByLabel('故障描述')?.getAttribute('placeholder')).toBe('例如：键盘失灵')
    // 切 42 归还: 归还说明无星, 现提示原文
    form.formType = 42
    await nextTick()
    expect(hasLabel('归还说明')).toBe(true)
    expect(starOn('归还说明')).toBe(false)
    expect(fieldByLabel('归还说明')?.getAttribute('placeholder'))
      .toBe('可留空——批完资产回「闲置」，在借随之清')
  })
})

describe('详情抽屉 · 有快照自决 (分型不设闸)', () => {
  it('存量旧内置单 (ext 无 ctrls) 不出表单内容块', async () => {
    const { state } = mount(ApprovalDetailDrawer, { formId: '501', canReview: false, canUndo: false })
    await openIt(state)
    expect(host.textContent).not.toContain('表单内容')
  })

  it('内置型新单 (ext.ctrls 快照) 出表单内容块并回显控件名与值', async () => {
    detailShell = detailRow(JSON.stringify({
      place: '北京', ctrls: [{ k: 'text', n: '同行人', t: 'text', v: '李四' }],
    }))
    const { state } = mount(ApprovalDetailDrawer, { formId: '501', canReview: false, canUndo: false })
    await openIt(state)
    expect(host.textContent).toContain('表单内容')
    expect(host.textContent).toContain('同行人')
    expect(host.textContent).toContain('李四')
  })
})
