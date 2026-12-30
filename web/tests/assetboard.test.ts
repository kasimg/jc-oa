// AB7 资产看板单测: 三条铁口径逐条 (终态不数 / 已使用+闲置=总数 / 易耗品只作脚注) +
// 预警四格 30 天窗边界 (正好 30 天 / 负一天 / 空 due=未填不进窗 / 阈值空=不预警) +
// 跳转映射与卡片计数同支对拍 (BOARD_JUMP.f 走 boardFilterMatch 必等于卡片数) +
// 页签权限两态与独立页路由/落地抹参扫描钉 (assets-f124 先例)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  ASSET_ITEMS,
  ASSET_LOGS,
  ASSET_WARN,
  type AssetItem,
  type AssetLog,
} from '@/data/assets'
import { DICT_ROWS } from '@/data/system'
import {
  BOARD_JUMP,
  boardByCat,
  boardByDept,
  boardByState,
  boardCounts,
  boardFilterMatch,
  boardTodos,
  boardWarns,
  type BoardFilter,
} from '@/data/assetboard'
import { ASSET_STATES_LIST } from '@/biz/state-texts.gen'

const VIEW = readFileSync('src/views/assets/index.vue', 'utf8')
const ROUTER = readFileSync('src/router/index.ts', 'utf8')
const COMPOSABLE = readFileSync('src/views/assets/useAssetBoardJump.ts', 'utf8')
const PANEL = readFileSync('src/components/AssetBoardPanel.vue', 'utf8')

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

beforeEach(() => {
  stubSession()
})
afterEach(() => {
  vi.unstubAllGlobals()
})

// —— 夹具: 种子在模块加载时固化, afterEach 整体还原 (assets.test.ts 同款) ——
const PRISTINE_ITEMS = JSON.parse(JSON.stringify(ASSET_ITEMS)) as AssetItem[]
const PRISTINE_LOGS = JSON.parse(JSON.stringify(ASSET_LOGS)) as AssetLog[]
const PRISTINE_WARN = JSON.parse(JSON.stringify(ASSET_WARN))
const PRISTINE_DICTS = JSON.parse(JSON.stringify(DICT_ROWS))

/** 造一件资产 (today=2026-10-17 定死, 30 天窗边界全按它算) */
function mk(id: string, patch: Partial<AssetItem>): AssetItem {
  return {
    id, name: `资产${id}`, org: '', cat: 'JIA', sn: '', model: '', dept: '', project: '', projectName: '',
    place: '', buyOn: '', price: 0, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '',
    note: '', at: '', by: '', ...patch,
  }
}

/** 造一条流转 */
function lg(assetId: string, kind: AssetLog['kind'], who = '', dueOn?: string): AssetLog {
  return { id: `AL-${assetId}-${kind}`, assetId, kind, who, at: '2026-10-01', note: '', by: '管理员', ...(dueOn === undefined ? {} : { dueOn }) }
}

const TODAY = '2026-10-17'
// 9+1 件夹具: 见各用例断言旁的构成注记
const FIXTURE_ITEMS: AssetItem[] = [
  mk('A1', { cat: 'JIA', dept: '研发中心' }), // 闲置 (无流转)
  mk('A2', { cat: 'JIA', dept: '研发中心', useTo: '2026-11-16' }), // 在用; 使用到期 = 正好 30 天
  mk('A3', { cat: 'YI', dept: '研发', lease: true, leaseTo: '2026-10-27' }), // 租赁在用
  mk('A4', { cat: 'JIA', useTo: '2026-10-10' }), // 维修中但送修前有持有人 → 已使用; 使用到期已过期
  mk('A5', { cat: 'JIA', dept: '研发中心', consumable: true }), // 易耗品闲置 (脚注)
  mk('A6', { cat: 'JIA' }), // 已报废 (终态)
  mk('A7', { cat: 'YI', lease: true }), // 已丢失 (终态)
  mk('A8', { cat: 'YI', consumable: true }), // 易耗品有持有人 (仍不进已使用); 领用带日期 = 租借在外 (D3 钉子载体)
  mk('A9', { cat: 'YI', dept: '研发中心' }), // 租借在外·已过期归还日
  mk('A10', { cat: 'JIA', dept: '研发中心', useTo: '2026-11-19' }), // 使用到期 33 天 (窗外)
]
const FIXTURE_LOGS: AssetLog[] = [
  lg('A2', '领用', '张三'),
  lg('A3', '领用', '张三'), // 领用不带日期 = 长期配发 (不进租借在外)
  lg('A4', '领用', '张三'),
  lg('A4', '送修'),
  lg('A6', '报废'),
  lg('A7', '丢失'),
  lg('A8', '领用', '李四', '2026-10-20'), // 易耗品租借在外, 归还日 +3 = 临期 (D3: 待归还/loanDue 要含它)
  lg('A9', '领用', '张三', '2026-10-12'), // 归还日 -5 天 = 已过期
  lg('A10', '领用', '王五', '2026-10-22'), // 归还日 +5 天 = 临期
]

beforeEach(() => {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...JSON.parse(JSON.stringify(FIXTURE_ITEMS)))
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...JSON.parse(JSON.stringify(FIXTURE_LOGS)))
  // W2 换 id 面: ids 与桩行 cat 同串 (假 id=JIA/YI), catNameOf 按行 id 反查命中「甲类/乙类」
  DICT_ROWS.splice(0, DICT_ROWS.length, { name: '资产类别', code: 'assetCat', values: ['甲类', '乙类'], keys: ['JIA', 'YI'], ids: ['JIA', 'YI'] })
  ASSET_WARN.splice(0, ASSET_WARN.length)
})
afterEach(() => {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...PRISTINE_ITEMS.map((x) => ({ ...x })))
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...PRISTINE_LOGS.map((x) => ({ ...x })))
  ASSET_WARN.splice(0, ASSET_WARN.length, ...JSON.parse(JSON.stringify(PRISTINE_WARN)))
  DICT_ROWS.splice(0, DICT_ROWS.length, ...JSON.parse(JSON.stringify(PRISTINE_DICTS)))
})

const counts = (): ReturnType<typeof boardCounts> => boardCounts(ASSET_ITEMS, ASSET_LOGS, TODAY)
const todos = (): ReturnType<typeof boardTodos> => boardTodos([
  { id: 1, assetCode: 'A1', sentOn: '2026-10-01', vendor: '', fee: null, state: '维修中', doneOn: '', note: '', srcInst: '' },
  { id: 2, assetCode: 'A2', sentOn: '2026-09-01', vendor: '', fee: null, state: '已完成', doneOn: '2026-09-10', note: '', srcInst: '' },
  { id: 3, assetCode: 'A3', sentOn: '2026-10-05', vendor: '', fee: null, state: '维修中', doneOn: '', note: '', srcInst: '' },
], ASSET_ITEMS, ASSET_LOGS, TODAY)

describe('铁口径① 终态 (已报废/已丢失) 不数', () => {
  it('五数/待办/分组全先剔, 终态只单列脚注; 唯独环图数终态', () => {
    const c = counts()
    expect(c.retired).toBe(2) // A6 报废 + A7 丢失
    expect(c.total).toBe(6) // A1 A2 A3 A4 A9 A10 (终态两件 + 易耗品两件不在内)
    // 分组不含终态件: 甲类在册 = A1 A2 A4 A5 A10 = 5, 乙类 = A3 A8 A9 = 3 (A6/A7 不在)
    expect(boardByCat(ASSET_ITEMS)).toEqual([
      { label: '甲类', value: 5 },
      { label: '乙类', value: 3 },
    ])
    // 待归还: 终态不数 (报废/丢失本就清在借, 双保险同判); 易耗品 A8 在外也计 (D3)
    expect(todos().returning).toBe(3) // A8 A9 A10
    // 按部门: 手打原值分组不清洗, 空 = 未填区域 (A4 维修中无部门也归这根柱)
    expect(boardByDept(ASSET_ITEMS)).toEqual([
      { label: '研发中心', value: 5 }, // A1 A2 A5 A9 A10
      { label: '未填区域', value: 2 }, // A4 A8
      { label: '研发', value: 1 }, // A3 —— 与「研发中心」不合并, 已知代价
    ])
    // 环图数全量十件 (唯独它数终态), 顺序钉死 ASSET_STATES_LIST
    expect(boardByState(ASSET_ITEMS)).toEqual([
      { label: ASSET_STATES_LIST[0], value: 2 }, // 闲置 A1 A5
      { label: ASSET_STATES_LIST[1], value: 5 }, // 在用 A2 A3 A8 A9 A10
      { label: ASSET_STATES_LIST[2], value: 1 }, // 维修中 A4
      { label: ASSET_STATES_LIST[3], value: 1 }, // 已报废 A6
      { label: ASSET_STATES_LIST[4], value: 1 }, // 已丢失 A7
    ])
  })

  it('环图顺序不随件数变 (只剩终态时也按钉死序出)', () => {
    ASSET_ITEMS.splice(0, ASSET_ITEMS.length, mk('Z1', {}), mk('Z2', {}))
    ASSET_LOGS.splice(0, ASSET_LOGS.length, lg('Z1', '报废'), lg('Z2', '报废'))
    expect(boardByState(ASSET_ITEMS)).toEqual([
      { label: ASSET_STATES_LIST[3], value: 2 }, // 已报废, 环图唯独数它
    ])
    expect(boardByCat(ASSET_ITEMS)).toEqual([]) // 分组铁律①: 终态不数
  })
})

describe('铁口径② 已使用 + 闲置 = 资产总数 (判据 = 有无持有人)', () => {
  it('维修中随持有人归边 (personHoldOf 送修保留持有人), 分割恰为总数', () => {
    const c = counts()
    expect(c.total).toBe(6)
    expect(c.inUse + c.idle).toBe(c.total)
    expect(c.inUse).toBe(5) // A2 A3 A4(维修中仍挂张三) A9 A10
    expect(c.idle).toBe(1) // A1
  })
})

describe('铁口径③ 易耗品是交叉维度, 只作脚注不进总数', () => {
  it('易耗品不进总数/已使用, 脚注单列; 分组只剔终态仍含易耗品所在类别', () => {
    const c = counts()
    expect(c.consumable).toBe(2) // A5 A8 (在册易耗品脚注)
    expect(c.total).toBe(6) // 两件易耗品都不在总数里
    expect(c.inUse).toBe(5) // A8 有持有人也不进
    expect(boardByCat(ASSET_ITEMS).find((r) => r.label === '甲类')?.value).toBe(5) // A5 计入类别柱
  })
})

describe('预警四格 (共用 30 天窗, overdue 半截)', () => {
  it('购买到期/外部租赁到期: 正好 30 天进窗, 33 天不进, 负数标红, 空 due=未填不进窗', () => {
    const w = boardWarns(ASSET_ITEMS, ASSET_LOGS, [], TODAY)
    const buy = w.find((x) => x.key === 'buyDue')
    expect(buy).toMatchObject({ n: 2, overdue: 1 }) // A2 (+30 临期) A4 (-7 已过期); A1/A9 未填不进窗; A10 +33 不进
    const lease = w.find((x) => x.key === 'leaseDue')
    expect(lease).toMatchObject({ n: 1, overdue: 0 }) // A3 leaseTo +10; A7 终态不数
    const loan = w.find((x) => x.key === 'loanDue')
    expect(loan).toMatchObject({ n: 3, overdue: 1 }) // A8 (+3 临期) A9 (-5) A10 (+5); A3 长期配发不进
  })

  it('低于安全库存: 阈值空=不预警 (不是 0), 低于才算, 终态件不计在册', () => {
    // YI 在册 = A3 A8 A9 = 3 (A7 已丢失不计); JIA 阈值空 → 不预警
    expect(boardWarns(ASSET_ITEMS, ASSET_LOGS, [
      { assetCat: 'JIA', minQty: null },
      { assetCat: 'YI', minQty: 4 },
    ], TODAY).find((x) => x.key === 'lowstock')?.n).toBe(1)
    // 正好达到阈值不算低 (3 不小于 3)
    expect(boardWarns(ASSET_ITEMS, ASSET_LOGS, [{ assetCat: 'YI', minQty: 3 }], TODAY).find((x) => x.key === 'lowstock')?.n).toBe(0)
    // 全部没配阈值 = 0 格
    expect(boardWarns(ASSET_ITEMS, ASSET_LOGS, [{ assetCat: 'JIA', minQty: null }], TODAY).find((x) => x.key === 'lowstock')?.n).toBe(0)
  })
})

describe('待办两格 (V169 flow 退役: audit 待审核卡已随引擎退役, 资产审批在审批中心看)', () => {
  it('待维修 = 未完成条数; 待归还 = 租借在外非终态件数', () => {
    const t = todos()
    expect(t.repair).toBe(2) // 维修中 2 条 (已完成那条不算) —— 条数不是件数
    expect(t.returning).toBe(3) // A8 A9 A10 (含易耗品 A8, D3)
  })
})

describe('D3: 借出去的不分易耗 (待归还卡/内部租借到期窗含易耗品)', () => {
  it('易耗品 A8 租借在外两格都计入, 跳转落地同支对拍仍平; 铁律③缺省剔判不松动', () => {
    const t = todos()
    const w = boardWarns(ASSET_ITEMS, ASSET_LOGS, [], TODAY)
    expect(t.returning).toBe(3) // A8 A9 A10 —— A8 是易耗品 (修前谓词缺省剔判漏它, 鼠标C 同型失真)
    expect(w.find((x) => x.key === 'loanDue')).toMatchObject({ n: 3, overdue: 1 })
    // 卡片跳转落地同支: ignoreConsumable 计数与 BOARD_JUMP.f 两端同带, 卡 3 件跳过去 3 条
    const hit = ASSET_ITEMS.filter((a) => boardFilterMatch(a, BOARD_JUMP.returning.f ?? {}, ASSET_LOGS, TODAY)).length
    expect(hit).toBe(t.returning)
    // 铁律③不松动: 不带 ignoreConsumable 的 f 维持缺省剔易耗品 (五数与其余卡口径一格不动)
    const a8 = ASSET_ITEMS.find((a) => a.id === 'A8') as AssetItem
    expect(boardFilterMatch(a8, { loan: true }, ASSET_LOGS, TODAY)).toBe(false)
    expect(boardFilterMatch(a8, { loan: true, ignoreConsumable: true }, ASSET_LOGS, TODAY)).toBe(true)
  })
})

describe('跳转映射与卡片计数同支 (BOARD_JUMP.f 走同一支 boardFilterMatch)', () => {
  it('每张带筛选集的卡: match 计数 === 卡片函数值, 对拍从根上钉死', () => {
    const c = counts()
    const t = todos()
    const w = boardWarns(ASSET_ITEMS, ASSET_LOGS, [], TODAY)
    const hit = (f: BoardFilter): number => ASSET_ITEMS.filter((a) => boardFilterMatch(a, f, ASSET_LOGS, TODAY)).length
    expect(hit(BOARD_JUMP.total.f ?? {})).toBe(c.total)
    expect(hit(BOARD_JUMP.fixed.f ?? {})).toBe(c.fixed)
    expect(hit(BOARD_JUMP.inUse.f ?? {})).toBe(c.inUse)
    expect(hit(BOARD_JUMP.idle.f ?? {})).toBe(c.idle)
    expect(hit(BOARD_JUMP.returning.f ?? {})).toBe(t.returning)
    for (const key of ['buyDue', 'leaseDue', 'loanDue'] as const) {
      expect(hit(BOARD_JUMP[key].f ?? {})).toBe(w.find((x) => x.key === key)?.n)
    }
  })

  it('映射形状: 待维修落维修页签 / 低库存开预警配置 / 五数落台账页签 (audit 卡随 V169 flow 退役)', () => {
    expect(BOARD_JUMP.repair).toMatchObject({ tab: 3 })
    expect(BOARD_JUMP.lowstock).toMatchObject({ warn: true })
    for (const key of ['total', 'fixed', 'inUse', 'idle', 'returning', 'buyDue', 'leaseDue', 'loanDue'] as const) {
      expect(BOARD_JUMP[key].tab).toBe(0)
      expect(BOARD_JUMP[key].label, `${key} 落地筛选条要有人话标签`).toBeTruthy()
    }
  })
})

describe('两处挂载 / 页签权限两态 / 独立页路由 (扫描钉)', () => {
  it('台账页签 = act:asset.board 整页签闸 (hasPoint 单源); 独立页 2026-11-04 退役, Panel 唯一挂载在台账', () => {
    expect(VIEW).toContain("auth.hasPoint(PT['asset.board'])")
    expect(VIEW).toContain("{ key: 'board', label: '看板' }")
    expect(VIEW).toContain('<AssetBoardPanel')
    expect(VIEW).toContain('useAssetBoardJump(tab, warnOpen, canEdit, page)')
    expect(PANEL).toContain('emit(\'jump\'')
  })

  it('跨页跳转带 ?jump= 且落地 replace 只抹 jump 键 (独立页退役后 ?jump= 语义不变)', () => {
    expect(ROUTER).not.toContain("'assetboard'")
    expect(COMPOSABLE).toContain('route.query.jump')
    expect(COMPOSABLE).toContain('delete q.jump')
    expect(COMPOSABLE).toContain('router.replace({ query: q })')
  })

  it('面板挂同一支口径函数 (数据同源, 两入口一套口径)', () => {
    for (const fn of ['boardCounts(', 'boardTodos(', 'boardWarns(', 'boardByCat(', 'boardByDept(', 'boardByState(']) {
      expect(PANEL).toContain(fn)
    }
    expect(PANEL).toContain('unit="件资产"') // 环图中心单位随域换词, /board 默认「个项目」不动
  })
})
