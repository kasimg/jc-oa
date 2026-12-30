// @vitest-environment jsdom
// 入职登记匿名页 (/entry/:token, 2026-11-05 员工门户并入刀): 四态头提示/回面预填/提交 trim 载荷/
// 提交后只读回看。createApp 直挂页壳 (workreport-view.test.ts 同款 jsdom 模式, 仓内无 @vue/test-utils)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))
// 匿名页只吃 useRoute().params.token, 不装真 router
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { token: 'tok-1' } }),
}))

import { createApp, h } from 'vue'
import type { App } from 'vue'
import Index from '@/views/entry/index.vue'
import { get, post } from '@/api/http'
import { toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

interface Host { el: HTMLDivElement, app: App }

function mountIndex(): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({ render: () => h(Index) })
  app.mount(el)
  return { el, app }
}

function teardown({ el, app }: Host): void {
  app.unmount()
  el.remove()
}

const validForm = {
  state: 'valid',
  employeeName: '李新',
  expiresAt: '2026-11-12T18:00:00',
  submittedAt: '',
  blocks: [
    {
      sort: 1,
      title: '基本信息',
      multiple: false,
      items: [
        { fieldKey: 'name', title: '姓名', fieldType: 1, required: true, readonly: false, placeholder: '请输入姓名', order: 1 },
        { fieldKey: 'birth', title: '出生日期', fieldType: 3, required: false, readonly: false, placeholder: '', order: 2 },
        { fieldKey: 'entryMonth', title: '可入职年月', fieldType: 8, required: false, readonly: false, placeholder: '', order: 3 },
      ],
    },
  ],
  fields: { name: '李新' },
  blockRows: {},
  options: {},
}

const submittedForm = {
  ...validForm,
  state: 'submitted',
  submittedAt: '2026-11-05T10:20:00',
}

function textInput(el: HTMLDivElement, placeholder: string): HTMLInputElement {
  return el.querySelector<HTMLInputElement>(`input[placeholder="${placeholder}"]`)!
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  getMock.mockResolvedValue(ok(validForm) as never)
})

describe('入职登记匿名页', () => {
  it('valid 态: 出可填表单 + 服务端回面预填 + 有效期提示', async () => {
    const host = mountIndex()
    await flushPromises()
    expect(host.el.querySelector('[data-test="state-valid"]')?.textContent).toContain('链接有效至')
    expect(textInput(host.el, '请输入姓名').value).toBe('李新')
    expect(host.el.querySelector('[data-test="entry-submit"]')).toBeTruthy()
    teardown(host)
  })

  it('提交: 载荷全键 trim, 成功后转只读回看', async () => {
    getMock
      .mockResolvedValueOnce(ok(validForm) as never)
      .mockResolvedValueOnce(ok(submittedForm) as never)
    postMock.mockResolvedValueOnce(ok({ submittedAt: '2026-11-05T10:20:00', employeeName: '李新' }) as never)
    const host = mountIndex()
    await flushPromises()

    const nameBox = textInput(host.el, '请输入姓名')
    nameBox.value = '  李新  '
    nameBox.dispatchEvent(new Event('input', { bubbles: true }))
    await flushPromises()

    host.el.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    await flushPromises()

    expect(postMock).toHaveBeenCalledWith('/portal/entry/tok-1', {
      fields: { name: '李新', birth: '', entryMonth: '' },
      blockRows: {},
    })
    expect(host.el.querySelector('[data-test="state-submitted"]')?.textContent).toContain('已于')
    expect(textInput(host.el, '请输入姓名').disabled).toBe(true)
    teardown(host)
  })

  it('invalid 态: 只显原因, 不出表单不出提交钮', async () => {
    getMock.mockResolvedValue(ok({ ...validForm, state: 'invalid', fields: {}, employeeName: '' }) as never)
    const host = mountIndex()
    await flushPromises()
    expect(host.el.querySelector('[data-test="state-invalid"]')?.textContent).toContain('链接无效')
    expect(host.el.querySelector('[data-test="entry-submit"]')).toBeNull()
    teardown(host)
  })

  it('提交被业务校验拒绝: 错误文案经匿名页 ToastHost 上屏, 不再无反应', async () => {
    postMock.mockRejectedValueOnce(new Error('请填写必填项：证书 至少填写一行、培训经历 至少填写一行'))
    const host = mountIndex()
    await flushPromises()
    host.el.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
    await flushPromises()

    expect(host.el.textContent).toContain('请填写必填项：证书 至少填写一行、培训经历 至少填写一行')
    expect(host.el.querySelector('[data-test="state-valid"]')).toBeTruthy()
    teardown(host)
    toasts.splice(0, toasts.length)
  })
})
