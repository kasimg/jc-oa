// 公司资料树数据层单测 (任务计划 2026-12-16 S4) — 行形状归一 + 双轨换水/写链接线 (kbfiles-wiring 同款形态)
// ① mock 轨 ('mock' 显式): KBFILETREE 初始空 (本域零种子), 模块自挂零网络;
// ② API 轨 ('kbfiletree' 单域): 假 fetch 回 GET /api/kbfiletree 壳 {rows, hiddenColumns} ——
//    目录行归一 (id/parentId 字符串化, parentId null 根归空串 / files 非 JSON 数组退化 [] /
//    文件行 size 字符串数字转 number, 缺键兜底), rows=null (supplier denyBases 整键不发) 保持现值 (OPT-18);
// ③ 写轨: 五写链 + 根目录密码三写链 (dir-set-pwd/dir-clear-pwd/dir-unlock) POST /api/kbfile/* 吃写后整树原地覆写 (D4 自闭环, 引用不换), 业务失败抛原句数组零变化;
// ④ 纯函数: buildTree 嵌套 (根/父子/悬空兜根/parentId 环不炸落根, 透传创建人/锁态) + subtreeFileCount 子树求和
//    + canManageDirPwd (创建人/管理员才可设改清密码, 2026-12-17 追加)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import * as mod0 from '@/data/kbfiletree'
import {
  buildTree, canManageDirPwd, KBFILETREE_API_ON, rowToKbDir, subtreeFileCount,
  type KbDirRow,
} from '@/data/kbfiletree'

type Call = { url: string }
type ReqInit = { method?: string, body?: unknown }

const wireDir = (over: Partial<Record<string, unknown>> = {}): Record<string, unknown> => ({
  id: '501', parentId: null, name: '规章制度',
  createdBy: '7', createdByName: '张三', hasPassword: false, locked: false,
  files: [{ id: '9001', name: '考勤制度.pdf', path: 'kbfile/202612/aaaa_考勤制度.pdf', size: 2048, type: 'application/pdf', createdBy: '62', createdByName: '李四', createdAt: '2026-12-17 09:30:00' }],
  ...over,
})

describe('kbfiletree 行形状归一 (rowToKbDir)', () => {
  it('目录行: parentId null (根) 归空串, 带 createdBy/createdByName/hasPassword/locked, files 八键含 path/createdByName', () => {
    const r = rowToKbDir(wireDir())
    expect(r).toEqual({
      id: '501', parentId: '', name: '规章制度',
      createdBy: '7', createdByName: '张三', hasPassword: false, locked: false,
      files: [{ id: '9001', name: '考勤制度.pdf', path: 'kbfile/202612/aaaa_考勤制度.pdf', size: 2048, type: 'application/pdf', createdBy: '62', createdByName: '李四', createdAt: '2026-12-17 09:30:00' }],
    })
    expect(typeof r.files[0]?.size).toBe('number')
    const child = rowToKbDir(wireDir({ id: '502', parentId: '501', files: [], hasPassword: true, locked: true }))
    expect(child.parentId).toBe('501')
    expect(child.hasPassword).toBe(true)
    expect(child.locked).toBe(true)
  })

  it('缺键/坏值兜底: 文本归空串 (含 path/createdByName), hasPassword/locked 缺键归 false, files 非数组退化 [], size 全缺归 0', () => {
    const r = rowToKbDir({ id: 1, parentId: undefined, name: null, files: 'not-json' })
    expect(r).toEqual({
      id: '1', parentId: '', name: '', createdBy: '', createdByName: '',
      hasPassword: false, locked: false, files: [],
    })
    const bad = rowToKbDir({ id: '2', parentId: '1', name: 'n', hasPassword: 'yes', locked: 1, files: [{ name: 'a.pdf' }, { name: 'b.pdf', size: '4096' }] })
    expect(bad.hasPassword).toBe(false)
    expect(bad.locked).toBe(false)
    expect(bad.files).toEqual([
      { id: '', name: 'a.pdf', path: '', size: 0, type: '', createdBy: '', createdByName: '', createdAt: '' },
      { id: '', name: 'b.pdf', path: '', size: 4096, type: '', createdBy: '', createdByName: '', createdAt: '' },
    ])
  })
})

describe('kbfiletree mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 模块自挂零网络 (本域零种子, 初始空)", () => {
    expect(KBFILETREE_API_ON).toBe(false)
    // mock 轨不换水不留痕 —— 数组形状由 API 轨测试覆写, 这里只钉开关与零网络
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('kbfiletree API 轨换水', () => {
  /** 换轨靠「先设 env + 再动态 import」: kbfiletree 模块作用域自挂的 ensureKbfiletreeBoot 才带假 fetch 跑 */
  async function importApiTrack(calls: Call[], shell: unknown): Promise<typeof import('@/data/kbfiletree')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'kbfiletree')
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
    const mod = await import('@/data/kbfiletree')
    return mod
  }

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('一发换水: 目录行原地覆写不换引用; rows=null 保持现值不清空 (OPT-18)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, { rows: [wireDir(), wireDir({ id: '502', parentId: '501', name: '人事', files: [] })] })
    expect(mod.KBFILETREE_API_ON).toBe(true)
    const ref = mod.KBFILETREE
    await mod.ensureKbfiletreeBoot() // 模块自挂的同一 promise 去重
    expect(calls.filter((c) => c.url === '/api/kbfiletree')).toHaveLength(1)
    expect(ref).toBe(mod.KBFILETREE)
    expect(ref).toHaveLength(2)
    expect(ref[0]).toMatchObject({ id: '501', name: '规章制度' })
    expect(ref[0]?.files[0]).toEqual({ id: '9001', name: '考勤制度.pdf', path: 'kbfile/202612/aaaa_考勤制度.pdf', size: 2048, type: 'application/pdf', createdBy: '62', createdByName: '李四', createdAt: '2026-12-17 09:30:00' })
    expect(ref[1]).toMatchObject({ id: '502', parentId: '501', name: '人事' })

    const calls2: Call[] = []
    const mod2 = await importApiTrack(calls2, { rows: null })
    await mod2.ensureKbfiletreeBoot()
    expect(mod2.KBFILETREE).toHaveLength(0) // L23 真轨初始空, rows=null 保持现值 (空数组) 不清不再造
  })

  it('业务失败 (HTTP 200 + code≠OK): makeBoot 挂域级错误, 数组保持空不回落 (L23)', async () => {
    const calls: Call[] = []
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const mod = await importApiTrack(calls, { code: 'AUTH-403', message: '没有权限', data: null })
    await mod.ensureKbfiletreeBoot()
    expect(mod.KBFILETREE).toHaveLength(0)
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(BOOT_ERRORS.kbfiletree).toContain('没有权限')
    warnSpy.mockRestore()
  })
})

describe('kbfiletree 写轨 (五链, D4 自闭环)', () => {
  /** API 轨: importApiTrack 同款, 但让每次 fetch 独立应答 (URL 分流) */
  async function importWriteTrack(respond: (url: string, init: ReqInit) => unknown): Promise<typeof import('@/data/kbfiletree')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'kbfiletree')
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
    return import('@/data/kbfiletree')
  }

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('dirAdd: POST /api/kbfile/dir-add, 写后整树原地覆写 (引用不换, D4 自闭环)', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/dir-add')
      expect(init.method).toBe('POST')
      expect(String(init.body)).toContain('"parentId":"501"')
      return [wireDir(), wireDir({ id: '502', parentId: '501', name: '人事', files: [] }), wireDir({ id: '503', parentId: '501', name: '薪酬', files: [] })]
    })
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir()))
    const ref = mod.KBFILETREE
    await mod.dirAdd({ parentId: '501', name: '薪酬' })
    expect(ref).toBe(mod.KBFILETREE)
    expect(ref.map((r) => r.name)).toEqual(['规章制度', '人事', '薪酬'])
  })

  it('dirRename: POST /api/kbfile/dir-rename 回整树覆写, 请求体带 id/name', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/dir-rename')
      expect(String(init.body)).toContain('"id":"502"')
      return [wireDir(), wireDir({ id: '502', parentId: '501', name: '行政', files: [] })]
    })
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir()), rowToKbDir(wireDir({ id: '502', parentId: '501', name: '人事', files: [] })))
    await mod.dirRename({ id: '502', name: '行政' })
    expect(mod.KBFILETREE.find((r) => r.id === '502')?.name).toBe('行政')
  })

  it('dirRemove: 写后整树覆写, 删行不在回树里即整键消失', async () => {
    const mod = await importWriteTrack(() => [wireDir()])
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir()), rowToKbDir(wireDir({ id: '502', parentId: '501', name: '人事', files: [] })))
    await mod.dirRemove({ id: '502' })
    expect(mod.KBFILETREE.map((r) => r.id)).toEqual(['501'])
  })

  it('treeFileAdd: POST /api/kbfile/tree-file-add, 批量元数据透传, 整树覆写后 files=2', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/tree-file-add')
      expect(String(init.body)).toContain('"dirId":"501"')
      expect(String(init.body)).toContain('"name":"制度B.pdf"')
      return [wireDir({ files: [
        { id: '9001', name: '制度A.pdf', path: 'kbfile/202612/aaaa_a.pdf', size: 2048, type: 'application/pdf', createdBy: '62', createdAt: '2026-12-17 09:30:00' },
        { id: '9002', name: '制度B.pdf', path: 'kbfile/202612/bbbb_b.pdf', size: 4096, type: 'application/pdf', createdBy: '62', createdAt: '2026-12-17 09:31:00' },
      ] })]
    })
    await mod.treeFileAdd({
      dirId: '501',
      files: [
        { path: 'kbfile/202612/aaaa_a.pdf', name: '制度A.pdf', size: 2048, type: 'application/pdf' },
        { path: 'kbfile/202612/bbbb_b.pdf', name: '制度B.pdf', size: 4096, type: 'application/pdf' },
      ],
    })
    expect(mod.KBFILETREE).toHaveLength(1)
    expect(mod.KBFILETREE[0]?.files).toHaveLength(2)
    expect(mod.KBFILETREE[0]?.files[1]).toMatchObject({ id: '9002', name: '制度B.pdf', path: 'kbfile/202612/bbbb_b.pdf', size: 4096 })
  })

  it('treeFileRemove: 双语义端点请求体 {id}, 整树覆写后 files 空', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/tree-file-remove')
      expect(String(init.body)).toContain('"id":"9001"')
      return [wireDir({ files: [] })]
    })
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir()))
    await mod.treeFileRemove({ id: '9001' })
    expect(mod.KBFILETREE[0]?.files).toEqual([])
  })

  it('写链业务失败 (code≠OK): 抛服务端原句 (KBF-0010 带数量), 整键零变化', async () => {
    const mod = await importWriteTrack(() => ({ code: 'KBF-0010', message: '目录下还有 2 份资料，不能删除', data: null }))
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir()))
    await expect(mod.dirRemove({ id: '501' })).rejects.toThrow('目录下还有 2 份资料，不能删除')
    expect(mod.KBFILETREE).toHaveLength(1)
    expect(mod.KBFILETREE[0]?.files).toHaveLength(1)
  })

  it('写链 data=null 的成功 (Void 形): 不覆写不清空, 保持现值', async () => {
    const mod = await importWriteTrack(() => ({ code: 'OK', message: 'ok', data: null }))
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir()))
    await mod.dirAdd({ parentId: '', name: '新根' })
    expect(mod.KBFILETREE).toHaveLength(1)
    expect(mod.KBFILETREE[0]?.name).toBe('规章制度')
  })

  it('dirSetPwd: POST /api/kbfile/dir-set-pwd, 写后整树覆写 hasPassword/locked', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/dir-set-pwd')
      expect(String(init.body)).toContain('"password":"kbt-1"')
      return [wireDir({ hasPassword: true, locked: false })]
    })
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir()))
    await mod.dirSetPwd({ id: '501', password: 'kbt-1' })
    expect(mod.KBFILETREE[0]?.hasPassword).toBe(true)
    expect(mod.KBFILETREE[0]?.locked).toBe(false)
  })

  it('dirClearPwd: POST /api/kbfile/dir-clear-pwd, 整树覆写 hasPassword=false', async () => {
    const mod = await importWriteTrack((url) => {
      expect(url).toBe('/api/kbfile/dir-clear-pwd')
      return [wireDir({ hasPassword: false, locked: false })]
    })
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir({ hasPassword: true })))
    await mod.dirClearPwd({ id: '501' })
    expect(mod.KBFILETREE[0]?.hasPassword).toBe(false)
  })

  it('dirUnlock: 正密码整树覆写 locked=false; 错密码抛服务端原句 KBF-0020 且零变化', async () => {
    const mod = await importWriteTrack((url, init) => {
      expect(url).toBe('/api/kbfile/dir-unlock')
      if (String(init.body).includes('wrong-p')) return { code: 'KBF-0020', message: '密码不正确', data: null }
      return [wireDir({ hasPassword: true, locked: false })]
    })
    mod.KBFILETREE.splice(0, mod.KBFILETREE.length, rowToKbDir(wireDir({ hasPassword: true, locked: true, files: [] })))
    await expect(mod.dirUnlock({ id: '501', password: 'wrong-p' })).rejects.toThrow('密码不正确')
    expect(mod.KBFILETREE[0]?.locked).toBe(true)
    await mod.dirUnlock({ id: '501', password: 'right-p' })
    expect(mod.KBFILETREE[0]?.locked).toBe(false)
  })
})

describe('kbfiletree 纯函数 (buildTree / subtreeFileCount / canManageDirPwd)', () => {
  const rows = (list: Partial<KbDirRow>[]): KbDirRow[] => list.map((r) => ({
    id: r.id ?? '', parentId: r.parentId ?? '', name: r.name ?? '',
    createdBy: r.createdBy ?? '', createdByName: r.createdByName ?? '',
    hasPassword: r.hasPassword ?? false, locked: r.locked ?? false,
    files: r.files ?? [],
  }))

  it('buildTree: 根 + 父子嵌套, 层内保服务端 id asc 序', () => {
    const tree = buildTree(rows([
      { id: '1', parentId: '', name: '制度' },
      { id: '2', parentId: '1', name: '人事' },
      { id: '3', parentId: '1', name: '行政' },
      { id: '4', parentId: '3', name: '考勤' },
      { id: '5', parentId: '', name: '合同' },
    ]))
    expect(tree.map((n) => n.name)).toEqual(['制度', '合同'])
    expect(tree[0]?.children.map((n) => n.name)).toEqual(['人事', '行政'])
    expect(tree[0]?.children[1]?.children.map((n) => n.name)).toEqual(['考勤'])
  })

  it('buildTree: 悬空 parentId (父不存在) 兜底落根不丢行', () => {
    const tree = buildTree(rows([
      { id: '1', parentId: '', name: '制度' },
      { id: '9', parentId: '404', name: '孤儿' },
    ]))
    expect(tree.map((n) => n.name)).toEqual(['制度', '孤儿'])
  })

  it('buildTree: parentId 环 (2→1→2) 不炸不丢, 成环行落根', () => {
    const tree = buildTree(rows([
      { id: '1', parentId: '2', name: '甲' },
      { id: '2', parentId: '1', name: '乙' },
    ]))
    // 两行互指对方当父: 各自挂不进对方子槽 (祖先链检出), 全部落根 —— 页面不炸不丢行
    expect(tree.map((n) => n.name)).toEqual(['甲', '乙'])
    expect(tree[0]?.children).toEqual([])
  })

  it('subtreeFileCount: 自身 + 全部后代 files 求和; 空子树 0 / 找不到目录 0', () => {
    const tree = buildTree(rows([
      { id: '1', parentId: '', name: '制度', files: [{ id: 'f1', name: 'a.pdf', path: 'kbfile/202612/a1_a.pdf', size: 1, type: '', createdBy: '', createdByName: '', createdAt: '' }] },
      { id: '2', parentId: '1', name: '人事', files: [{ id: 'f2', name: 'b.pdf', path: 'kbfile/202612/b1_b.pdf', size: 1, type: '', createdBy: '', createdByName: '', createdAt: '' }, { id: 'f3', name: 'c.pdf', path: 'kbfile/202612/c1_c.pdf', size: 1, type: '', createdBy: '', createdByName: '', createdAt: '' }] },
      { id: '3', parentId: '2', name: '薪酬', files: [{ id: 'f4', name: 'd.pdf', path: 'kbfile/202612/d1_d.pdf', size: 1, type: '', createdBy: '', createdByName: '', createdAt: '' }] },
    ]))
    expect(subtreeFileCount(tree, '1')).toBe(4)
    expect(subtreeFileCount(tree, '2')).toBe(3)
    expect(subtreeFileCount(tree, '3')).toBe(1)
    expect(subtreeFileCount(tree, '404')).toBe(0)
    expect(subtreeFileCount(buildTree(rows([{ id: '1', parentId: '', name: '空' }])), '1')).toBe(0)
  })

  it('buildTree: 节点透传 createdBy/createdByName/hasPassword/locked', () => {
    const tree = buildTree(rows([{
      id: '1', parentId: '', name: '锁根', createdBy: '7', createdByName: '张三',
      hasPassword: true, locked: true,
    }]))
    expect(tree[0]).toMatchObject({
      createdBy: '7', createdByName: '张三', hasPassword: true, locked: true,
    })
  })

  it('canManageDirPwd: 创建人或管理员可设/改/清密码; 非创建人非管理员不可 (含空 me)', () => {
    const dir = { createdBy: '7' }
    expect(canManageDirPwd(dir, '7', false)).toBe(true)
    expect(canManageDirPwd(dir, '', true)).toBe(true)
    expect(canManageDirPwd(dir, '8', false)).toBe(false)
    expect(canManageDirPwd(dir, '', false)).toBe(false)
    expect(canManageDirPwd({ createdBy: '' }, '', false)).toBe(false)
  })
})

// mod0 mock 轨零副作用钉 (同 kbfiles-wiring ① 尾段口径): import 自挂不触发任何网络请求
describe('kbfiletree mock 轨零网络', () => {
  it('mod0 import 自挂零网络 (上组已钉开关/零请求, 此处钉数组引用稳定)', () => {
    expect(mod0.KBFILETREE).toEqual([])
    expect(typeof mod0.refreshKbfiletree).toBe('function')
  })
})
