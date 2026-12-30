// @vitest-environment jsdom
// 字典维护抽屉 · 改字典名称 (2026-11-12): 抽屉里改显示名与枚举值同一次「保存」提交 ——
// 先 renameDictType 再 saveDictValues; 名称没改就不打改名请求, 编码列只读。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import SysDictDrawer from '@/components/SysDictDrawer.vue'
import { post } from '@/api/http'
import { DICT_ROWS } from '@/data/system'

const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

let app: App | null = null
let el: HTMLDivElement

/** 照真实用法先关后开 (抽屉 watcher 看 open 翻转才装草稿) */
async function mountDrawer(code: string): Promise<void> {
  const dict = DICT_ROWS.find((d) => d.code === code) ?? null
  const state = reactive({ open: false })
  app = createApp({
    render: () => h(SysDictDrawer, {
      open: state.open,
      dict,
      onClose: () => { state.open = false },
      onSaved: () => {},
    }),
  })
  el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  state.open = true
  await nextTick()
}

function nameInput(): HTMLInputElement {
  return el.querySelector('input[aria-label="字典名称"]') as HTMLInputElement
}

async function clickSave(): Promise<void> {
  const btn = Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.includes('保存'))
  btn?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
  await vi.advanceTimersByTimeAsync(50)
  await nextTick()
}

beforeEach(() => {
  vi.useFakeTimers()
  postMock.mockReset()
  postMock.mockImplementation(() => Promise.resolve(ok({
    code: 'unit', name: '计量单位', values: ['条'], rows: [],
  })) as never)
})

afterEach(() => {
  app?.unmount()
  app = null
  el.remove()
  vi.useRealTimers()
})

describe('字典维护抽屉 · 改字典名称', () => {
  it('名称输入框带出当前字典名', async () => {
    await mountDrawer('unit')
    expect(nameInput().value).toBe('计价单位')
  })

  it('改名称后点保存: 先提交改名再存枚举值, 两者同一动作', async () => {
    await mountDrawer('unit')
    nameInput().value = '计量单位'
    nameInput().dispatchEvent(new Event('input', { bubbles: true }))
    await nextTick()
    await clickSave()
    const paths = postMock.mock.calls.map((c) => String(c[0]))
    expect(paths).toContain('/system/dictTypeRename')
    expect(paths).toContain('/system/dictSave')
    // 改名在前 (先定显示名, 再落值), 且只带编码与新名
    expect(paths.indexOf('/system/dictTypeRename')).toBeLessThan(paths.indexOf('/system/dictSave'))
    const renameCall = postMock.mock.calls.find((c) => String(c[0]).endsWith('/system/dictTypeRename'))
    expect(renameCall?.[1]).toMatchObject({ dictType: 'unit', dictName: '计量单位' })
  })

  it('名称没改就不提交改名请求 (空改动不打网络)', async () => {
    await mountDrawer('unit')
    await clickSave()
    const paths = postMock.mock.calls.map((c) => String(c[0]))
    expect(paths).not.toContain('/system/dictTypeRename')
    expect(paths).toContain('/system/dictSave')
  })

  it('验收环节字典值带 +/＋: 红字提示且保存钮禁用，不发保存请求', async () => {
    await mountDrawer('acceptStage')
    const nameInputs = (): HTMLInputElement[] => Array.from(el.querySelectorAll<HTMLInputElement>('input[aria-label$="的名称"]'))
    const first = nameInputs()[0]
    expect(first).toBeTruthy()
    first!.value = '标+检'
    first!.dispatchEvent(new Event('input', { bubbles: true }))
    await nextTick()
    expect(el.textContent).toContain('执行环节不能带 + 或 ＋')
    const saveBtn = Array.from(el.querySelectorAll('button')).find((b) => b.textContent?.includes('保存')) as HTMLButtonElement
    expect(saveBtn.disabled).toBe(true)
    await clickSave()
    expect(postMock.mock.calls.some((c) => String(c[0]).endsWith('/system/dictSave'))).toBe(false)
  })
})
