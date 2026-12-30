// @vitest-environment jsdom
// 全局 toast 契约钉死: reactive 数组、点一条关一条、错误停留 2 倍时长 (借鉴 SRC/web/src/stores/toast.js)
// 2026-10-20 拷问定稿: 四类枚举 (ok/err/warn/info) + 浮层实底令牌禁 *-soft 回潮
import { readFileSync } from 'node:fs'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, nextTick } from 'vue'
import ToastHost from '@/components/ToastHost.vue'
import { dismiss, submitWithToast, toasts, toast } from '@/stores/toast'

beforeEach(() => {
  toasts.splice(0)
  vi.useRealTimers()
})

function mountHost(): HTMLElement {
  const app = createApp(ToastHost)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  return el
}

describe('toast store', () => {
  it('toast() 推入 reactive 数组并带回 id', () => {
    const id = toast('已保存')
    expect(toasts).toHaveLength(1)
    expect(toasts[0]).toMatchObject({ id, msg: '已保存', kind: 'ok' })
  })

  it('ToastHost 渲染出提示文案', async () => {
    const el = mountHost()
    toast('打款备注已复制')
    await nextTick()
    expect(el.textContent).toContain('打款备注已复制')
    el.remove()
  })

  it('成功 3200ms 后自动消失，错误停留 2 倍 (6400ms)', () => {
    vi.useFakeTimers()
    toast('ok')
    toast('bad', 'err')
    vi.advanceTimersByTime(3200)
    expect(toasts.map((t) => t.msg)).toEqual(['bad'])
    vi.advanceTimersByTime(3200)
    expect(toasts).toHaveLength(0)
  })

  it('dismiss(id) 只移除对应一条', () => {
    toast('a')
    const b = toast('b')
    toast('c')
    dismiss(b)
    expect(toasts.map((t) => t.msg)).toEqual(['a', 'c'])
  })

  it('四类枚举齐备: warn 停留 2 倍、info 同 ok 1 倍', () => {
    vi.useFakeTimers()
    toast('w', 'warn')
    toast('i', 'info')
    vi.advanceTimersByTime(3200)
    expect(toasts.map((t) => t.msg)).toEqual(['w'])
    vi.advanceTimersByTime(3200)
    expect(toasts).toHaveLength(0)
  })

  it('ToastHost 四类各落实底 bg-toast-* 令牌, *-soft 浅底禁回潮', async () => {
    const src = readFileSync('src/components/ToastHost.vue', 'utf8')
    // 只罚类名形态 (up-soft/down-soft/…); 注释里提「soft 令牌」不算回潮
    expect(src).not.toMatch(/[a-z]-soft/)
    const el = mountHost()
    for (const kind of ['ok', 'err', 'warn', 'info'] as const) {
      toast(`msg-${kind}`, kind)
      await nextTick()
      expect(el.innerHTML).toContain(`bg-toast-${kind}`)
      expect(el.innerHTML).not.toMatch(/[a-z]-soft/)
    }
    el.remove()
  })
})

// 门面 = 写动作的唯一反馈出口 (2026-10-20 拷问定稿刀2): 这四条钉住它的行为语义,
// 视图侧不再各自 try/catch —— 语义在这里一次钉死, 消费点才不会各抄各的版本。
describe('submitWithToast 门面', () => {
  it('成功: 弹 okMsg (kind 缺省 ok) 并返回 true', async () => {
    const ok = await submitWithToast(async () => undefined, '客户档案已保存')
    expect(ok).toBe(true)
    expect(toasts.map((t) => [t.msg, t.kind])).toEqual([['客户档案已保存', 'ok']])
  })

  it('okMsg 传空串 = 成功刻意静默 (行内即时回显类), 返回 true', async () => {
    expect(await submitWithToast(async () => undefined, '')).toBe(true)
    expect(toasts).toHaveLength(0)
  })

  it('失败: 必弹 err 且取 Error.message, 不叠成功条, 返回 false', async () => {
    const ok = await submitWithToast(async () => {
      throw new Error('该客户已有项目，不能删')
    }, '已删除')
    expect(ok).toBe(false)
    expect(toasts.map((t) => [t.msg, t.kind])).toEqual([['该客户已有项目，不能删', 'err']])
  })

  it('非 Error 或空 message 兜底一句人话，绝不弹空白条', async () => {
    await submitWithToast(async () => {
      throw 'boom'
    }, '已保存')
    await submitWithToast(async () => {
      throw new Error('')
    }, '已保存')
    expect(toasts.map((t) => t.msg)).toEqual(['操作失败，请稍后重试', '操作失败，请稍后重试'])
    expect(toasts.every((t) => t.kind === 'err')).toBe(true)
  })

  it('act 的返回值不影响判定 (写函数 Promise<void> 与回实体的都吃得下)', async () => {
    expect(await submitWithToast(async () => ({ id: 'A-1' }), '已建档')).toBe(true)
    expect(toasts).toHaveLength(1)
  })
})
