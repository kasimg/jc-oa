// AB4 是否易耗品单测: 导入三支路 (是→true / 否与空→false / 值域外整行拦, 前后端同判据
// 互为校验, server AssetImportBindUtils.consumable 同句) + mock 轨写链往返 (建档/编辑/
// applyImport) + 导出表头 15 列 (表头词与导入一致) + 表单/台账列/筛选/详情扫描钉 (文案单源钉)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  ASSET_ITEMS,
  LEDGER_CSV_COLS,
  assetConsumable,
  createAsset,
  exportLedgerCsv,
  parseImportCsv,
  updateAsset,
  type AssetItem,
} from '@/data/assets'

const FORM = readFileSync('src/components/AssetFormModal.vue', 'utf8')
const VIEW = readFileSync('src/views/assets/index.vue', 'utf8')

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

// 原始种子在模块加载时固化一次; afterEach 整体还原 (mock 写函数原地 mutate 共享数组)
const PRISTINE_ITEMS: AssetItem[] = JSON.parse(JSON.stringify(ASSET_ITEMS))

beforeEach(() => {
  stubSession()
})
afterEach(() => {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...JSON.parse(JSON.stringify(PRISTINE_ITEMS)))
  vi.unstubAllGlobals()
})

describe('导入三支路 (前后端同判据)', () => {
  it('「是」→true 且进 patch 恒出; 「否」与空 →false 同存量口径', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,是否易耗品\nCON-1,总公司,导入易耗品,显示器,是\nCON-2,总公司,导入否档,显示器,否\nCON-3,总公司,导入空档,显示器,')
    expect(p.issues).toHaveLength(0)
    expect(p.rows).toHaveLength(3)
    expect(p.rows[0]!.patch.consumable).toBe(true)
    expect(p.rows[1]!.patch.consumable).toBe(false)
    expect(p.rows[2]!.patch.consumable).toBe(false)
    expect(p.rows[0]!.changed).toContain('consumable')
  })

  it('值域外整行拦, 指名报错进 issues (与 server FMT_CONSUMABLE_BAD 同句)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,是否易耗品\nCON-4,总公司,值域外档,显示器,大概\nCON-5,总公司,正常档,显示器,是')
    expect(p.rows).toHaveLength(1)
    expect(p.rows[0]!.name).toBe('正常档')
    expect(p.issues).toHaveLength(1)
    expect(p.issues[0]!.why).toBe('是否易耗品「大概」只认 是 / 否')
  })
})

describe('mock 轨写链往返', () => {
  it('createAsset 带 consumable=true 落行, updateAsset 可改回 false', async () => {
    const a = await createAsset({ code: 'CON-100', org: '9001', name: '新建易耗品', cat: '9002', model: '', sn: '', buyOn: '2026-10-17', price: 30, lease: false, consumable: true, isPublic: false, leaseTo: '', useTo: '', place: '', dept: '', project: '', note: '' })
    expect(ASSET_ITEMS.find((x) => x.id === a.id)?.consumable).toBe(true)
    await updateAsset(a.id, { consumable: false })
    expect(ASSET_ITEMS.find((x) => x.id === a.id)?.consumable).toBe(false)
  })

  it('assetConsumable 归一显示: true→是, false 与缺键 →否 (存量按否不回填)', () => {
    expect(assetConsumable({ consumable: true })).toBe('是')
    expect(assetConsumable({ consumable: false })).toBe('否')
    expect(assetConsumable({})).toBe('否')
    // 种子演示档: ZC-2026-002 置 TRUE 一行, 其余按否
    expect(ASSET_ITEMS.filter((x) => x.consumable)).toHaveLength(1)
    expect(ASSET_ITEMS.find((x) => x.consumable)?.id).toBe('ZC-2026-002')
  })
})

describe('导出表头 15 列 (表头词与导入一致)', () => {
  it('LEDGER_CSV_COLS 含「是否易耗品」在是否租赁之后 (V330 又插「是否公共」→ 共 16 列)', () => {
    expect(LEDGER_CSV_COLS).toHaveLength(16)
    expect(LEDGER_CSV_COLS.indexOf('是否易耗品')).toBe(LEDGER_CSV_COLS.indexOf('是否租赁') + 1)
  })

  it('exportLedgerCsv 表头与数据行同序出「是/否」词', () => {
    const lines = exportLedgerCsv().split('\n')
    expect(lines[0]).toContain('是否易耗品')
    const headers = lines[0]!.split(',')
    const at = headers.indexOf('是否易耗品')
    const row = ASSET_ITEMS.find((x) => x.id === 'ZC-2026-002')!
    expect(lines.find((l) => l.includes(row.id))!.split(',')[at]).toBe('是')
  })
})

describe('表单/台账列/筛选扫描钉 (文案单源钉)', () => {
  it('AssetFormModal: 是否易耗品单选 (否/是), 默认否', () => {
    expect(FORM).toContain('是否易耗品')
    expect(FORM).toContain('asset-consumable-select')
    expect(FORM).toContain('consumable: false') // EMPTY_FORM 默认否
  })

  it('台账: 易耗品列 + 表头筛选 + 详情行, 判据引 assetConsumable/ASSET_CONSUMABLES 单源', () => {
    expect(VIEW).toContain('易耗品')
    expect(VIEW).toContain("key: 'consumable'")
    expect(VIEW).toContain("filterType: 'enum'")
    expect(VIEW).toContain('assetConsumable(a)')
    expect(VIEW).toContain("{ k: '易耗品', v: assetConsumable(d) }") // detailRows computed 内局部变量 d (2026-11-01 模板派生收编刀; 2026-11-04 随 KvGrid 化改 KvRow 形)
  })
})
