import { upload as postForm } from './http'
import type { FileBiz, UploadMeta } from '@/biz/attach'
import { MAX_FILE_MB } from '@/utils/file'

/** 后端 R<T> 信封 (src/api/http.ts 不解包, 本通道自己判 code) */
interface UploadEnvelope {
  code: string
  message?: string
  data: RawUploadMeta | null
}

/** 线上传输形状: 全局 Jackson 把 Long 序列化成字符串, size 宽度漂移在通道内归一 */
interface RawUploadMeta {
  name?: string | null
  size?: number | string | null
  type?: string | null
  path?: string | null
}

/**
 * 真实上传 (E5)。`on` 由调用方按**消费域**的开关传入 (SETTLE_API_ON / REIM_API_ON / ...)：
 * mock 轨不发请求、原样返回元数据 + 空 path，两轨同签名，写函数不必为文件分叉。
 * 上传与写链同档是硬要求——否则「写内存、传实体」会在盘上留下无主文件。
 * 业务码 (FILE-0002 / COMMON-0001 / FILE-0003) 一律抛错：宁可让视图弹窗，也不返回一个无 path 的假元数据。
 * 视图不直连本通道 (红线 A16): 一律经 data/attach.uploadAttach, 供应商/人事前置拦 (口径 biz/attach) 在那边先判。
 */
export async function uploadFile(on: boolean, biz: FileBiz, file: File): Promise<UploadMeta> {
  if (!on) return { name: file.name, size: file.size, type: file.type, path: '' }
  // 前端先拦一道, 免得 30MB 白传到后端才吃 FILE-0003
  if (file.size > MAX_FILE_MB * 1024 * 1024) throw new Error(`「${file.name}」超过单文件上限 ${MAX_FILE_MB}MB`)
  // 审批域走专用登录口 (2026-10-29 指派即授权: 通用 /file/upload 静态点闸会拦无业务点的普通
  // 员工; 专用口 biz 服务端固定 approval 不收参), 其余六域照旧走通用口 + biz 精判
  if (biz === 'approval') {
    const form = new FormData()
    form.append('file', file, file.name)
    const env = await postForm<UploadEnvelope>('/file/upload-approval', form)
    if (env.code !== 'OK' || !env.data) throw new Error(env.message || '文件上传失败')
    const d = env.data
    return {
      name: String(d.name ?? ''),
      size: Number(d.size ?? 0) || 0,
      type: String(d.type ?? ''),
      path: String(d.path ?? ''),
    }
  }
  // 工作汇报域同款专用登录口 (V203 全员填报: 普通员工无业务点, 通用口七点闸会拦填报人)
  if (biz === 'report') {
    const form = new FormData()
    form.append('file', file, file.name)
    const env = await postForm<UploadEnvelope>('/file/upload-report', form)
    if (env.code !== 'OK' || !env.data) throw new Error(env.message || '文件上传失败')
    const d = env.data
    return {
      name: String(d.name ?? ''),
      size: Number(d.size ?? 0) || 0,
      type: String(d.type ?? ''),
      path: String(d.path ?? ''),
    }
  }
  const form = new FormData()
  form.append('biz', biz)
  form.append('file', file, file.name)
  const env = await postForm<UploadEnvelope>('/file/upload', form)
  if (env.code !== 'OK' || !env.data) throw new Error(env.message || '文件上传失败')
  const d = env.data
  return {
    name: String(d.name ?? ''),
    size: Number(d.size ?? 0) || 0,
    type: String(d.type ?? ''),
    path: String(d.path ?? ''),
  }
}
