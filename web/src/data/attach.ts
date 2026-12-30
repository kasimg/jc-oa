// 附件上传 + 识别的 data 层出口 (2026-11-07 web api 分层刀): src/api 只许 data 层引用 (红线 A16) ——
// 主站十个上传点 (审批/汇报/应收/结算/合同/供应商/公司资料/人事/报销 + 供应商识别填表) 一律吃这里, 不按域各写一份。
// 通道细节 (双轨同签名、30MB 总闸、专用登录口、业务码抛后端原句、size 宽度归一) 仍住 api/upload、api/ocr;
// 本模块只管发请求前的前置拦 (口径 biz/attach, 两轨同判) 与人事单文件上限的业务参数兜底注册。
import { ocrExtract } from '@/api/ocr'
import { uploadFile } from '@/api/upload'
import { uploadRejectReason, type FileBiz, type OcrDocType, type OcrExtractResult, type UploadMeta } from '@/biz/attach'
import { appParam, registerFallback } from '@/data/appParams'

/** 人事单文件上限 MB 兜底 (后端 oa.upload.personnel-max-file-mb 代码默认同值; 配置覆盖经 /api/config 下发) */
export const PERSONNEL_MAX_FILE_MB = 10
registerFallback('upload.personnelMaxFileMb', PERSONNEL_MAX_FILE_MB)

/** 上传附件: on = **消费域**的轨开关 (上传与写链同档; mock 轨不发请求、回元数据 + 空 path);
 *  前置拦不过直接抛人话, 视图照旧 toast / 行内红字 */
export async function uploadAttach(on: boolean, biz: FileBiz, file: File): Promise<UploadMeta> {
  const why = uploadRejectReason(biz, file, appParam('upload.personnelMaxFileMb'))
  if (why) throw new Error(why)
  return uploadFile(on, biz, file)
}

/** 识别提取 (path = 已上传的 supplier / ar 域附件相对路径): 只回建议值, 失败抛后端原句 */
export async function recognizeAttach(type: OcrDocType, path: string): Promise<OcrExtractResult> {
  return ocrExtract(type, path)
}
