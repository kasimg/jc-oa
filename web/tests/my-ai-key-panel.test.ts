// @vitest-environment jsdom
// 我的接入密钥 (计划档 §3.3 web / §3.1 #20–#22): data 层三函数 (请求形状 + helpers 判码 + 明文不进台账)
// + 面板 (新建两段式明文只显示这一次、重开重置、撤销先 ConfirmBox 后调接口)。
// createApp 直挂 (仓内无 @vue/test-utils), mock @/api/http; 台账只走真轨, 用例直接铺返回值。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick } from 'vue'
import type { App } from 'vue'
import MyAiKeyPanel from '@/components/MyAiKeyPanel.vue'
import { vOaTip } from '@/components/oaTip'
import { get, post } from '@/api/http'
import {
  AI_KEYS, AI_KEY_STATE, AI_KEY_STATE_TEXT, AI_KEY_TTL_DEFAULT, AI_KEY_TTL_OPTIONS,
  aiKeyStateOf, createAiKey, loadAiKeys, revokeAiKey, type AiKey,
} from '@/data/aiKeys'
import { clearToasts, toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const SECRET = `oak_${'A'.repeat(43)}`

const ACTIVE_KEY: AiKey = {
  id: '1',
  name: '我的助手',
  createdAt: '2026-12-01 10:00:00',
  expiresAt: '2099-03-01 10:00:00',
  lastUsedAt: null,
  revokedAt: null,
}
const REVOKED_KEY: AiKey = {
  id: '2',
  name: '旧助手',
  createdAt: '2026-11-01 10:00:00',
  expiresAt: '2099-02-01 10:00:00',
  lastUsedAt: null,
  revokedAt: '2026-11-02 10:00:00',
}
const EXPIRED_KEY: AiKey = {
  id: '3',
  name: '过期助手',
  createdAt: '2026-01-01 10:00:00',
  expiresAt: '2020-02-01 10:00:00',
  lastUsedAt: null,
  revokedAt: null,
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  AI_KEYS.splice(0, AI_KEYS.length)
  clearToasts()
})

afterEach(() => {
  vi.useRealTimers()
})

describe('aiKeys 数据层', () => {
  it('常量单源: 有效期四档默认 90 天, 状态词面三档', () => {
    expect(AI_KEY_TTL_OPTIONS.map((o) => o.v)).toEqual([30, 90, 180, 365])
    expect(AI_KEY_TTL_DEFAULT).toBe(90)
    expect(AI_KEY_STATE_TEXT).toEqual({
      [AI_KEY_STATE.ACTIVE]: '有效',
      [AI_KEY_STATE.EXPIRED]: '已过期',
      [AI_KEY_STATE.REVOKED]: '已撤销',
    })
  })

  it('aiKeyStateOf: 已撤销优先, 过期按 expiresAt <= now, 其余有效', () => {
    expect(aiKeyStateOf(ACTIVE_KEY, Date.parse('2026-12-01T10:00:00'))).toBe(AI_KEY_STATE.ACTIVE)
    expect(aiKeyStateOf(EXPIRED_KEY, Date.parse('2026-12-01T10:00:00'))).toBe(AI_KEY_STATE.EXPIRED)
    expect(aiKeyStateOf(REVOKED_KEY, Date.parse('2026-12-01T10:00:00'))).toBe(AI_KEY_STATE.REVOKED)
    const edge = { ...ACTIVE_KEY, expiresAt: '2026-12-01 10:00:00' }
    expect(aiKeyStateOf(edge, Date.parse('2026-12-01T10:00:00'))).toBe(AI_KEY_STATE.EXPIRED)
  })

  it('loadAiKeys: GET /aiKeys 换水台账; 业务码失败按信封 message 抛', async () => {
    getMock.mockResolvedValue(ok({ keys: [ACTIVE_KEY, REVOKED_KEY] }) as never)
    await loadAiKeys()
    expect(getMock).toHaveBeenCalledWith('/aiKeys')
    expect(AI_KEYS.map((k) => k.id)).toEqual(['1', '2'])

    getMock.mockResolvedValue({ code: 'AUTH-401', message: '登录已过期，请重新登录', data: null } as never)
    await expect(loadAiKeys()).rejects.toThrow('登录已过期，请重新登录')
  })

  it('createAiKey: POST /aiKeys/create 形状; 回 {key,expiresAt}; 明文不进 AI_KEYS 并自刷列表', async () => {
    postMock.mockResolvedValue(ok({
      id: '9', name: '我的助手', key: SECRET, createdAt: '2026-12-21 10:00:00', expiresAt: '2027-03-21 10:00:00',
    }) as never)
    getMock.mockResolvedValue(ok({
      keys: [{ ...ACTIVE_KEY, id: '9', name: '我的助手', createdAt: '2026-12-21 10:00:00', expiresAt: '2027-03-21 10:00:00' }],
    }) as never)

    const out = await createAiKey({ name: '我的助手', ttlDays: 90 })
    expect(postMock).toHaveBeenCalledWith('/aiKeys/create', { name: '我的助手', ttlDays: 90 })
    expect(getMock).toHaveBeenCalledWith('/aiKeys')
    expect(out).toEqual({ key: SECRET, expiresAt: '2027-03-21 10:00:00' })
    expect(AI_KEYS).toHaveLength(1)
    expect(JSON.stringify(AI_KEYS)).not.toContain(SECRET)
    expect('key' in (AI_KEYS[0] as unknown as Record<string, unknown>)).toBe(false)
  })

  it('createAiKey: AI-0005 / COMMON-0001 判码按信封 message 抛且不刷列表', async () => {
    postMock.mockResolvedValue({ code: 'AI-0005', message: '有效期只能是 30、90、180、365 天', data: null } as never)
    await expect(createAiKey({ name: '我的助手', ttlDays: 60 })).rejects.toThrow('有效期只能是 30、90、180、365 天')

    postMock.mockResolvedValue({ code: 'COMMON-0001', message: '名称不能为空', data: null } as never)
    await expect(createAiKey({ name: '  ', ttlDays: 90 })).rejects.toThrow('名称不能为空')
    expect(getMock).not.toHaveBeenCalled()
  })

  it('revokeAiKey: POST /aiKeys/revoke {id} 并自刷列表; AI-0006 判码抛', async () => {
    postMock.mockResolvedValue(ok(null) as never)
    getMock.mockResolvedValue(ok({ keys: [] }) as never)
    await revokeAiKey('7')
    expect(postMock).toHaveBeenCalledWith('/aiKeys/revoke', { id: '7' })
    expect(getMock).toHaveBeenCalledWith('/aiKeys')

    postMock.mockResolvedValue({ code: 'AI-0006', message: '密钥记录不存在', data: null } as never)
    await expect(revokeAiKey('8')).rejects.toThrow('密钥记录不存在')
    expect(getMock).toHaveBeenCalledTimes(1)
  })
})

let app: App | null = null
let host: HTMLElement
let handle: { openCreate: () => void } | null = null

function mountPanel(): void {
  host = document.createElement('div')
  document.body.appendChild(host)
  const ref = { value: null as unknown as { openCreate: () => void } }
  app = createApp({ render: () => h(MyAiKeyPanel, { ref: (c: unknown) => { ref.value = c as { openCreate: () => void } } }) })
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  handle = ref.value
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function buttonByText(root: ParentNode, text: string): HTMLButtonElement | null {
  return [...root.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === text) ?? null
}

function rowActs(tr: Element | null | undefined): string[] {
  return [...(tr?.querySelectorAll('button') ?? [])].map((b) => b.getAttribute('aria-label') ?? '')
}

afterEach(() => {
  app?.unmount()
  app = null
  host?.remove()
  document.body.innerHTML = ''
})

describe('MyAiKeyPanel · 列表', () => {
  it('进面板拉 /aiKeys 出行 (名称/创建时间/有效期至/最近使用/状态/操作); 撤销钮仅有效态出', async () => {
    getMock.mockResolvedValue(ok({ keys: [ACTIVE_KEY, EXPIRED_KEY, REVOKED_KEY] }) as never)
    mountPanel()
    await tick()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/aiKeys')
    const rows = [...host.querySelectorAll('tbody tr')]
    expect(rows).toHaveLength(3)
    expect(host.textContent).toContain('我的助手')
    expect(host.textContent).toContain('有效')
    expect(host.textContent).toContain('已过期')
    expect(host.textContent).toContain('已撤销')
    expect(rowActs(rows[0])).toEqual(['撤销'])
    expect(rowActs(rows[1])).toEqual([])
    expect(rowActs(rows[2])).toEqual([])
  })
})

describe('MyAiKeyPanel · 新建两段式', () => {
  it('填名称默认 90 天创建成功 → 切明文段 (只读框 + 复制钮 + 「密钥只显示这一次」); 关闭重开回空表单、明文清空', async () => {
    let rows: AiKey[] = []
    getMock.mockImplementation((url) => {
      expect(String(url)).toBe('/aiKeys')
      return Promise.resolve(ok({ keys: rows }) as never)
    })
    postMock.mockImplementation((url) => {
      expect(url).toBe('/aiKeys/create')
      rows = [{ ...ACTIVE_KEY, id: '10', name: '我的助手' }]
      return Promise.resolve(ok({
        id: '10', name: '我的助手', key: SECRET, createdAt: '2026-12-21 10:00:00', expiresAt: '2027-03-21 10:00:00',
      }) as never)
    })

    mountPanel()
    await tick()
    handle?.openCreate()
    await tick()
    expect(host.textContent).toContain('新建接入密钥')

    const nameInput = host.querySelector<HTMLInputElement>('[data-test="ai-key-name"]')
    expect(nameInput).not.toBeNull()
    nameInput!.value = '我的助手'
    nameInput!.dispatchEvent(new Event('input'))
    const checked = [...host.querySelectorAll<HTMLInputElement>('input[type="radio"]')].find((r) => r.checked)
    expect(checked?.closest('label')?.textContent?.trim()).toBe('90 天')

    buttonByText(host, '创建密钥')?.click()
    await tick()
    await tick()

    expect(postMock).toHaveBeenCalledWith('/aiKeys/create', { name: '我的助手', ttlDays: 90 })
    expect(host.textContent).toContain('密钥只显示这一次')
    const secretInput = host.querySelector<HTMLInputElement>('[data-test="ai-key-secret"]')
    expect(secretInput?.value).toBe(SECRET)
    expect(secretInput?.readOnly).toBe(true)
    expect(buttonByText(host, '复制')).not.toBeNull()
    expect(JSON.stringify(AI_KEYS)).not.toContain(SECRET)

    buttonByText(host, '我已复制，关闭')?.click()
    await tick()
    expect(host.querySelector('[data-test="ai-key-secret"]')).toBeNull()

    handle?.openCreate()
    await tick()
    expect(host.textContent).toContain('新建接入密钥')
    expect(host.textContent).not.toContain(SECRET)
    expect(host.querySelector<HTMLInputElement>('[data-test="ai-key-name"]')?.value).toBe('')
    const rechecked = [...host.querySelectorAll<HTMLInputElement>('input[type="radio"]')].find((r) => r.checked)
    expect(rechecked?.closest('label')?.textContent?.trim()).toBe('90 天')
  })
})

describe('MyAiKeyPanel · 撤销确认', () => {
  it('点行内「撤销」先出 ConfirmBox (带 consequence), 取消不调接口; 确认后才调并回执刷新列表', async () => {
    getMock.mockResolvedValue(ok({ keys: [ACTIVE_KEY] }) as never)
    postMock.mockResolvedValue(ok(null) as never)

    mountPanel()
    await tick()
    expect(getMock).toHaveBeenCalledTimes(1)

    const revokeBtn = [...host.querySelectorAll<HTMLButtonElement>('tbody button')]
      .find((b) => b.getAttribute('aria-label') === '撤销')
    revokeBtn?.click()
    await tick()

    expect(host.textContent).toContain('撤销接入密钥')
    expect(host.textContent).toContain('撤销后该密钥立即失效')
    expect(postMock).not.toHaveBeenCalled()

    buttonByText(host, '再想想')?.click()
    await tick()
    expect(host.textContent).not.toContain('撤销接入密钥')
    expect(postMock).not.toHaveBeenCalled()

    revokeBtn?.click()
    await tick()
    buttonByText(host, '确认撤销')?.click()
    await tick()
    await tick()

    expect(postMock).toHaveBeenCalledWith('/aiKeys/revoke', { id: '1' })
    expect(toasts.map((t) => t.msg)).toContain('密钥已撤销')
    expect(getMock.mock.calls.length).toBeGreaterThanOrEqual(2)
  })
})
