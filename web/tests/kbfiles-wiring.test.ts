// 公司资料数据层单测 (KB6 读轨 + KB7 写轨) — 行形状归一 + 双轨换水/写链接线 (assets-wiring 同款形态)
// ① mock 轨 ('mock' 显式): KBFILES 初始空 (本域零种子, 演示行走冒烟/手测), 模块自挂零网络;
// ② API 轨 ('kbfiles' 单域): 假 fetch 回 GET /api/kbfiles 壳 {rows, hiddenColumns} ——
//    十字段行归一 (Long id/createdBy 字符串化直存 / files 非 JSON 数组退化 [] / size 兜 number /
//    可空文本兜空串 / assign 双空=全员 / canDownload 缺键兜 true, 2026-12-15 下载分配),
//    rows=null (supplier denyBases 整键不发) 保持现值不清空 (OPT-18),
//    业务失败 makeBoot 挂 BOOT_ERRORS['kbfiles'] 显式警示不回落 (L23);
// ③ 写轨 (KB7): save 回 {row} 新行 unshift 保「新在前」/编辑原位覆写, 业务失败抛原句不动数组;
//    DELETE /api/kbfile/delete?id= 成功就地移除, mock 轨不发请求就地移除;
//    focus 聚焦纯函数 (focusIdOf 缺参空串 / focusPageOf 页码计算)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import * as mod0 from '@/data/kbfiles'
import { focusIdOf, focusPageOf, KBFILES_API_ON, removeKbFile, rowToKbFile } from '@/data/kbfiles'

type Call = { url: string }
type ReqInit = { method?: string, body?: unknown }

const wireRow = {
  id: '9102', title: '合同模板 B', cat: '合同模板', note: '',
  files: [{ path: 'kbfile/202610/aa.pdf', name: '合同.pdf', size: 1024, type: 'application/pdf' }],
  createdBy: '62', createdAt: '2026-10-19 15:00:00', updatedAt: '2026-10-19 15:00:00',
}

describe('kbfiles 行形状归一 (rowToKbFile)', () => {
  it('行字段直存: Long id/createdBy 字符串化原样、files 四键透传、size 保 number、缺 assign/部门/姓名兜空', () => {
    const r = rowToKbFile(wireRow)
    expect(r).toEqual({
      id: '9102', title: '合同模板 B', cat: '合同模板', note: '',
      files: [{ path: 'kbfile/202610/aa.pdf', name: '合同.pdf', size: 1024, type: 'application/pdf' }],
      assign: { deptIds: [], userIds: [], roleIds: [] }, canDownload: true,
      createdBy: '62', createdByName: '', createdByDeptId: '', createdByDeptName: '',
      createdAt: '2026-10-19 15:00:00', updatedAt: '2026-10-19 15:00:00',
    })
    expect(typeof r.files[0]?.size).toBe('number')
  })

  it('assign/canDownload/上传人部门归一 (2026-12-22): 三维 id 数组字符串化去空, 非对象退化空, canDownload 只认显式 false', () => {
    const r = rowToKbFile({
      ...wireRow,
      assign: { deptIds: [7, '8', null], userIds: ['62'], roleIds: ['3', null, 4] }, canDownload: false,
      createdByName: '张三', createdByDeptId: 9, createdByDeptName: '技术部',
    })
    expect(r.assign).toEqual({ deptIds: ['7', '8'], userIds: ['62'], roleIds: ['3', '4'] })
    expect(r.canDownload).toBe(false)
    expect(r.createdByName).toBe('张三')
    expect(r.createdByDeptId).toBe('9')
    expect(r.createdByDeptName).toBe('技术部')
    const bad = rowToKbFile({ ...wireRow, assign: 'not-object', canDownload: undefined })
    expect(bad.assign).toEqual({ deptIds: [], userIds: [], roleIds: [] })
    expect(bad.canDownload).toBe(true)
  })

  it('缺键/空值兜底: null 文本归空串, files 非数组退化 [], size 字符串/缺失归 0', () => {
    const r = rowToKbFile({
      id: 1, title: null, cat: undefined,
      files: 'not-json', createdBy: null, createdAt: null, updatedAt: undefined,
    })
    expect(r.id).toBe('1')
    expect(r.title).toBe('')
    expect(r.cat).toBe('')
    expect(r.files).toEqual([])
    expect(r.createdBy).toBe('')
    expect(r.createdAt).toBe('')
    expect(r.updatedAt).toBe('')
  })

  it('files 行内缺键兜底: size 字符串数字转 number, 全缺归 0', () => {
    const r = rowToKbFile({ id: '2', title: 't', files: [{ name: 'a.pdf' }, { name: 'b.pdf', size: '2048' }] })
    expect(r.files).toEqual([
      { path: '', name: 'a.pdf', size: 0, type: '' },
      { path: '', name: 'b.pdf', size: 2048, type: '' },
    ])
  })
})

describe('kbfiles mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 模块自挂零网络 (本域零种子, 初始空)", async () => {
    expect(KBFILES_API_ON).toBe(false)
    // mock 轨不换水不留痕 —— 数组形状由 API 轨测试覆写, 这里只钉开关与零网络
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('kbfiles API 轨换水', () => {
  /** 换轨靠「先设 env + 再动态 import」: kbfiles 模块作用域自挂的 ensureKbfilesBoot 才带假 fetch 跑 */
  async function importApiTrack(calls: Call[], shell: unknown): Promise<typeof import('@/data/kbfiles')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'kbfiles')
    vi.stubGlobal('fetch', vi.fn().mockImplementation((input: unknown) => {
      calls.push({ url: String(input) })
      return Promise.resolve({
        ok: true,
        status: 200,
        json: async () => (typeof shell === 'object' && shell !== null && 'code' in (shell as Record<string, unknown>)
          ? shell
          : { code: 'OK', message: 'ok', data: shell }),
      })
    }))
    const mod = await import('@/data/kbfiles')
    return mod
  }

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('一发换水: 八字段行原地覆写不换引用, rows=null 保持现值不清空 (OPT-18)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, { rows: [wireRow] })
    expect(mod.KBFILES_API_ON).toBe(true)
    const ref = mod.KBFILES
    await mod.ensureKbfilesBoot() // 模块自挂的同一 promise 去重
    expect(calls.filter((c) => c.url === '/api/kbfiles')).toHaveLength(1)
    expect(ref).toBe(mod.KBFILES)
    expect(ref).toHaveLength(1)
    expect(ref[0]).toMatchObject({ id: '9102', title: '合同模板 B', createdBy: '62' })
    expect(ref[0]?.files[0]).toEqual({ path: 'kbfile/202610/aa.pdf', name: '合同.pdf', size: 1024, type: 'application/pdf' })

    const calls2: Call[] = []
    const mod2 = await importApiTrack(calls2, { rows: null })
    await mod2.ensureKbfilesBoot()
    expect(mod2.KBFILES).toHaveLength(0) // L23 真轨初始空, rows=null 保持现值 (空数组) 不清不再造
  })

  it('业务失败 (HTTP 200 + code≠OK): makeBoot 挂域级错误, 数组保持空不回落 (L23)', async () => {
    const calls: Call[] = []
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const mod = await importApiTrack(calls, { code: 'AUTH-403', message: '没有权限', data: null })
    await mod.ensureKbfilesBoot()
    expect(mod.KBFILES).toHaveLength(0)
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(BOOT_ERRORS.kbfiles).toContain('没有权限')
    warnSpy.mockRestore()
  })
})

describe('kbfiles 写轨 (KB7)', () => {
  /** API 轨: importApiTrack 同款, 但让每次 fetch 独立应答 (URL 分流) */
  async function importWriteTrack(respond: (url: string, init: ReqInit) => unknown): Promise<typeof import('@/data/kbfiles')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'kbfiles')
    vi.stubGlobal('fetch', vi.fn().mockImplementation((input: unknown, init?: ReqInit) => {
      const url = String(input).replace(/^.*?\/api/, '/api')
      const body = respond(url, init ?? {})
      return Promise.resolve({
        ok: true,
        status: 200,
        json: async () => (typeof body === 'object' && body !== null && 'code' in (body as Record<string, unknown>)
          ? body
          : { code: 'OK', message: 'ok', data: body }),
      })
    }))
    return import('@/data/kbfiles')
  }

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('save 新增 (id 空): POST /api/kbfile/save, 回值 {row} unshift 保「新在前」', async () => {
    const mod = await importWriteTrack((url) => {
      expect(url).toBe('/api/kbfile/save')
      return {
        code: 'OK', message: 'ok',
        data: { row: { id: '9103', title: '新资料', cat: '制度定稿', note: '', files: [], createdBy: '62', createdAt: '2026-10-19 16:00:00', updatedAt: '2026-10-19 16:00:00' } },
      }
    })
    const row = await mod.saveKbFile({ id: '', title: '新资料', cat: '制度定稿', note: '', files: [] })
    expect(row.id).toBe('9103')
    expect(mod.KBFILES.map((r) => r.id)).toEqual(['9103']) // 空数组 unshift 即唯一行
    // 再存一笔 (服务端分配新 id 9104): unshift 后新行恒在前 (id desc 口径由服务端保, 前端只保 unshift 位置)
    vi.stubGlobal('fetch', vi.fn().mockImplementation(() => Promise.resolve({
      ok: true, status: 200,
      json: async () => ({ code: 'OK', message: 'ok', data: { row: { id: '9104', title: '更新资料', cat: '其他', note: '', files: [], createdBy: '62', createdAt: '2026-10-19 16:30:00', updatedAt: '2026-10-19 16:30:00' } } }),
    })))
    await mod.saveKbFile({ id: '', title: '更新资料', cat: '其他', note: '', files: [] })
    expect(mod.KBFILES.map((r) => r.id)).toEqual(['9104', '9103'])
  })

  it('save 编辑 (id 非空): 原位覆写不换行序, files 全量新数组透传', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/save')
      expect(String(init.body)).toContain('"id":"9102"')
      return {
        code: 'OK', message: 'ok',
        data: { row: { id: '9102', title: '改过的标题', cat: '其他', note: '改过', files: [{ path: 'kbfile/x/b.pdf', name: 'b.pdf', size: 2, type: 'application/pdf' }], createdBy: '62', createdAt: '2026-10-19 15:00:00', updatedAt: '2026-10-19 17:00:00' } },
      }
    })
    mod.KBFILES.splice(0, mod.KBFILES.length, rowToKbFile(wireRow)) // 预置一行 (id=9102)
    await mod.saveKbFile({ id: '9102', title: '改过的标题', cat: '其他', note: '改过', files: [{ path: 'kbfile/x/b.pdf', name: 'b.pdf', size: 2, type: 'application/pdf' }] })
    expect(mod.KBFILES).toHaveLength(1)
    expect(mod.KBFILES[0]).toMatchObject({ id: '9102', title: '改过的标题', note: '改过' })
    expect(mod.KBFILES[0]?.files).toEqual([{ path: 'kbfile/x/b.pdf', name: 'b.pdf', size: 2, type: 'application/pdf' }])
  })

  it('save 业务失败 (code≠OK): 抛服务端原句, 数组零变化', async () => {
    const mod = await importWriteTrack(() => ({ code: 'KBF-0001', message: '标题不能为空', data: null }))
    mod.KBFILES.splice(0, mod.KBFILES.length, rowToKbFile(wireRow))
    await expect(mod.saveKbFile({ id: '', title: '', cat: '其他', note: '', files: [] })).rejects.toThrow('标题不能为空')
    expect(mod.KBFILES).toHaveLength(1)
    expect(mod.KBFILES[0]?.title).toBe('合同模板 B')
  })

  it('save 回值缺 row: 折「保存规章制度失败」不落数组', async () => {
    const mod = await importWriteTrack(() => ({ code: 'OK', message: 'ok', data: {} }))
    await expect(mod.saveKbFile({ id: '', title: 't', cat: '其他', note: '', files: [] })).rejects.toThrow('保存规章制度失败')
    expect(mod.KBFILES).toHaveLength(0)
  })

  it('assign (2026-12-22): POST /api/kbfile/assign 回值 {row} 原位覆写, roleIds 透传, 三维全空 = 仅上传人可见', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/assign')
      expect(init.method).toBe('POST')
      expect(String(init.body)).toContain('"deptIds":[]')
      expect(String(init.body)).toContain('"roleIds":["7"]')
      expect(String(init.body)).toContain('"userIds":["62"]')
      return {
        code: 'OK', message: 'ok',
        data: { row: { ...wireRow, assign: { deptIds: [], userIds: ['62'], roleIds: ['7'] }, canDownload: false } },
      }
    })
    mod.KBFILES.splice(0, mod.KBFILES.length, rowToKbFile(wireRow))
    const row = await mod.assignKbFile({ id: '9102', deptIds: [], userIds: ['62'], roleIds: ['7'] })
    expect(row.assign).toEqual({ deptIds: [], userIds: ['62'], roleIds: ['7'] })
    // 分配给他人后自己不可见 → 后端裁行同口径移除
    expect(mod.KBFILES).toHaveLength(0)
  })

  it('assign 业务失败 (code≠OK): 抛服务端原句, 数组零变化', async () => {
    const mod = await importWriteTrack(() => ({ code: 'KBF-0003', message: '规章制度不存在或已删除', data: null }))
    mod.KBFILES.splice(0, mod.KBFILES.length, rowToKbFile(wireRow))
    await expect(mod.assignKbFile({ id: '999999', deptIds: [], userIds: [], roleIds: [] }))
      .rejects.toThrow('规章制度不存在或已删除')
    expect(mod.KBFILES).toHaveLength(1)
    expect(mod.KBFILES[0]?.assign).toEqual({ deptIds: [], userIds: [], roleIds: [] })
  })

  it('assignKbFiles 批量 (2026-12-22): POST /api/kbfile/assign/batch 回 {rows} 逐行回灌', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/assign/batch')
      expect(init.method).toBe('POST')
      expect(String(init.body)).toContain('"ids":["9102","9103"]')
      expect(String(init.body)).toContain('"roleIds":["7"]')
      return {
        code: 'OK', message: 'ok',
        data: {
          rows: [
            { ...wireRow, id: '9102', assign: { deptIds: [], userIds: [], roleIds: ['7'] } },
            { ...wireRow, id: '9103', title: '第二份', assign: { deptIds: [], userIds: [], roleIds: ['7'] } },
          ],
        },
      }
    })
    mod.KBFILES.splice(0, mod.KBFILES.length, rowToKbFile(wireRow), rowToKbFile({ ...wireRow, id: '9103' }))
    const rows = await mod.assignKbFiles({ ids: ['9102', '9103'], deptIds: [], userIds: [], roleIds: ['7'] })
    expect(rows).toHaveLength(2)
    expect(mod.KBFILES.map((r) => r.assign.roleIds)).toEqual([['7'], ['7']])
  })

  it('loadKbfileAssignOptions (2026-12-22): GET /api/kbfile/assign-options 角色/成员映射归一', async () => {
    const mod = await importWriteTrack((url) => {
      expect(url).toBe('/api/kbfile/assign-options')
      return {
        code: 'OK', message: 'ok',
        data: {
          rows: {
            roles: [{ id: 7, name: '商务' }, { id: null, name: '坏行' }],
            members: [{ userId: 62, roleIds: [7, '8', null] }, { userId: null, roleIds: [7] }],
          },
        },
      }
    })
    await mod.loadKbfileAssignOptions()
    expect(mod.KBFILE_ASSIGN_ROLES).toEqual([{ id: '7', name: '商务' }])
    expect(mod.KBFILE_USER_ROLES).toEqual([{ userId: '62', roleIds: ['7', '8'] }])
  })

  it('remove (API 轨): DELETE /api/kbfile/delete?id= 成功就地移除', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/delete?id=9102')
      expect(init.method).toBe('DELETE')
      return { code: 'OK', message: 'ok', data: { id: 9102 } }
    })
    mod.KBFILES.splice(0, mod.KBFILES.length, rowToKbFile(wireRow))
    await mod.removeKbFile('9102')
    expect(mod.KBFILES).toHaveLength(0)
  })

  it('remove 业务失败 (AUTH-403 删他人无点): 抛原句, 行保留', async () => {
    const mod = await importWriteTrack(() => ({ code: 'AUTH-403', message: '没有删除任意人资料的权限', data: null }))
    mod.KBFILES.splice(0, mod.KBFILES.length, rowToKbFile(wireRow))
    await expect(mod.removeKbFile('9102')).rejects.toThrow('没有删除任意人资料的权限')
    expect(mod.KBFILES).toHaveLength(1)
  })

  it('remove mock 轨: 不发请求就地移除 (本域零种子, 视图删的都是真轨行)', async () => {
    const fetchSpy = vi.fn()
    vi.stubGlobal('fetch', fetchSpy)
    mod0.KBFILES.splice(0, mod0.KBFILES.length, rowToKbFile(wireRow))
    await removeKbFile('9102')
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(mod0.KBFILES).toHaveLength(0)
    vi.unstubAllGlobals()
  })
})

describe('fileZipUrl 打包下载直链 (2026-12-16 测后改单)', () => {
  it('biz/id 双参编码拼装, id 空串不给链接', async () => {
    const { fileZipUrl } = await import('@/utils/file')
    expect(fileZipUrl('kbfile', '9102')).toBe('/api/file/zip?biz=kbfile&id=9102')
    expect(fileZipUrl('kbfile', '')).toBe('')
    expect(fileZipUrl('kbfile', null)).toBe('')
    expect(fileZipUrl('kbfile', 'a b')).toBe('/api/file/zip?biz=kbfile&id=a%20b')
  })
})

describe('kbfiles focus 聚焦纯函数 (KB7)', () => {
  it('focusIdOf: 缺参/空串/纯空白 = 无聚焦意图 (空串), 有值原样透传', () => {
    expect(focusIdOf({})).toBe('')
    expect(focusIdOf({ focus: '' })).toBe('')
    expect(focusIdOf({ focus: '   ' })).toBe('')
    expect(focusIdOf({ focus: '9102' })).toBe('9102')
    expect(focusIdOf({ focus: 9102 })).toBe('9102')
  })

  it('focusPageOf: 行号 → 1-based 页码, 首行=第 1 页, 页尾=同页, 越页首=下一页', () => {
    expect(focusPageOf(0, 20)).toBe(1)
    expect(focusPageOf(19, 20)).toBe(1)
    expect(focusPageOf(20, 20)).toBe(2)
    expect(focusPageOf(45, 20)).toBe(3)
  })

  it('focusPageOf: 找不到 (index=-1) 或 pageSize 非法 = null', () => {
    expect(focusPageOf(-1, 20)).toBeNull()
    expect(focusPageOf(0, 0)).toBeNull()
    expect(focusPageOf(0, -5)).toBeNull()
  })
})
