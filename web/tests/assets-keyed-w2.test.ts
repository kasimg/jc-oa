// keyed 字典 W2 单测 (keyed 先行刀 2026-10-19: web 资产消费链 id 换口, 本刀最后一批代码)
// 覆盖: assetDictRows 形状 (id/code/name) / 反查 id 面命中与未命中回退 / 表单 option value=行 id +
// EMPTY_FORM 动态首选项 + 写死 'ZGS' 常量退役 / 预警提交行 id / badge id 面 / 导入绑定产行 id
// (三认同构) —— 接线扫描钉 + 运行时钉混编; mock 轨 (9001 段稳定假 id, 见 system.seed)。
// (发号快照段已随 2026-10-20 编号人工化退役 —— 编号手输, 服务端不再发号)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  ASSET_ITEMS,
  type AssetImportRow,
  type AssetItem,
  assetDictRows,
  catNameOf,
  importDiffText,
  orgNameOf,
} from '@/data/assets'
import { findDictRow } from '@/data/system'
import { keyedEntries } from '@/biz/dict'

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

const read = (p: string): string => readFileSync(p, 'utf8')

describe('assetDictRows 形状 (W2 换 id 面): {id, code, name}', () => {
  it('keyedEntries 产 id/code/label, code=idents 回落 keys (mock 种子 keys 即英文标识); assetDictRows 转交 name', () => {
    expect(keyedEntries(findDictRow('assetCat'))[0]).toEqual({ id: '9002', code: '', label: '笔记本电脑' }) // V76 起 mock 轨 assetCat 英文标识留空
    expect(assetDictRows('assetOrg')[0]).toEqual({ id: '9001', code: 'ZGS', name: '总公司' })
    expect(assetDictRows('assetCat')).toHaveLength(11)
    expect(keyedEntries(undefined)).toEqual([]) // 行缺省空数组, 不炸
  })
})

describe('反查 (读显示面): 行 id 命中 label, 未命中回退原值', () => {
  it('orgNameOf: 9001 命中「总公司」; 未命中 (dict_code 值/旧码) 回退原值; 空 org 显空', () => {
    expect(orgNameOf({ org: '9001' } as AssetItem)).toBe('总公司')
    expect(orgNameOf({ org: 'ZGS' } as AssetItem)).toBe('ZGS') // V62 未命中存量回退, 不炸不洗
    expect(orgNameOf({ org: '' } as AssetItem)).toBe('')
    expect(catNameOf('9003')).toBe('台式机') // assets.test D4 段的反查姊妹钉 (org 侧补 id 面)
  })
})

describe('导入预览转显示名 (W2补: 裸 id 直出收口)', () => {
  it('importDiffText: patch 行 id 的 org/cat 反查出「总公司/显示器」, 其余键原样; 未命中回退原值', () => {
    const row = (patch: Record<string, unknown>): AssetImportRow =>
      ({ lineNo: 2, kind: '新增', id: '', name: 'x', changed: [], holder: '', firstOn: '', patch: patch as AssetImportRow['patch'] })
    expect(importDiffText(row({ org: '9001', cat: '9004', sn: 'SN-1', price: 5 })))
      .toBe('org：总公司；cat：显示器；sn：SN-1；price：5')
    expect(importDiffText(row({ cat: '时光机' }))).toBe('cat：时光机') // 反查未命中回退原值, 不炸
  })
})

describe('W2 接线扫描钉 (8 文件换口)', () => {
  it('表单: 下拉选项 v=行 id + 词面 (org=组织树部门 V306, cat=字典名字（英文标识）W2 换 id 面); EMPTY_FORM 写死 org 常量退役, 打开取首选项 id; catCodeOf 退役', () => {
    const f = read('src/components/AssetFormModal.vue')
    // org 自 V306 改引组织树 (deptRows 扁平化 id/name, 无英文标识); cat 仍字典轨 (dictChipText 名字（英文标识）)
    expect(f).toContain('{ v: o.id, t: o.name }')
    expect(f).toContain('{ v: c.id, t: dictChipText({ label: c.name, code: c.code }) }')
    expect(f).toContain('org: orgOpts.value[0]?.id ?? \'\'')
    expect(f).not.toContain("org: 'ZGS'") // 写死行 id/码常量 = 破环境可移植 (计划 §四红线), 打开抽屉取首选项 id
    expect(f).not.toContain('catCodeOf')
    expect(f).not.toContain('nextAssetId') // 发号链退役: 建档弹窗无自动编号预览 (编号人工化 2026-10-20)
  })
  it('预警: 提交 assetCat=行 id, 行显示按 id 反查 label', () => {
    const w = read('src/components/AssetWarnModal.vue')
    expect(w).toContain('assetCat: c.id')
    expect(w).toContain('c.id === r.assetCat')
    expect(w).not.toContain('c.code')
  })
  it('badge: 数据源 usedDictIds + 判据行 id; usedDictIdents 全仓退役', () => {
    expect(read('src/components/SysDictDrawer.vue')).toContain('usedIds.has(it.id ?? \'\')')
    expect(read('src/biz/dict.ts')).toContain('export function usedDictIds')
    expect(read('src/biz/dict.ts')).not.toContain('usedDictIdents')
  })
  it('看板: 低库存双边行 id 直比 (catCodeOf 归一机退役); 台账类别/部门列吃行字典派生 (表头合并筛选)', () => {
    const b = read('src/data/assetboard.ts')
    expect(b).toContain('a.cat === r.assetCat')
    expect(b).not.toContain('catCodeOf')
    const v = read('src/views/assets/index.vue')
    expect(v).toContain('catNameOf(a.cat)')
    expect(v).toContain('orgNameOf(a)')
  })
  it('种子: 台账 mock 档与 S3 后真轨同形 (org/cat=行 id 文本, 未命中存量留原值)', () => {
    const seed = read('src/data/assets.seed.ts')
    expect(seed).toContain("org: '9001', cat: '9002'")
    expect(seed).toContain("cat: '笔记本电脑'") // 中文名形态行 (V76 类别替换后仍命字典, 读侧名称/行 id 两形态并存)
  })
})
