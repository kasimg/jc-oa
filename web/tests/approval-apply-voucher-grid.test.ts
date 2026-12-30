// @vitest-environment jsdom
// 工单 05 · ApprovalApplyModal 凭证栅格迁移行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import { get, post } from '@/api/http'
import { APPROVAL_CUSTOM_TYPES, APPROVAL_FLOW_DEFS } from '@/data/approval'
import { DICT_ROWS } from '@/data/system'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const REIM_CUSTOM_ROW = {
  id: '20', formType: 2010, name: '费用报销测试', remark: '', enabled: true,
  controls: ['dictPick#1', 'amount', 'date', 'attach', 'lines'],
  meta: {
    'dictPick#1': { name: '费用类别', required: true, hint: '', content: '', dictType: 'test_reim_cat' },
    amount: { name: '报销金额', required: true, hint: '填写含税总额', content: '' },
    date: { name: '发生日期', required: true, hint: '', content: '' },
    attach: { name: '发票附件', required: true, hint: '', content: '', maxFiles: 3 },
    lines: {
      name: '报销明细',
      required: false,
      hint: '',
      content: '',
      children: [{ key: 'text', name: '摘要', required: false }],
    },
  },
  component: null, preset: false, launchable: true, endRequired: false,
}

const PRESET_ROW = {
  id: 'p1', formType: 1, name: '录用', remark: '', enabled: true,
  controls: [], meta: {}, component: 'hire', preset: true, launchable: true, endRequired: false,
}

let app: App | null = null
let host: HTMLElement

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

async function pickTypeByName(name: string): Promise<void> {
  host.querySelector('.oas')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  const opt = [...host.querySelectorAll('.oa-opt')]
    .find((o) => (o.textContent ?? '').trim() === name)
  expect(opt, `未找到类型选项: ${name}`).toBeTruthy()
  opt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await nextTick()
}

beforeEach(() => {
  vi.useFakeTimers()
  getMock.mockReset()
  postMock.mockReset()
  Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
  Object.keys(APPROVAL_FLOW_DEFS).forEach((k) => delete APPROVAL_FLOW_DEFS[k])
  DICT_ROWS.splice(0, DICT_ROWS.length, {
    id: 'd1',
    code: 'test_reim_cat',
    name: '报销类别',
    values: ['差旅', '办公', '招待'],
    enabled: true,
    sys: false,
  } as never)
  getMock.mockImplementation((path: string) => {
    if (path.startsWith('/approval/customtype')) {
      return Promise.resolve(ok({ rows: [PRESET_ROW, REIM_CUSTOM_ROW], hiddenColumns: {} }))
    }
    if (path.startsWith('/approval/flowdef')) {
      return Promise.resolve(ok({ rows: null, hiddenColumns: {} }))
    }
    return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
  })
  host = document.createElement('div')
  document.body.appendChild(host)
})

afterEach(() => {
  app?.unmount()
  app = null
  host.remove()
  vi.useRealTimers()
})

describe('ApprovalApplyModal · 凭证栅格与差异化控件 (工单 05)', () => {
  it('主体表单迁入凭证栅格并按语义分段; 动态明细另起独立子标题区块', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    expect(host.querySelector('.oa-vgrid')).not.toBeNull()
    const secs = [...host.querySelectorAll('.oa-vsec-title')].map((el) => el.textContent?.trim())
    expect(secs).toContain('单据信息')
    expect(secs).toContain('审批流程')

    await pickTypeByName(REIM_CUSTOM_ROW.name)
    await vi.advanceTimersByTimeAsync(50)

    // 金额控件: OaNumberField 带 ¥ 前缀 + 右对齐等宽字体
    expect(host.querySelector('.oanf-pre')?.textContent).toBe('¥')
    const numInp = host.querySelector<HTMLInputElement>('.oanf-inp')!
    expect(numInp.classList.contains('tabular-nums')).toBe(true)
    expect(numInp.classList.contains('text-right')).toBe(true)

    // 短枚举 dictPick (3项): 分段器 OaChoiceField layout="segmented"
    const segBtns = host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')
    expect(segBtns.length).toBe(3)
    segBtns[1]!.click()
    await nextTick()
    expect(segBtns[1]!.getAttribute('aria-checked')).toBe('true')

    // 附件控件: 位于 multiline OaVoucherCell 内的紧凑文件条
    const attachCell = [...host.querySelectorAll('.oa-vcell')]
      .find((c) => c.querySelector('.attach-picker'))
    expect(attachCell).toBeTruthy()
    expect(attachCell!.classList.contains('is-multi')).toBe(true)

    // 动态明细行: 独立子标题区块
    const secsAfter = [...host.querySelectorAll('.oa-vsec-title')].map((el) => el.textContent?.trim())
    expect(secsAfter).toContain('报销明细')
  })

  it('校验失败在单元格内展示红框与紧凑报错胶囊; 保留输入; 二次打开重置', async () => {
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    await pickTypeByName(REIM_CUSTOM_ROW.name)
    await vi.advanceTimersByTimeAsync(50)

    // 先填入金额，验证提交失败后输入不丢失
    const numInp = host.querySelector<HTMLInputElement>('.oanf-inp')!
    numInp.value = '350.5'
    numInp.dispatchEvent(new Event('input'))
    await nextTick()

    // 空提交 (缺费用类别/发生日期/发票附件/审批人)
    const submitBtn = host.querySelector<HTMLButtonElement>('button.primary')!
    submitBtn.click()
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    expect(state.open).toBe(true)
    expect(postMock).not.toHaveBeenCalled()
    // 报错胶囊展示在单元格内
    const errCells = host.querySelectorAll('.oa-vcell.is-error')
    expect(errCells.length).toBeGreaterThanOrEqual(2)
    expect(host.querySelectorAll('.oa-vcell-err[role="alert"]').length).toBeGreaterThanOrEqual(2)
    // 已填金额保留
    expect(host.querySelector<HTMLInputElement>('.oanf-inp')!.value).toBe('350.5')

    // 点选分段器后清除对应格内报错
    host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')[0]!.click()
    await nextTick()
    const catCell = [...host.querySelectorAll('.oa-vcell')]
      .find((c) => c.querySelector('.oa-seg'))!
    expect(catCell.classList.contains('is-error')).toBe(false)

    // 关闭后二次打开: 表单重置、报错清零
    state.open = false
    await nextTick()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)
    expect(host.querySelectorAll('.oa-vcell.is-error').length).toBe(0)
    expect(host.querySelector<HTMLInputElement>('.oanf-inp')).toBeNull()
  })

  it('审批链已由流程配置自动决定时, 必填格校验失败仍展示报错胶囊且不发起创建请求', async () => {
    const AUTO_TYPE = {
      ...REIM_CUSTOM_ROW,
      id: '21',
      formType: 2011,
      name: '自动链报销测试',
      controls: ['dictPick#1', 'amount', 'date'],
    }
    const AUTO_FLOW = {
      id: 'f1',
      formType: 2011,
      enabled: true,
      tree: JSON.stringify({ type: 'start', child: { type: 'cc', users: ['u1'], child: null } }),
      singleNodes: [],
      approverUserIds: null,
      choiceUserIds: null,
      ccUserIds: null,
    }
    getMock.mockImplementation((path: string) => {
      if (path.startsWith('/approval/customtype')) {
        return Promise.resolve(ok({ rows: [PRESET_ROW, AUTO_TYPE], hiddenColumns: {} }))
      }
      if (path.startsWith('/approval/flowdef')) {
        return Promise.resolve(ok({ rows: [AUTO_FLOW], hiddenColumns: {} }))
      }
      return Promise.resolve(ok({ rows: [], hiddenColumns: {} }))
    })
    const { state } = mountModal()
    state.open = true
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    await pickTypeByName(AUTO_TYPE.name)
    await vi.advanceTimersByTimeAsync(50)

    // 仅填金额, 缺必填的费用类别和发生日期 (且无须手选审批链/无必传附件)
    const numInp = host.querySelector<HTMLInputElement>('.oanf-inp')!
    numInp.value = '88'
    numInp.dispatchEvent(new Event('input'))
    await nextTick()

    const submitBtn = host.querySelector<HTMLButtonElement>('button.primary')!
    submitBtn.click()
    await nextTick()
    await vi.advanceTimersByTimeAsync(50)

    expect(state.open).toBe(true)
    expect(postMock).not.toHaveBeenCalled()
    expect(host.querySelectorAll('.oa-vcell.is-error').length).toBe(2)
    expect(host.querySelectorAll('.oa-vcell-err[role="alert"]').length).toBe(2)
    expect(host.querySelector<HTMLInputElement>('.oanf-inp')!.value).toBe('88')
  })
})
