// 附件纯规则 (2026-11-07 web api 分层刀): 上传/识别的形状单源 + 上传前置拦口径 —— 纯函数、零 IO、不揣状态。
// 可预览判定与查看/下载直链已迁 biz/preview (统一文件预览 2026-12-22 单源), 本模块只留上传面。
// 形状自 api/upload、api/ocr 下沉到这里 (biz/chart 形状单源先例): 视图不许 import src/api (红线 A16),
// api 通道、data/attach 出口与视图三方同吃这一份; 前置拦 (乙4 供应商白名单 / P0 人事白名单 + 体积上限)
// 由 data/attach 发请求前判, 两轨同一行为 (人事体积上限是业务参数, 由调用方传现值进来)。

/** 附件域标识: 与后端 FileStore.BIZ 逐字一致 (approval=审批附件 (本刀, V169 退役的 flow 桶由它接替),
 *  supplier=L11 供应商材料, kbfile=公司资料 KB5, personnel=P0 人员域, report=工作汇报 (V203),
 *  demand=需求管理 (V273), 见契约 file.md §5) */
export type FileBiz = 'settle' | 'reim' | 'ar' | 'contract' | 'approval' | 'supplier' | 'kbfile' | 'personnel' | 'report' | 'demand' | 'inquiry'

/** 上传回值 = 各域附件项多出来的那一个键; path 空串 = 只有元数据、盘上无实体件 */
export interface UploadMeta {
  name: string
  size: number
  type: string
  path: string
}

/** 附件七键统一形状 (样式统一 刀5): id 前端行键 / at·by 服务端盖章 / path 空串 = 盘上无实体件。
 *  审批、工作汇报、合同、明细行四处附件选择器同吃这一份。 */
export interface AttachFile {
  id: string
  name: string
  size: number
  type: string
  at: string
  by: string
  path: string
}

/** 识别单据类型: 与 server 归属域 OcrConstants.TYPE_* / SupplierOcrConstants / ArOcrConstants 逐字一致;
 *  加单据 = 归属域加 *Parser 类 + 此处扩联合 (supplier 三型走 /ocr/extract, sales-invoice 走 /ar/invoice-ocr) */
export type OcrDocType = 'business-license' | 'legal-id-front' | 'legal-id-back' | 'sales-invoice'

/** 识别提取结果 (只回「建议值」, 回填后人工核对, 落库走各域既有写链) */
export interface OcrExtractResult {
  type: string
  /** 字段键 → 建议值 (键 = 各域表单字段名, 前端零映射回填; 只含有值的键) */
  fields: Record<string, string>
  /** 声明了但没识别到的键 (前端提示手填) */
  missing: string[]
}

/** 供应商材料六组的扩展名白名单 (乙4, Q6 定案 pdf/jpg/jpeg/png): 与抽屉 accept、后端 FileStore
 * biz=supplier 闸同一份; 其他六域 (settle/reim/ar/contract/flow/kbfile) 不设限照旧 */
const SUPPLIER_FILE_EXTS = ['pdf', 'jpg', 'jpeg', 'png']

/** 人事员工材料扩展名白名单: 与后端 FileConstants.PERSONNEL_UPLOAD_EXTS 逐字一致 */
const PERSONNEL_FILE_EXTS = ['jpeg', 'jpg', 'png', 'pdf', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx']

/** 末段扩展名小写 (无扩展名 = 空串); mock/真两轨同一判定 */
function extOf(name: string): string {
  const dot = name.lastIndexOf('.')
  return dot < 0 ? '' : name.slice(dot + 1).toLowerCase()
}

/** 上传前置拦: 返回人话拒因, 空串 = 放行。personnelMaxMb = 人事单文件上限现值 (业务参数, 调用方传入) */
export function uploadRejectReason(biz: FileBiz, file: { name: string, size: number }, personnelMaxMb: number): string {
  // 供应商六组白名单在 mock 轨也拦 —— 两轨同一行为, 违规理由当堂可见 (后端 FILE-0006 兜底)
  if (biz === 'supplier' && !SUPPLIER_FILE_EXTS.includes(extOf(file.name))) {
    return `「${file.name}」不是支持的格式，只收 pdf / jpg / png`
  }
  // 人事材料白名单 + 体积上限同理先拦一道, 免得白传到后端才吃 FILE 闸 (P0 人员域口径)
  if (biz === 'personnel' && !PERSONNEL_FILE_EXTS.includes(extOf(file.name))) {
    return `「${file.name}」不是支持的格式，只收图片 / pdf / office 文档`
  }
  if (biz === 'personnel' && file.size > personnelMaxMb * 1024 * 1024) {
    return `「${file.name}」超过单文件上限 ${personnelMaxMb}MB`
  }
  return ''
}
