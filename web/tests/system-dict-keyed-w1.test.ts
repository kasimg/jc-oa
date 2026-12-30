// keyed 字典 W1 单测 (keyed 先行刀 2026-10-19: 英文标识可改 + 行 id 锚点落地)
// 覆盖: mock 轨 keyed 行 seed 稳定假 id (9001 段) / 保存回行合并 (ids 计数器发号+idents 合并, 禁时间散建)
// + S2b 行级 diff (送回原 id 改名不换 id, 新增行 '' 占位走计数器) /
// 接线扫描钉 (badge 判据换 usedDictIds、两位码机器退役、提示卡翻新文案)
// API 轨 rows 回行合并钉在 system-wiring (假后端 harness 复用); 校验链钉在 system-dict-f116
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import { findDictRow, saveDictValues } from '@/data/system'

describe('mock 轨 keyed 行: seed 假 id + 保存回行合并 (W1)', () => {
  it('seed keyed 行带稳定假 id (9001 段); idents 未回灌 (抽屉回落 keys, 种子 keys 即英文标识)', () => {
    expect(findDictRow('assetOrg')?.ids).toEqual(['9001'])
    expect(findDictRow('assetCat')?.ids)
      .toEqual(['9002', '9003', '9004', '9005', '9006', '9007', '9008', '9009', '9010', '9011', '9012'])
    expect(findDictRow('assetOrg')?.idents).toBeUndefined()
    expect(findDictRow('industry')?.ids).toBeUndefined() // plain 行不接这两键 (零变化)
  })

  it('保存新增行: keys 落英文标识, 新行 id 走模块计数器 (非时间散建), idents 同步合并; 四列下标对齐', async () => {
    await saveDictValues('assetOrg', ['总公司', '毕节分公司'], ['ZGS', 'BJGS'])
    const row = findDictRow('assetOrg')
    expect(row?.values).toEqual(['总公司', '毕节分公司'])
    expect(row?.keys).toEqual(['ZGS', 'BJGS'])
    expect(row?.ids).toEqual(['9001', '9011'])
    expect(row?.idents).toEqual(['ZGS', 'BJGS'])
    // 还原种子态, 不给别的用例留脏行
    await saveDictValues('assetOrg', ['总公司'], ['ZGS'])
    expect(findDictRow('assetOrg')?.ids).toEqual(['9001'])
    expect(findDictRow('assetOrg')?.values).toEqual(['总公司'])
  })

  it('S2b 行级 diff: 改名+改标识送回原 id → 该行与全表 ids 不变 (mock 与后端按行对账同构, 用例序敏感); 新增行 \'\' 占位走计数器', async () => {
    await saveDictValues('assetOrg', ['总集团', '毕节分公司'], ['ZGSX', 'BJGS'], ['9001', ''])
    expect(findDictRow('assetOrg')?.ids).toEqual(['9001', '9012'])
    expect(findDictRow('assetOrg')?.idents).toEqual(['ZGSX', 'BJGS'])
    await saveDictValues('assetOrg', ['总公司'], ['ZGS'], ['9001'])
    expect(findDictRow('assetOrg')?.ids).toEqual(['9001'])
  })
})

describe('W1 接线扫描钉', () => {
  const read = (p: string): string => readFileSync(p, 'utf8')
  it('badge 判据走 usedDictIds (资产列现值集合; W2 换行 id 面); 两位码机器 (编号正则/nextKeyedCode/normCode/keyedDictRows) 退役', () => {
    expect(read('src/components/SysDictDrawer.vue')).toContain('usedDictIds(ASSET_ITEMS')
    const biz = read('src/biz/dict.ts')
    expect(biz).not.toContain('usedDictCodes')
    expect(biz).not.toContain('nextKeyedCode')
    expect(biz).not.toContain('normCode')
    expect(biz).not.toContain('keyedDictRows')
  })
  // keyed/plain 提示卡整块文案已随 2026-11-02 提示文案精简退役, 扫描钉随之删除
})
