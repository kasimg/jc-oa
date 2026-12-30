// 附件文件通道单测 (E5, 契约 docs/api-contracts/file.md)
// uploadFile 双轨同签名: on=false (mock 轨) 必须零网络且 path 归空串 —— 否则「写内存、传实体」
// 会在盘上留下无主文件; on=true 走 FormData (绝不能带 JSON Content-Type, boundary 归浏览器)
// fileUrl: path 空 = 无实体件 (E5 前的历史档), 返回空串让视图不给下载入口
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { fileUrl } from '@/utils/file'
import { uploadFile } from '@/api/upload'
import { uploadAttach } from '@/data/attach'

function fakeFile(name = '结算单(盖章) 7月.pdf', size = 20480): File {
  return new File([new Uint8Array(size)], name, { type: 'application/pdf' })
}

describe('附件上传通道 uploadFile', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('mock 轨不发任何请求, 原样返回元数据且 path 为空串', async () => {
    const meta = await uploadFile(false, 'settle', fakeFile())
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(meta).toEqual({ name: '结算单(盖章) 7月.pdf', size: 20480, type: 'application/pdf', path: '' })
  })

  it('API 轨发 multipart FormData(biz+file) 并解包 data 回传四键', async () => {
    fetchSpy.mockResolvedValue({
      ok: true,
      // size 线上是字符串 (全局 Jackson Long→String, E4 踩过的坑), 通道内归一成 number
      json: async () => ({
        code: 'OK',
        message: '成功',
        data: { name: '发票.png', size: '4096', type: 'image/png', path: 'reim/202609/aabbccddeeff_发票.png' },
      }),
    })
    const meta = await uploadFile(true, 'reim', new File([new Uint8Array(4096)], '发票.png', { type: 'image/png' }))
    const [url, init] = fetchSpy.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/file/upload')
    expect(init.method).toBe('POST')
    // 关键: 不能显式设 Content-Type, 否则 boundary 丢失、后端解析不到 multipart
    expect(init.headers).toBeUndefined()
    const form = init.body as FormData
    expect(form).toBeInstanceOf(FormData)
    expect(form.get('biz')).toBe('reim')
    expect((form.get('file') as File).name).toBe('发票.png')
    expect(meta).toEqual({ name: '发票.png', size: 4096, type: 'image/png', path: 'reim/202609/aabbccddeeff_发票.png' })
    expect(fileUrl(meta.path)).toContain('/api/file/download?path=reim%2F')
  })

  it('审批附件域 (审批解耦刀): 走 /file/upload-approval 登录口, 不带 biz 参且 path 原样回传', async () => {
    fetchSpy.mockResolvedValue({
      ok: true,
      json: async () => ({
        code: 'OK',
        message: '成功',
        data: { name: '报价单.pdf', size: 1024, type: 'application/pdf', path: 'approval/202610/aabbccddeeff_报价单.pdf' },
      }),
    })
    const meta = await uploadFile(true, 'approval', fakeFile('报价单.pdf', 1024))
    const [url, init] = fetchSpy.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/file/upload-approval')
    expect([...(init.body as FormData).keys()]).toEqual(['file']) // biz 服务端固定, 不收参
    expect(meta.path).toBe('approval/202610/aabbccddeeff_报价单.pdf')
  })

  it('L11: supplier 域开档 (供应商材料抽屉), biz=supplier 随提交走且 path 原样回传', async () => {
    fetchSpy.mockResolvedValue({
      ok: true,
      json: async () => ({
        code: 'OK',
        message: '成功',
        data: { name: '执照.pdf', size: 2048, type: 'application/pdf', path: 'supplier/202610/aabbccddeeff_执照.pdf' },
      }),
    })
    const meta = await uploadFile(true, 'supplier', fakeFile('执照.pdf', 2048))
    const form = (fetchSpy.mock.calls[0] as [string, RequestInit])[1].body as FormData
    expect(form.get('biz')).toBe('supplier')
    expect(meta.path).toBe('supplier/202610/aabbccddeeff_执照.pdf')
  })

  it('HTTP 层失败抛错而不静默返回空 path (调用方弹窗提示可重试, 文案走 OPT-01 统一契约)', async () => {
    fetchSpy.mockResolvedValue({ ok: false, status: 500, json: async () => ({ code: 'SYS-500', message: '系统繁忙，请稍后重试' }) })
    await expect(uploadFile(true, 'ar', fakeFile())).rejects.toThrow('系统繁忙，请稍后重试')
  })

  it('业务码 (FILE-0002/COMMON-0001) 仍是 200, 由本通道按 code 抛后端文案给视图', async () => {
    fetchSpy.mockResolvedValue({
      ok: true,
      json: async () => ({ code: 'FILE-0002', message: '请选择要上传的文件', data: null }),
    })
    // data 为 null 时不能返回一个无 path 的假元数据, 否则视图写出一条永远下载不了的附件
    await expect(uploadFile(true, 'ar', fakeFile())).rejects.toThrow('请选择要上传的文件')
  })
})

describe('下载直链 fileUrl', () => {
  it('空 path 一律空串 (mock 轨档 / E5 前历史元数据档)', () => {
    expect(fileUrl('')).toBe('')
    expect(fileUrl(undefined)).toBe('')
    expect(fileUrl(null)).toBe('')
  })

  it('相对路径整体百分号编码 (中文与空格不进 query 裸字符)', () => {
    const href = fileUrl('settle/202609/aabbccddeeff_结算单(盖章) 7月.pdf')
    expect(href).toBe('/api/file/download?path=settle%2F202609%2Faabbccddeeff_%E7%BB%93%E7%AE%97%E5%8D%95(%E7%9B%96%E7%AB%A0)%207%E6%9C%88.pdf')
  })
})

describe('上传前置拦 (data/attach 出口, 口径 biz/attach): 乙4 供应商白名单 + P0 人事白名单/体积', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('pdf/jpg/jpeg/png 四式放行且大小写不敏感', async () => {
    for (const name of ['执照.pdf', '基地.JPG', '身份証.jpeg', 'logo.PNG']) {
      const meta = await uploadAttach(false, 'supplier', fakeFile(name))
      expect(meta.path).toBe('')
      expect(fetchSpy).not.toHaveBeenCalled()
    }
  })

  it('白名单外 (txt/doc/无扩展名) 两轨都拒, 理由点名只收 pdf/jpg/png', async () => {
    for (const name of ['材料.txt', '报告.docx', '无扩展名']) {
      await expect(uploadAttach(false, 'supplier', fakeFile(name)))
        .rejects.toThrow('只收 pdf / jpg / png')
      await expect(uploadAttach(true, 'supplier', fakeFile(name)))
        .rejects.toThrow('只收 pdf / jpg / png')
    }
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('其他五域不设限照旧 (settle 收 txt 不拦)', async () => {
    const meta = await uploadAttach(false, 'settle', fakeFile('notes.txt'))
    expect(meta.name).toBe('notes.txt')
  })

  it('P0 人事材料: 白名单外与超单文件上限 (业务参数兜底 10MB) 两轨都拒, 白名单内放行', async () => {
    await expect(uploadAttach(false, 'personnel', fakeFile('简历.txt'))).rejects.toThrow('只收图片 / pdf / office 文档')
    await expect(uploadAttach(true, 'personnel', fakeFile('合同.pdf', 11 * 1024 * 1024))).rejects.toThrow('超过单文件上限 10MB')
    const meta = await uploadAttach(false, 'personnel', fakeFile('合同.docx'))
    expect(meta.path).toBe('')
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})
