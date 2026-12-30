// API 错误契约单测 (OPT-01) — 纪律来自 SRC/web/src/api/client.js:29-58, 信封照后端 R{code,message,data}
// 三条核心语义: 网络错 status=0 与业务错分流 / 401 走单点出口且仍抛错 / 非 2xx 取信封 message
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, get, post, setUnauthorizedHandler, upload } from '@/api/http'

const fetchSpy = vi.fn()
const unauthorizedSpy = vi.fn()

function jsonResponse(status: number, body: unknown, jsonThrows = false): { status: number, ok: boolean, json: () => Promise<unknown> } {
  return {
    status,
    ok: status >= 200 && status < 300,
    json: jsonThrows ? () => Promise.reject(new SyntaxError('not json')) : () => Promise.resolve(body),
  }
}

beforeEach(() => {
  fetchSpy.mockClear()
  unauthorizedSpy.mockClear()
  vi.stubGlobal('fetch', fetchSpy)
  setUnauthorizedHandler(unauthorizedSpy)
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('网络错与业务错分流', () => {
  it('fetch 本身失败 (断网/服务没起) → status=0 中文提示, 不是 HTTP 码', async () => {
    fetchSpy.mockRejectedValue(new TypeError('Failed to fetch'))
    const err = await get('/ping').catch((e: unknown) => e)
    expect(err).toBeInstanceOf(ApiError)
    expect((err as ApiError).status).toBe(0)
    expect((err as ApiError).message).toContain('连不上服务器')
  })

  it('500 非 JSON 响应体 → 回落 HTTP 状态文案, body 为空对象', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(500, null, true))
    const err = await get('/x').catch((e: unknown) => e)
    expect((err as ApiError).status).toBe(500)
    expect((err as ApiError).message).toBe('请求失败（HTTP 500）')
    expect((err as ApiError).body).toEqual({})
  })

  it('413 非 JSON 响应体 (代理层拦, 2026-11-10 信用报告案例) → 人话上限提示', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(413, null, true))
    const err = await upload('/file/upload', new FormData()).catch((e: unknown) => e)
    expect(err).toBeInstanceOf(ApiError)
    expect((err as ApiError).status).toBe(413)
    expect((err as ApiError).message).toBe('文件超过服务器接收上限（单文件不超过 30MB）')
  })

  it('SYS-500 信封带 traceId → 文案拼 trace 尾巴 (2026-11-10 字典刀, toast 与服务端 log.error 对账)', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(500, {
      code: 'SYS-500', message: '系统异常, 请稍后重试', data: null, traceId: 'b36c2b38',
    }))
    const err = await post('/api/system/dictSave', {}).catch((e: unknown) => e)
    expect((err as ApiError).status).toBe(500)
    expect((err as ApiError).message).toBe('系统异常, 请稍后重试（trace b36c2b38）')
  })

  it('非 SYS-500 错误信封不拼 trace 尾巴 (业务/权限文案不带噪音)', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(403, { code: 'AUTH-403', message: '无权访问', data: null }))
    const err = await post('/api/system/dictAppend', {}).catch((e: unknown) => e)
    expect((err as ApiError).message).toBe('无权访问')
  })
})

describe('401 单点处理', () => {
  it('401 先叫统一出口再抛错, 业务代码无需各自处理会话失效', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(401, { code: 'AUTH-401', message: '未登录或会话已失效', data: null }))
    const err = await get('/suppliers').catch((e: unknown) => e)
    expect(unauthorizedSpy).toHaveBeenCalledTimes(1)
    expect((err as ApiError).status).toBe(401)
    expect((err as ApiError).message).toBe('登录已过期，请重新登录')
  })

  it('403 不是会话失效, 不走 401 出口, 文案取信封 message', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(403, { code: 'AUTH-403', message: '没有权限', data: null }))
    const err = await get('/suppliers').catch((e: unknown) => e)
    expect(unauthorizedSpy).not.toHaveBeenCalled()
    expect((err as ApiError).message).toBe('没有权限')
    expect((err as ApiError).body.code).toBe('AUTH-403')
  })
})

describe('请求通道形状', () => {
  it('所有请求恒带 credentials: include (Cookie 会话, 禁 JWT)', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(200, { code: 'OK', data: 1 }))
    await get('/ping')
    expect(fetchSpy.mock.calls[0]?.[1]).toMatchObject({ credentials: 'include' })
  })

  it('post 走 JSON Content-Type; 业务失败 (HTTP 200 + code) 仍原样返回信封给模块 unwrap', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(200, { code: 'SUP-0009', message: '名称重复', data: null }))
    const env = await post('/suppliers/invite', { name: 'x' }) as { code: string }
    const init = fetchSpy.mock.calls[0]?.[1]
    expect(init?.headers).toMatchObject({ 'Content-Type': 'application/json' })
    expect(init?.body).toBe('{"name":"x"}')
    expect(env.code).toBe('SUP-0009')
  })

  it('upload 走同一错误通道但不带 JSON Content-Type (boundary 归浏览器)', async () => {
    fetchSpy.mockResolvedValue(jsonResponse(200, { code: 'OK', data: { path: 'a' } }))
    await upload('/file/upload', new FormData())
    const init = fetchSpy.mock.calls[0]?.[1]
    expect(init?.headers).toBeUndefined()
    expect(init?.body).toBeInstanceOf(FormData)
  })
})
