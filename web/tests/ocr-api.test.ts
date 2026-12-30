// OCR 识别 api 通道 (2026-10-30 OCR 刀): 信封判码抛错 + 键宽度漂移归一。
// 不 mock 模块, 直接 stub 全局 fetch (http.ts 薄封装只吃 ok/status/json 三样)。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ocrExtract } from '@/api/ocr'

function envelope(body: unknown): Response {
  return { ok: true, status: 200, json: async () => body } as Response
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('ocrExtract', () => {
  it('OK 信封: fields/missing 原样透传', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => envelope({
      code: 'OK',
      data: { type: 'business-license', fields: { name: '甲公司' }, missing: ['usci', 'legal'] },
    })))
    const out = await ocrExtract('business-license', 'supplier/202610/a.jpg')
    expect(out.type).toBe('business-license')
    expect(out.fields).toEqual({ name: '甲公司' })
    expect(out.missing).toEqual(['usci', 'legal'])
  })

  it('键缺省归一: fields/missing 缺省得空值, type 回退请求值', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => envelope({ code: 'OK', data: { type: null } })))
    const out = await ocrExtract('legal-id-front', 'supplier/202610/b.jpg')
    expect(out.type).toBe('legal-id-front')
    expect(out.fields).toEqual({})
    expect(out.missing).toEqual([])
  })

  it('业务码非 OK: 抛后端 message (人话), 不吞', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => envelope({ code: 'OCR-0003', message: '识别服务暂时不可用，请稍后再试或手填', data: null })))
    await expect(ocrExtract('business-license', 'supplier/202610/a.jpg'))
      .rejects.toThrow('识别服务暂时不可用，请稍后再试或手填')
  })

  it('data 为空的成功信封: 同样抛默认文案', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => envelope({ code: 'OK', data: null })))
    await expect(ocrExtract('legal-id-back', 'supplier/202610/c.jpg'))
      .rejects.toThrow('识别失败，请稍后再试或手填')
  })

  it('网络错: http 层 ApiError 原样上抛 (组件 toast 兜)', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => { throw new TypeError('fetch failed') }))
    await expect(ocrExtract('business-license', 'supplier/202610/a.jpg')).rejects.toThrow()
  })

  it('单据类型分端点: sales-invoice 走 /ar/invoice-ocr, 供应商三型仍走 /ocr/extract', async () => {
    const f = vi.fn(async (...args: unknown[]) => { void args; return envelope({ code: 'OK', data: { type: 'sales-invoice', fields: {}, missing: [] } }) })
    vi.stubGlobal('fetch', f)
    await ocrExtract('sales-invoice', 'ar/202612/a.jpg')
    expect(String(f.mock.calls[0][0])).toContain('/api/ar/invoice-ocr')
    await ocrExtract('business-license', 'supplier/202610/b.jpg')
    expect(String(f.mock.calls[1][0])).toContain('/api/ocr/extract')
  })
})
