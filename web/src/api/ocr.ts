import { post } from './http'
import type { OcrDocType, OcrExtractResult } from '@/biz/attach'

// 通用图片识别提取 (2026-10-30 OCR 刀): 图先经 /file/upload 落盘 (一份图两用, AR 发票只用于识别不挂记录),
// path 复用给本口。识别只回「建议值」, 回填后人工核对, 落库走各域既有写链。
// 单据类型与结果形状住 biz/attach (形状单源); 视图不直连本通道 (红线 A16), 经 data/attach.recognizeAttach。
// 通道按单据类型分流 (2026-12-22 收款管理发票 OCR 刀): supplier 三型 → /ocr/extract (biz=supplier),
// sales-invoice → /ar/invoice-ocr (biz=ar, ar.entry∪ar.invoice 任一闸); 信封判码口径两路同一份。
const ENDPOINT_BY_TYPE: Partial<Record<OcrDocType, string>> = { 'sales-invoice': '/ar/invoice-ocr' }

/** 后端 R<T> 信封 (src/api/http.ts 不解包, 本通道自己判 code; 业务失败 HTTP 恒 200) */
interface OcrEnvelope {
  code: string
  message?: string
  data: RawExtract | null
}

/** 线上传输形状: 键宽度漂移在通道内归一 */
interface RawExtract {
  type?: string | null
  fields?: Record<string, string> | null
  missing?: string[] | null
}

/** 识别提取: type = 单据类型, path = 已上传附件相对路径 (supplier 或 ar 域, 按 type 分流端点) */
export async function ocrExtract(type: OcrDocType, path: string): Promise<OcrExtractResult> {
  const endpoint = ENDPOINT_BY_TYPE[type] ?? '/ocr/extract'
  const env = await post<OcrEnvelope>(endpoint, { type, path })
  if (env.code !== 'OK' || !env.data) throw new Error(env.message || '识别失败，请稍后再试或手填')
  const d = env.data
  return {
    type: String(d.type ?? type),
    fields: d.fields ?? {},
    missing: Array.isArray(d.missing) ? d.missing : [],
  }
}
