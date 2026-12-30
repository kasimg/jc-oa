// 附件纯件单源 (2026-11-07 web api 分层刀): API 基址、下载/预览直链拼装、上传体积上限 —— 只拼字符串、只出常量,
// 不发请求。自 api/http (BASE/fileUrl/previewUrl) 与 api/upload (MAX_FILE_MB) 搬家而来: src/api 只许 data 层引用,
// 视图/组件直引本模块; api 层要用时反过来引这里 (http 请求前缀、upload 前端先拦吃同一份口径)。

/** API 基址: api/http 请求前缀与附件直链同一份 (VITE_API_BASE 缺省 /api) */
export const API_BASE: string = import.meta.env.VITE_API_BASE ?? '/api'

/** 单文件上限 MB (FX8 放宽 30MB 收 VI 源文件/扫描册子): 与 server application.yml multipart.max-file-size
 * 同一条口径, 两处同批改 —— 各页「单个不超过 NMB」文案也从这条推, 别出现「按钮说 30、报错说 10」 */
export const MAX_FILE_MB = 30

/** 附件下载直链: path 空串 = 库里有元数据但无实体件 (mock 轨档 / E5 前的历史行), 视图据此不给链接 */
export const fileUrl = (path?: string | null): string =>
  path ? `${API_BASE}/file/download?path=${encodeURIComponent(path)}` : ''

/** 附件 inline 预览直链 (KB5): 同 download 的归属闸, 差异仅 Content-Disposition inline ——
 *  pdf/图片浏览器原生渲染, office 格式浏览器不认改走 fileUrl 转下载 (KB7 预览边界轻方案) */
export const previewUrl = (path?: string | null): string =>
  path ? `${API_BASE}/file/preview?path=${encodeURIComponent(path)}` : ''

/** 按域打包下载直链 (2026-12-16 公司资料分配测后改单): 多附件服务端 zip 一包,
 *  归属行闸在域 SPI (与单件 download 同闸); id 空串不给链接 */
export const fileZipUrl = (biz: string, id?: string | null): string =>
  id ? `${API_BASE}/file/zip?biz=${encodeURIComponent(biz)}&id=${encodeURIComponent(id)}` : ''
