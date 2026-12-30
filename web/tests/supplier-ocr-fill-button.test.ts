// @vitest-environment jsdom
// 通用「拍照识别填表」按钮 (2026-10-30 OCR 刀): IO 链钉死 —— 选图→上传 (挂组回执)→识别→
// 依次 emit attached/done; 识别失败 toast err 不 emit done。mock 注入 api 的 upload/ocr 两层
// (组件经 data/attach 出口调它们, 出口与前置拦真跑), 零网络。
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp } from 'vue'
import SupplierOcrFillButton from '../src/components/SupplierOcrFillButton.vue'
import { toasts } from '@/stores/toast'
import { uploadFile } from '@/api/upload'
import { ocrExtract } from '@/api/ocr'
import type { OcrExtractResult, UploadMeta } from '@/biz/attach'

vi.mock('@/api/upload', () => ({ uploadFile: vi.fn() }))
vi.mock('@/api/ocr', () => ({ ocrExtract: vi.fn() }))

const META: UploadMeta = { name: '执照.jpg', size: 2048, type: 'image/jpeg', path: 'supplier/202610/h.jpg' }
const RESULT: OcrExtractResult = { type: 'business-license', fields: { name: '甲公司' }, missing: ['usci'] }

/** 捕获容器: onAttached/onDone 通道收 emits (rootProps 形态, portal-bill-gen-modal 先例同款) */
function mountCapture(props: Record<string, unknown>): {
  el: HTMLDivElement
  attached: UploadMeta[]
  done: OcrExtractResult[]
} {
  const attached: UploadMeta[] = []
  const done: OcrExtractResult[] = []
  const el = document.createElement('div')
  document.body.appendChild(el)
  createApp(SupplierOcrFillButton as never, {
    ...props,
    onAttached: (f: UploadMeta) => attached.push(f),
    onDone: (r: OcrExtractResult) => done.push(r),
  }).mount(el)
  return { el, attached, done }
}

/** 触发选图 (派发 change 即返, 完成信号各用例自己等 —— 失败链根本走不到 ocrExtract) */
function pick(el: HTMLDivElement, file: File): void {
  const input = el.querySelector('input[type=file]') as HTMLInputElement
  Object.defineProperty(input, 'files', { value: [file], configurable: true })
  input.dispatchEvent(new Event('change'))
}

afterEach(() => {
  toasts.splice(0, toasts.length)
  vi.clearAllMocks()
})

describe('SupplierOcrFillButton', () => {
  it('成功链: 上传回执先 emit attached, 识别结果后 emit done', async () => {
    vi.mocked(uploadFile).mockResolvedValue(META)
    vi.mocked(ocrExtract).mockResolvedValue(RESULT)
    const { el, attached, done } = mountCapture({ docType: 'business-license', label: '识别营业执照' })
    pick(el, new File(['x'], '执照.jpg', { type: 'image/jpeg' }))
    await vi.waitFor(() => expect(done).toHaveLength(1))
    expect(attached).toEqual([META])
    expect(done).toEqual([RESULT])
    // 无成功 toast (成功文案是调用方域知识, 组件只报错)
    expect(toasts).toHaveLength(0)
  })

  it('失败链: ocrExtract 抛错 → toast err (后端人话), 不 emit done', async () => {
    vi.mocked(uploadFile).mockResolvedValue(META)
    vi.mocked(ocrExtract).mockRejectedValue(new Error('识别服务暂时不可用，请稍后再试或手填'))
    const { el, done } = mountCapture({ docType: 'legal-id-front', label: '识别' })
    pick(el, new File(['x'], '证.jpg', { type: 'image/jpeg' }))
    await vi.waitFor(() => expect(toasts).toHaveLength(1))
    const last = toasts[toasts.length - 1]
    expect(last.kind).toBe('err')
    expect(last.msg).toContain('识别服务暂时不可用')
    expect(done).toHaveLength(0)
  })

  it('biz 可选 prop: 缺省 supplier 照旧; 传 ar 时上传口吃 ar 域 (收款管理发票复用)', async () => {
    vi.mocked(uploadFile).mockResolvedValue({ ...META, path: 'ar/202612/inv.jpg' })
    const sold = { ...RESULT, type: 'sales-invoice', fields: { amount: '88' }, missing: [] }
    vi.mocked(ocrExtract).mockResolvedValue(sold)
    const { el, done } = mountCapture({ docType: 'sales-invoice', label: '识别发票', biz: 'ar' })
    pick(el, new File(['x'], '发票.jpg', { type: 'image/jpeg' }))
    await vi.waitFor(() => expect(done).toHaveLength(1))
    expect(vi.mocked(uploadFile)).toHaveBeenCalledWith(true, 'ar', expect.any(File))
    expect(vi.mocked(ocrExtract)).toHaveBeenCalledWith('sales-invoice', 'ar/202612/inv.jpg')
  })

  it('上传失败同样 toast err', async () => {
    vi.mocked(uploadFile).mockRejectedValue(new Error('「证.jpg」超过单文件上限 30MB'))
    const { el, attached, done } = mountCapture({ docType: 'legal-id-back', label: '识别' })
    pick(el, new File(['x'], '证.jpg', { type: 'image/jpeg' }))
    await vi.waitFor(() => expect(toasts).toHaveLength(1))
    expect(toasts[toasts.length - 1].kind).toBe('err')
    expect(attached).toHaveLength(0)
    expect(done).toHaveLength(0)
  })
})
