// 固定资产维修记录页签单测 (批次8 AB2): /assets 第四页签「维修记录」。
// 常规写入口 = 维修申请单批完的钩子落账 (AB6); 手工闭环 = 受限「登记修复」(2026-10-20,
// POST /api/asset/repairClose, asset.repairClose 独立点暂仅 admin —— hasPoint 纯映射显隐)。
// 「维修申请」入口 (V168 资产单迁 approval) 恒显示: 审批发起单源化刀拆 canApply 门 (flowdef
// 不再下发准入, 类型放行由发起弹窗 launchable 与后端 APR-1134 兜底)。资产名按 asset_code 现查。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  ASSET_REPAIRS, REPAIR_STATES, applyAssetRepairs,
  repairsNewestFirst, type AssetRepairRow,
} from '@/data/assets'

// 扫描钉: view + data 源码文本 (文案以 src/data/ 与组件现文为准, 结构单点钉)
// 2026-11-01 巨页拆分: 维修记录页签抽到 AssetRepairTab, 扫描面=view+组件并集 (断言内容不变)
const VIEW = ['src/views/assets/index.vue', 'src/components/AssetRepairTab.vue']
  .map((p) => readFileSync(p, 'utf8')).join('')
// 刀D2 拆分并集化: 维修行形状/词表住 assetRepair.ts, 写口与换水留 assets.ts (断言内容不变)
const DATA = ['src/data/assets.ts', 'src/data/assetRepair.ts']
  .map((p) => readFileSync(p, 'utf8')).join('')

const repairSeed = (): AssetRepairRow[] => ASSET_REPAIRS.map((r) => ({ ...r }))

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
})

afterEach(() => {
  ASSET_REPAIRS.splice(0, ASSET_REPAIRS.length, ...repairSeed())
  vi.unstubAllGlobals()
})

describe('维修记录只读面 (AB2)', () => {
  it('mock 轨种子 3 行演示档: 在修 1 + 已完成 2 (送修日倒序)', () => {
    expect(ASSET_REPAIRS).toHaveLength(3)
    expect(ASSET_REPAIRS.filter((r) => r.state === REPAIR_STATES.repairing)).toHaveLength(1)
    expect(ASSET_REPAIRS.filter((r) => r.state === REPAIR_STATES.done)).toHaveLength(2)
    expect(repairsNewestFirst().map((r) => r.sentOn)).toEqual(['2026-10-12', '2026-09-30', '2026-08-20'])
  })

  it('倒序: 乱序输入按送修日倒排, 同日按 id 倒排', () => {
    applyAssetRepairs([
      { id: 7, assetCode: 'A', sentOn: '2026-01-01', vendor: '', fee: 1, state: '维修中', doneOn: '', note: '', srcInst: '' },
      { id: 3, assetCode: 'B', sentOn: '2026-05-01', vendor: '', fee: 1, state: '维修中', doneOn: '', note: '', srcInst: '' },
      { id: 9, assetCode: 'C', sentOn: '2026-05-01', vendor: '', fee: 1, state: '已完成', doneOn: '2026-05-02', note: '', srcInst: '' },
    ])
    expect(repairsNewestFirst().map((r) => r.id)).toEqual([9, 3, 7])
  })

  it('资产名现查不落副本: 行形状无 name 键, view 按 assetName(assetCode) 现查', () => {
    applyAssetRepairs([{ id: 1, assetCode: 'ZC-2026-001', sentOn: '2026-10-01', vendor: 'x', fee: null, state: '维修中', doneOn: '', note: '', srcInst: '' }])
    expect(Object.keys(ASSET_REPAIRS[0] ?? {})).not.toContain('name')
    // fee null = 未登记 (不是 0)
    expect(ASSET_REPAIRS[0]?.fee).toBeNull()
    expect(VIEW).toContain('assetName(r.assetCode)')
    expect(DATA).toContain('assetCode: string // 资产编码 (asset_item.code); 资产名按此对台账现查, 不落副本')
  })

  it('applyAssetRepairs OPT-18 口径: 非数组保留现值, [] 是合法真空态照常清空', () => {
    const n = ASSET_REPAIRS.length
    applyAssetRepairs('脏值')
    expect(ASSET_REPAIRS).toHaveLength(n)
    applyAssetRepairs([])
    expect(ASSET_REPAIRS).toHaveLength(0)
  })

  it('维修申请入口恒显示 (V168 迁审批中心; 审批发起单源化刀拆 canApply 门)', () => {
    // canApply 门已拆: 显隐函数退役 (数据层无准入判据)。刀4 签级卡头退役: 钮迁 /assets 页头
    // #tab-actions (v-if=维修签切显, 非权限门), 直调父页 repairApplyOpen 开预选维修型申请弹窗
    expect(DATA).not.toContain('repairApplyAvailable')
    expect(VIEW).not.toContain('repairApplyAvailable')
    expect(VIEW).toContain('<template #tab-actions>')
    expect(VIEW).toContain(`v-if="tab === 'repair'"`)
    expect(VIEW).toContain('维修申请')
    expect(VIEW).toContain('@click="repairApplyOpen = true"')
  })

  it('扫描钉: 第四页签除「登记修复」外零写按钮, 读走 B8a 端点轨; 手工闭环唯一端点 = /asset/repairClose', () => {
    expect(VIEW).toContain("'维修记录'")
    // 维修域无 新增/编辑/删除 按钮文案 (「维修申请」走流程单非直写)
    expect(VIEW).not.toContain('新增维修')
    expect(VIEW).not.toContain('编辑维修')
    expect(VIEW).not.toContain('删除维修')
    // 受限登记修复 (2026-10-20): 唯一手工写端点 repairClose, 显隐走 hasPoint('asset.repairClose') 纯映射
    expect(DATA).toContain("postKey('/asset/repairClose'")
    expect(DATA).not.toContain("'/asset/repair'")
    expect(DATA).not.toContain('"/asset/repair')
    expect(VIEW).toContain("hasPoint(PT['asset.repairClose'])")
    // 刀3批3 迁 OaTable: 「登记修复」收编 actions 列, 出列判据随 acts 走 (词面 v-if 随壳退役)
    expect(VIEW).toContain('canRepair.value && r.state === REPAIR_STATES.repairing')
    // B8a 读走 GET /api/assetRepairs 端点 (rows=null 保持现值)
    expect(DATA).toContain("get<Envelope<{ rows?: AssetRepairDto[] | null }>>('/assetRepairs')")
  })
})
