// V330 是否公共单测: 导入三支路 (是/公共→true, 否与空→false, 值域外整行拦) + 导出表头/行同序 +
// 台账列/筛选/表单/详情扫描钉 (纯性质标记, 与权限无关)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  ASSET_ITEMS,
  LEDGER_CSV_COLS,
  assetPublic,
  createAsset,
  exportLedgerCsv,
  parseImportCsv,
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

const PRISTINE_ITEMS: AssetItem[] = JSON.parse(JSON.stringify(ASSET_ITEMS))

beforeEach(() => {
  stubSession()
})
afterEach(() => {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...JSON.parse(JSON.stringify(PRISTINE_ITEMS)))
  vi.unstubAllGlobals()
})

describe('导入三支路 (前后端同判据)', () => {
  it('「是」与「公共」→true; 「否」与空 →false', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,是否公共\nPUB-1,总公司,公共空调,显示器,是\nPUB-2,总公司,历史公共,显示器,公共\nPUB-3,总公司,非公共,显示器,否\nPUB-4,总公司,空档,显示器,')
    expect(p.issues).toHaveLength(0)
    expect(p.rows.map((r) => r.patch.isPublic)).toEqual([true, true, false, false])
  })

  it('值域外整行拦并指名报错', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,是否公共\nPUB-9,总公司,值域外,显示器,大概')
    expect(p.rows).toHaveLength(0)
    expect(p.issues).toHaveLength(1)
    expect(p.issues[0]!.why).toBe('是否公共「大概」只认 是 / 否 / 公共')
  })
})

describe('导出与词表', () => {
  it('LEDGER_CSV_COLS 含「是否公共」在是否易耗品之后', () => {
    expect(LEDGER_CSV_COLS).toContain('是否公共')
    expect(LEDGER_CSV_COLS.indexOf('是否公共')).toBe(LEDGER_CSV_COLS.indexOf('是否易耗品') + 1)
  })

  it('存量按否: assetPublic 出 否; 导出表头带列且行同序', () => {
    expect(assetPublic({ isPublic: false })).toBe('否')
    expect(assetPublic({ isPublic: true })).toBe('是')
    const lines = exportLedgerCsv().split('\n')
    const headers = lines[0]!.split(',')
    const at = headers.indexOf('是否公共')
    expect(at).toBeGreaterThan(0)
    expect(lines.find((l) => l.startsWith('ZC-2026-001,'))!.split(',')[at]).toBe('否')
  })

  it('createAsset 落 isPublic 字段', async () => {
    const a = await createAsset({ code: 'PUB-100', org: '9001', name: '会议室电视', cat: '9002', model: '', sn: '', buyOn: '2026-10-17', price: 3000, lease: false, consumable: false, isPublic: true, leaseTo: '', useTo: '', place: '', dept: '', project: '', note: '' })
    expect(ASSET_ITEMS.find((x) => x.id === a.id)?.isPublic).toBe(true)
  })
})

describe('页面落点扫描钉', () => {
  it('AssetFormModal: 是否公共单选 (否/是), 默认否', () => {
    expect(FORM).toContain('是否公共')
    expect(FORM).toContain('asset-public-select')
    expect(FORM).toContain('isPublic: false')
  })

  it('台账页: 列 + 表头筛选 + 详情行都在', () => {
    expect(VIEW).toContain("title: '是否公共'")
    expect(VIEW).toContain("key: 'isPublic'")
    expect(VIEW).toContain('assetPublic(a)')
    expect(VIEW).toContain("{ k: '是否公共'")
  })
})
