// 实时事件订阅钉测 (实时事件通道刀, 2026-11-15): SSE 帧 → 静默重拉调用。
// 口径 (realtime.ts 头注释同源): 通道只发通知不含内容; 未知 type/domain 与坏 JSON 静默忽略;
// 断线重连由浏览器自治, 我们只在「第二次 onopen」时补拉两域; mock 轨不建连零请求。
// 不真发网络请求: EventSource 用 FakeSource 桩, 两个数据域整模块 mock。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from './helpers/flushPromises'

/** 桩 EventSource: 记录实例与构造参数, 暴露 onopen/onmessage 供测试手推帧 */
class FakeSource {
  static instances: FakeSource[] = []
  url: string
  opts: unknown
  onopen: (() => void) | null = null
  onmessage: ((e: { data: string }) => void) | null = null
  closed = false

  constructor(url: string, opts?: unknown) {
    this.url = url
    this.opts = opts
    FakeSource.instances.push(this)
  }

  close(): void {
    this.closed = true
  }
}

const { refreshMsgs, refreshProjects } = vi.hoisted(() => ({
  refreshMsgs: vi.fn(async () => undefined),
  refreshProjects: vi.fn(async () => undefined),
}))
vi.mock('@/data/messages', () => ({ refreshMsgs }))
vi.mock('@/data/projects', () => ({ refreshProjects }))

/** 每个用例全新模块实例 (模块级单例 source/connected/inflight 需要重置) */
async function freshRealtime(): Promise<typeof import('@/data/realtime')> {
  vi.resetModules()
  return import('@/data/realtime')
}

/** flush 到动态 import + 异步重拉链跑完 */
async function settle(): Promise<void> {
  for (let i = 0; i < 5; i++) await flushPromises()
}

beforeEach(() => {
  vi.clearAllMocks()
  FakeSource.instances = []
  vi.stubGlobal('EventSource', FakeSource)
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('ensureRealtime 建连幂等', () => {
  it('建一条 /api/events 连接 (cookie 会话同源), 重复调用仍只有一条', async () => {
    const { ensureRealtime } = await freshRealtime()
    ensureRealtime()
    expect(FakeSource.instances).toHaveLength(1)
    expect(FakeSource.instances[0]?.url).toBe('/api/events')
    expect(FakeSource.instances[0]?.opts).toEqual({ withCredentials: true })
    ensureRealtime()
    expect(FakeSource.instances).toHaveLength(1)
  })
})

describe('onopen 补拉口径', () => {
  it('首次 onopen 不补拉 (挂载时各域已自拉); 第二次 = 断线重连, 两域各补一次', async () => {
    const { ensureRealtime } = await freshRealtime()
    ensureRealtime()
    const src = FakeSource.instances[0]!
    src.onopen?.()
    await settle()
    expect(refreshMsgs).not.toHaveBeenCalled()
    expect(refreshProjects).not.toHaveBeenCalled()
    src.onopen?.() // 模拟浏览器自动重连成功
    await settle()
    expect(refreshMsgs).toHaveBeenCalledTimes(1)
    expect(refreshProjects).toHaveBeenCalledTimes(1)
  })
})

describe('事件帧分发', () => {
  const push = (src: FakeSource, data: string): void => { src.onmessage?.({ data }) }

  it('{"type":"message"} → 重拉消息域', async () => {
    const { ensureRealtime } = await freshRealtime()
    ensureRealtime()
    push(FakeSource.instances[0]!, '{"type":"message"}')
    await settle()
    expect(refreshMsgs).toHaveBeenCalledTimes(1)
    expect(refreshProjects).not.toHaveBeenCalled()
  })

  it('{"type":"data-changed","domain":"projects"} → 重拉项目域', async () => {
    const { ensureRealtime } = await freshRealtime()
    ensureRealtime()
    push(FakeSource.instances[0]!, '{"type":"data-changed","domain":"projects"}')
    await settle()
    expect(refreshProjects).toHaveBeenCalledTimes(1)
    expect(refreshMsgs).not.toHaveBeenCalled()
  })

  it.each([
    ['坏 JSON', 'not json'],
    ['非白名单域', '{"type":"data-changed","domain":"suppliers"}'],
    ['未知 type', '{"type":"whatever"}'],
    ['非对象帧', '"message"'],
  ])('%s 静默忽略: 不抛、不重拉任何域', async (_label, data) => {
    const { ensureRealtime } = await freshRealtime()
    ensureRealtime()
    push(FakeSource.instances[0]!, data)
    await settle()
    expect(refreshMsgs).not.toHaveBeenCalled()
    expect(refreshProjects).not.toHaveBeenCalled()
  })

  it('重拉失败不上抛 (静默刷新不许冒到用户)', async () => {
    refreshMsgs.mockRejectedValueOnce(new Error('boom'))
    const { ensureRealtime } = await freshRealtime()
    ensureRealtime()
    push(FakeSource.instances[0]!, '{"type":"message"}')
    await settle()
    expect(refreshMsgs).toHaveBeenCalledTimes(1)
  })
})

describe('stopRealtime', () => {
  it('close 连接并清状态: 之后再 ensureRealtime 会新建一条', async () => {
    const { ensureRealtime, stopRealtime } = await freshRealtime()
    ensureRealtime()
    const first = FakeSource.instances[0]!
    stopRealtime()
    expect(first.closed).toBe(true)
    ensureRealtime()
    expect(FakeSource.instances).toHaveLength(2)
    expect(FakeSource.instances[1]).not.toBe(first)
  })
})
