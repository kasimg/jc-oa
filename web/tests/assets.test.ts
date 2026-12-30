// 固定资产数据层单测 — 状态机/CSV 往返 (侦察见 docs/dom/assets.md; AS2 折旧下线, 折旧口径组已删)
// L21 双轨接线后本文件钉 mock 轨 (写动作本地 mutate 行为与接线前一致; API 轨行为归 assets-wiring)
// AS6 (oa-src 2792ce9): 是否租赁/到期时间助手组 + 导入只建不覆盖 (判重 SN 优先跳行, 不再有更新语义)
// 编号人工化 (2026-10-20): AS3 发号链 (nextAssetId/initialsOf) 删除 —— 编号手输必填判重;
// 手工流转 addFlow 删除 —— 状态机测试直接推日志 (流转写入口 = 申请单钩子, 在服务端)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import {
  ASSET_ITEMS,
  ASSET_LEFT_EMPLOYEES,
  ASSET_LOGS,
  ASSET_WARN,
  applyImport,
  applyAssetLogs,
  applyAssetWarn,
  assetDictRows,
  assetDue,
  assetDueKey,
  assetDueLabel,
  assetLease,
  catNameOf,
  createAsset,
  exportLedgerCsv,
  groupByHolder,
  holderFlagOf,
  holderOf,
  importPreview,
  orgNameOf,
  ledgerStats,
  parseImportCsv,
  removeAsset,
  saveAssetWarn,
  statusOf,
  updateAsset,
  type AssetItem,
  type AssetLog,
} from '@/data/assets'
import { ASSET_LOGS_SEED } from '@/data/assets.seed'
import { DIRECTORY, type DirectoryRow } from '@/data/directory'
import { boardByCat, boardWarns } from '@/data/assetboard'
import { todayText } from '@/utils/format'

// AS1: 花名册换 directory 目录键 —— 灌最小名单 (陈珊/赵立佳在册, 张三丰/临时工老王留池外当 unknown 钉子)
DIRECTORY.splice(0, DIRECTORY.length, ...(
  [
    { username: 'chenchan', displayName: '陈珊', role: 'pm', roleName: '项目负责人' },
    { username: 'zhaolijia', displayName: '赵立佳', role: 'admin', roleName: '管理员' },
  ] as DirectoryRow[]
))

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const byId = (id: string): AssetItem => ASSET_ITEMS.find((x) => x.id === id) as AssetItem

/** 直接推一条流转日志 (手工流转 addFlow 已退役; 状态机用例造数用) */
function pushLog(assetId: string, kind: AssetLog['kind'], at: string, who = '', note = ''): void {
  ASSET_LOGS.push({ id: `ALTEST${ASSET_LOGS.length}`, assetId, kind, who, at, note, by: '管理员' })
}

// 原始种子在模块加载时固化一次; afterEach 整体还原 (mock 写函数原地 mutate 共享数组)
const PRISTINE_ITEMS: AssetItem[] = JSON.parse(JSON.stringify(ASSET_ITEMS))
const PRISTINE_LOGS = JSON.parse(JSON.stringify(ASSET_LOGS))

beforeEach(() => {
  stubSession()
})
afterEach(() => {
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...JSON.parse(JSON.stringify(PRISTINE_ITEMS)))
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...JSON.parse(JSON.stringify(PRISTINE_LOGS)))
  vi.unstubAllGlobals()
})

describe('状态现算: 持有人/状态由流转日志算出来', () => {
  it('无日志 = 闲置在库', () => {
    expect(statusOf(byId('01-01-2026-00001'))).toBe('闲置')
    expect(holderOf(byId('01-01-2026-00001'))).toBe('')
  })
  it('领用后在用, 持有人=领用人', () => {
    expect(statusOf(byId('ZC-2026-001'))).toBe('在用')
    expect(holderOf(byId('ZC-2026-001'))).toBe('陈珊')
  })
  it('AS0001 领用→归还→送修→修复 链终态=闲置在库 (修复回在库)', () => {
    expect(statusOf(byId('AS0001'))).toBe('闲置')
    expect(holderOf(byId('AS0001'))).toBe('')
  })
  it('盘点不改状态', () => {
    pushLog('ZC-2026-001', '盘点', '2026-09-23', '', '核对无误')
    expect(statusOf(byId('ZC-2026-001'))).toBe('在用')
    expect(holderOf(byId('ZC-2026-001'))).toBe('陈珊')
  })
  it('送修→维修中, 再报废→已报废终态 (SRC: 状态机在服务端同判, 前端现算消费同一份日志)', () => {
    pushLog('ZC-2026-002', '送修', '2026-09-23')
    expect(statusOf(byId('ZC-2026-002'))).toBe('维修中')
    pushLog('ZC-2026-002', '报废', '2026-09-23')
    expect(statusOf(byId('ZC-2026-002'))).toBe('已报废')
  })
  it('D1 吃水按 id 正序重排 (真轨 AL+主键形状): 后端倒序下发的多日志资产不再算反 (领用→报废 = 已报废)', () => {
    // 真轨 id = 「AL+主键」(AssetQueryService 出口, 实抓 AL1~AL14); T5 失败格形态 (台式机B):
    // bootstrap 倒序下发 [报废(id大), 领用(id小)], 修前 .at(-1) 吃到领用 → 现算「在用」
    applyAssetLogs([
      { id: 'AL14', assetId: 'D1X', kind: '报废', who: '', at: '2026-10-17', note: '报废原因', by: '系统（申请单落账）' },
      { id: 'AL11', assetId: 'D1X', kind: '领用', who: '李仕测试', at: '2026-09-01', note: '', by: '李仕测试' },
    ])
    expect(ASSET_LOGS.map((l) => l.id)).toEqual(['AL11', 'AL14']) // 落槽即主键升序 (状态机/在借现算的消费序)
    const probe = { id: 'D1X' } as AssetItem // 现算只按 assetId 查日志, 不要求台账注册
    expect(statusOf(probe)).toBe('已报废')
    expect(holderOf(probe)).toBe('')
  })
  it('D1 重排键兼容纯数字 id; base36 mock 种子形状解不出数值保原序', () => {
    applyAssetLogs([
      { id: '14', assetId: 'D1Y', kind: '报废', who: '', at: '2026-10-17', note: '', by: 'x' },
      { id: '11', assetId: 'D1Y', kind: '领用', who: '李仕测试', at: '2026-09-01', note: '', by: 'x' },
    ])
    expect(ASSET_LOGS.map((l) => l.id)).toEqual(['11', '14'])
    expect(statusOf({ id: 'D1Y' } as AssetItem)).toBe('已报废')
    // mock 种子 AL+base36: 剥前缀后仍含字母 → NaN 判等, 落槽序 = 下发序不动
    const seed = JSON.parse(JSON.stringify(ASSET_LOGS_SEED)) as AssetLog[]
    applyAssetLogs(seed.slice().reverse())
    expect(ASSET_LOGS.map((l) => l.id)).toEqual(seed.map((l) => l.id))
  })
})

describe('是否租赁 与 到期时间 (AS6, SRC biz/assets.js lease 组)', () => {
  it('存量老档没有 lease 一栏 → 按「购买」理解, 不回填', () => {
    expect(assetLease(byId('ZC-2026-001'))).toBe('购买')
    expect(assetLease({ lease: false })).toBe('购买')
    expect(assetLease({ lease: undefined })).toBe('购买')
    expect(assetLease({ lease: true })).toBe('租赁')
  })
  it('到期时间落哪个键跟「是否租赁」走, 界面日期框标签也跟着变', () => {
    expect(assetDueKey('租赁')).toBe('leaseTo')
    expect(assetDueKey('购买')).toBe('useTo')
    expect(assetDueLabel('租赁')).toBe('租赁到期时间')
    expect(assetDueLabel('购买')).toBe('使用到期时间')
  })
  it('assetDue 按当前来源取那一个日期', () => {
    expect(assetDue(byId('ZC-2026-001'))).toBe('') // 存量购买档两键皆空
    const rented = { ...byId('ZC-2026-001'), lease: true, leaseTo: '2027-08-15', useTo: '2020-01-01' }
    expect(assetDue(rented)).toBe('2027-08-15') // 只看来源对应的那一个键
    expect(assetDue({ ...rented, lease: false })).toBe('2020-01-01')
  })
})

describe('库存预警配置 (AS6, bootstrap 第三键 assetWarn)', () => {
  afterEach(() => {
    ASSET_WARN.splice(0, ASSET_WARN.length)
  })
  it('applyAssetWarn: 数组整组覆写 / 非数组保留现值 / [] 合法真空态', () => {
    applyAssetWarn([{ assetCat: '9002', minQty: 3 }, { assetCat: '9003', minQty: null }])
    expect(ASSET_WARN).toEqual([{ assetCat: '9002', minQty: 3 }, { assetCat: '9003', minQty: null }])
    applyAssetWarn('脏值')
    expect(ASSET_WARN).toHaveLength(2)
    applyAssetWarn([])
    expect(ASSET_WARN).toHaveLength(0)
  })
  it('saveAssetWarn mock 轨本地原地重注; minQty null = 不预警', async () => {
    await saveAssetWarn([{ assetCat: '9002', minQty: 5 }])
    expect(ASSET_WARN).toEqual([{ assetCat: '9002', minQty: 5 }])
    await saveAssetWarn([{ assetCat: '9002', minQty: null }])
    expect(ASSET_WARN).toEqual([{ assetCat: '9002', minQty: null }])
  })
})

describe('D4 类别轨 (W2 换 id 面): 种子 cat=行 id, 反查按 id 命中 label; 未命中存量回退原值显示', () => {
  it('行 id 命中出字典名 (台账类别列/看板柱), 中文名/数字旧码等未命中存量回退原值 (S3 读兼容, 不炸不洗)', () => {
    const names = assetDictRows('assetCat').map((c) => c.name)
    for (const a of ASSET_ITEMS) {
      expect(names).toContain(catNameOf(a.cat)) // 命中行 id 出 label / 未命中回退原值 (两形态都是字典名)
    }
    expect(catNameOf('9002')).toBe('笔记本电脑') // 行 id 命中
    expect(catNameOf('标注工位设备')).toBe('标注工位设备') // V62 未命中存量回退原值
    expect(catNameOf('01')).toBe('01') // dict_value 数字旧码不再解析, 回退原值显示 (F3 写侧退役双轨不复活)
  })
  it('按类别分组柱: 行 id 行与中文名混存行归并同柱 (笔记本电脑 3 + 台式机 2), 无裸 id 柱', () => {
    const gs = boardByCat(ASSET_ITEMS)
    expect(gs).toHaveLength(2)
    expect(gs.find((r) => r.label === '笔记本电脑')?.value).toBe(3) // ZC-2026-001(9002) + AS0001(中文名) + 01-01(9002)
    expect(gs.find((r) => r.label === '台式机')?.value).toBe(2) // ZC-2026-002(中文名) + 01-04(9003)
  })
  it('低库存按 id 面计数: 9002 键在册 2 件 (中文名存量行不参与, S3 读兼容同语义), 阈值 2 不警 / 3 警', () => {
    const w2 = boardWarns(ASSET_ITEMS, ASSET_LOGS, [{ assetCat: '9002', minQty: 2 }], todayText())
    expect(w2.find((w) => w.key === 'lowstock')?.n).toBe(0)
    const w3 = boardWarns(ASSET_ITEMS, ASSET_LOGS, [{ assetCat: '9002', minQty: 3 }], todayText())
    expect(w3.find((w) => w.key === 'lowstock')?.n).toBe(1)
  })
})

describe('F8 使用部门轨 (W2 换 id 面; 2026-11-02 org 界面词改名): 种子 org=行 id, 台账使用部门列全出中文名', () => {
  it('行 id 命中出「总公司」; org 空 = 原站存量脏档显空; 导入对旧码 01 照旧拦 (id 面认不出)', () => {
    const rows = assetDictRows('assetOrg')
    for (const a of ASSET_ITEMS) {
      if (!a.org) continue // org 空 = 原站存量脏档, 列显空不算裸 id
      expect(rows.find((o) => o.id === a.org)?.name).toBe('总公司') // 9001 命中
      expect(orgNameOf(a)).toBe('总公司')
    }
    // 写侧退役钉 (F3 类别同口径): 导入传旧码 01 → 公司拦 (行 id/标识/中文名三认都不含它), 双轨不复活
    const p = parseImportCsv('资产编号,使用部门,名称,类别\nF8-X1,01,旧码机,显示器')
    expect(p.issues).toHaveLength(1)
    expect(p.issues[0].why).toContain('使用部门「01」不在字典里')
  })
})

describe('统计卡与合计 (原站 2026-09-23 实测逐格)', () => {
  it('在册 5 / 报废丢失 0 / 在用 2 / 闲置 3 / 维修 0 / 价格合计 19,888', () => {
    expect(ledgerStats()).toEqual({ onBook: 5, retired: 0, inUse: 2, idle: 3, repair: 0, bookValue: 19888 })
  })
  it('按人查看: 陈珊 2 件 · 价格 1,000 (ZC-2026-001 自 2026-09-16)', () => {
    const gs = groupByHolder()
    expect(gs).toHaveLength(1)
    expect(gs[0].who).toBe('陈珊')
    expect(gs[0].count).toBe(2)
    expect(gs[0].value).toBe(1000)
    expect(gs[0].entries.find((e) => e.a.id === 'ZC-2026-001')?.since).toBe('2026-09-16')
  })
})

describe('写动作', () => {
  it('createAsset: 编号人工化 —— 手输编号原样落 id + 建档人留痕+租赁三键, 进在册闲置', async () => {
    const a = await createAsset({ code: 'ZGS-BJBDN-0099', org: '9001', name: 'MacBook Pro 14 寸', cat: '9002', model: '', sn: '', buyOn: '2026-09-01', price: 15000, lease: true, consumable: false, isPublic: false, leaseTo: '2029-09-01', useTo: '', place: '', dept: '', project: '', note: '' })
    expect(a.id).toBe('ZGS-BJBDN-0099')
    expect(a.by).toBe('管理员')
    expect(a.lease).toBe(true)
    expect(assetDue(a)).toBe('2029-09-01')
    expect(statusOf(a)).toBe('闲置')
  })
  it('removeAsset 不级联删流转日志 (SRC 只增不改)', async () => {
    await removeAsset('AS0001')
    expect(byId('AS0001')).toBeUndefined()
    expect(ASSET_LOGS.filter((l) => l.assetId === 'AS0001')).toHaveLength(4)
  })
  it('updateAsset 不许改 id', async () => {
    await updateAsset('ZC-2026-001', { id: 'HACK', name: '改名' } as Partial<AssetItem>)
    expect(byId('ZC-2026-001').name).toBe('改名')
  })
})

describe('导出台账 ↔ 批量导入 (AS6 只建不覆盖)', () => {
  it('导出表头 = 16 可填列 + 当前持有人/起提日期 (2026-10-21 起可导) + 只导出不导入的 状态 列, 共 19 列 (后端 ledgerHeaders 同序; V330 增是否公共列)', () => {
    expect(exportLedgerCsv().split('\n')[0]).toBe('资产编号,使用部门,名称,类别,型号,序列号SN,购入日期,价格,是否租赁,是否易耗品,是否公共,到期时间,存放地,使用区域,使用项目,备注,当前持有人,起提日期,状态')
  })
  it('导出行: 是否租赁/到期时间按来源出 (存量购买档出「购买」+空), 易耗品出「否」', () => {
    const rows = exportLedgerCsv().split('\n')
    const zc1 = rows.find((r) => r.startsWith('ZC-2026-001,'))!
    expect(zc1).toContain(',1000,购买,否,否,,PF-3XK7T2,')
    const rented = { ...byId('ZC-2026-001'), lease: true, leaseTo: '2027-08-15' }
    ASSET_ITEMS.splice(ASSET_ITEMS.indexOf(byId('ZC-2026-001')), 1, rented)
    expect(exportLedgerCsv().split('\n').find((r) => r.startsWith('ZC-2026-001,'))!).toContain(',1000,租赁,否,否,2027-08-15,')
  })
  it('编号人工化: 编号必读必判重 —— 库内重号整行跳过不覆盖, 新号原样落库', async () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别\nZC-2026-001,总公司,撞号机,显示器\nNEW-IMP-1,总公司,导入新机器,显示器')
    expect(p.issues).toHaveLength(1)
    expect(p.issues[0].why).toBe('编号「ZC-2026-001」已经有一件了 —— 已删除的旧档也占号，请换一个')
    expect(byId('ZC-2026-001').name).toBe('联想ThinkPad X1 笔记本') // 不覆盖系统里那一件
    expect(p.rows[0]).toMatchObject({ kind: '新增', id: 'NEW-IMP-1' })
    const r = await applyImport(p)
    expect(r.created).toBe(1)
    expect(byId('NEW-IMP-1')?.name).toBe('导入新机器') // 编号人工化: 落库 id = 表里填的编号
  })
  it('编号人工化: 缺号 / 超 32 字符整行不导', () => {
    const p = parseImportCsv('公司,名称,类别,资产编号\n总公司,无号机,显示器,\n总公司,长号机,显示器,ABCDEFGHIJABCDEFGHIJABCDEFGHIJKLM')
    expect(p.issues.map((i) => i.why)).toEqual(['新建资产必须填「编号」', '编号「ABCDEFGHIJABCDEFGHIJABCDEFGHIJKLM」超过 32 个字符'])
  })
  it('判重编码化 2026-10-22: 同 SN 异编号放行, 全部照建 (判重只剩编号)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,序列号SN\nIMP-A,总公司,新甲,显示器,THINKPAD X1 CARBON\nIMP-B,总公司,新乙,显示器,SN-OTHER')
    expect(p.rows.map((r) => r.name)).toEqual(['新甲', '新乙'])
  })
  it('判重编码化: 与库内同名同型号同价格同购入日, 异编号照建 (买两张一样的桌子)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,型号,购入日期,价格\nIMP-C,总公司,荣耀笔记本电脑,显示器,35435435435,2026-09-22,"5,888.00"')
    expect(p.rows).toHaveLength(1) // 与种子同组合, 异编号不再被组合键拦
    const p2 = parseImportCsv('资产编号,使用部门,名称,类别\nIMP-D1,总公司,经理桌,显示器\nIMP-D2,总公司,经理桌,显示器')
    expect(p2.rows.map((r) => r.id)).toEqual(['IMP-D1', 'IMP-D2']) // 批内两行同款也全进
  })
  it('表内两行同 SN 异编号: 都建 (判重只剩编号)', async () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,序列号SN\nIMP-E,总公司,首批,显示器,SN-A\nIMP-F,总公司,第二批,显示器,SN-A')
    expect(p.rows.map((r) => r.id)).toEqual(['IMP-E', 'IMP-F'])
    const r = await applyImport(p)
    expect(r).toEqual({ created: 2, skipped: 0 })
  })
  it('新建行: 公司/类别写中文名也认; 是否租赁空按购买收, 到期时间按来源落键', async () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,价格,是否租赁,到期时间\nIMP-G,总公司,显示器A,显示器,800,租赁,2027-06-01')
    expect(p.rows[0].kind).toBe('新增')
    expect(p.rows[0].patch.lease).toBe(true)
    expect(p.rows[0].patch.leaseTo).toBe('2027-06-01')
    expect(p.rows[0].patch.useTo).toBeUndefined()
    const r = await applyImport(p)
    expect(r.created).toBe(1)
    expect(byId('IMP-G')?.cat).toBe('9004') // 导入绑定产行 id (中文名「显示器」归一)
    expect(assetDue(byId('IMP-G') as AssetItem)).toBe('2027-06-01')
  })
  it('是否租赁写了别的 → 整行拦下 (它决定到期时间落哪个键)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,是否租赁\nF8-X2,总公司,怪机器,显示器,借的')
    expect(p.issues[0].why).toBe('是否租赁「借的」只认 购买 / 租赁')
  })
  it('新建缺编号/缺公司/缺名称 → 整行不导入 (每行都是新建, 全行要求)', () => {
    const p = parseImportCsv('资产编号,使用部门,名称\nNEW-404,,无公司机器')
    expect(p.issues[0].why).toBe('新建资产必须填「使用部门」')
    const p2 = parseImportCsv('资产编号,使用部门,名称\nNEW-405,总公司,')
    expect(p2.issues[0].why).toBe('新建资产必须有名称')
    const p3 = parseImportCsv('资产编号,使用部门,名称\n,总公司,无号机器')
    expect(p3.issues[0].why).toBe('新建资产必须填「编号」')
  })
  it('批内两行同号: 第二行跳 (与库内重同句), 首行照建', async () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别\nDUP-1,总公司,先到机,显示器\nDUP-1,总公司,后到机,显示器')
    expect(p.issues.map((i) => i.name)).toEqual(['后到机'])
    expect(p.issues[0].why).toBe('编号「DUP-1」已经有一件了 —— 已删除的旧档也占号，请换一个')
    const r = await applyImport(p)
    expect(r.created).toBe(1)
    expect(byId('DUP-1')?.name).toBe('先到机')
  })
  it('全量导出→再解析 = 零新建; 编号人工化后五行编号全被占用 (判重只剩编号)', () => {
    const p = parseImportCsv(exportLedgerCsv())
    expect(p.rows).toHaveLength(0)
    expect(p.issues).toHaveLength(5)
    expect(p.issues.filter((i) => i.why.includes('编号'))).toHaveLength(2) // 01-01/01-04 (org 空的三枚先折使用部门必填)
    expect(importPreview(p)).toMatchObject({ total: 0, add: 0, bad: 5 })
  })
  it('旧模板的「保修至」列当多余列忽略, 不借壳给「到期时间」', () => {
    const p = parseImportCsv('资产编号,使用部门,名称,类别,保修至,到期时间\nWT-1,总公司,保修到期机,显示器,2020-01-01,2028-01-01')
    expect(p.issues).toHaveLength(0)
    expect(p.rows[0].patch.useTo).toBe('2028-01-01') // 只看到期时间列
    expect(p.rows[0].patch).not.toHaveProperty('warrantyTo')
    expect(p.rows[0].patch).not.toHaveProperty('leaseTo') // 购买行不落 leaseTo
  })
})

describe('按人查看 F123: 只看持有人不看状态 (SRC biz/assets.js assetState holder 状态机)', () => {
  afterEach(() => {
    ASSET_LEFT_EMPLOYEES.splice(0, ASSET_LEFT_EMPLOYEES.length)
  })
  const lastId = (): string => `ALTEST${ASSET_LOGS.length}`

  it('送修保留 holder: 维修中在人名下不再消失, since=送修日', () => {
    ASSET_LOGS.push({ id: lastId(), assetId: 'ZC-2026-001', kind: '送修', who: '', at: '2026-09-25', note: '', by: '管理员' })
    const g = groupByHolder().find((x) => x.who === '陈珊')
    expect(g).toBeTruthy()
    expect(g!.entries.find((e) => e.a.id === 'ZC-2026-001')?.since).toBe('2026-09-25')
  })
  it('修复恢复送修前持有人; 报废清空不入组; 丢失保留入组', () => {
    ASSET_LOGS.push({ id: lastId(), assetId: 'ZC-2026-001', kind: '送修', who: '', at: '2026-09-25', note: '', by: '管理员' })
    ASSET_LOGS.push({ id: lastId(), assetId: 'ZC-2026-001', kind: '修复', who: '', at: '2026-09-26', note: '', by: '管理员' })
    expect(groupByHolder().find((x) => x.who === '陈珊')!.count).toBe(2)
    ASSET_LOGS.push({ id: lastId(), assetId: 'ZC-2026-002', kind: '报废', who: '', at: '2026-09-27', note: '', by: '管理员' })
    expect(groupByHolder().find((x) => x.who === '陈珊')!.count).toBe(1)
    ASSET_LOGS.push({ id: lastId(), assetId: 'AS0001', kind: '调拨', who: '赵立佳', at: '2026-09-27', note: '', by: '管理员' })
    ASSET_LOGS.push({ id: lastId(), assetId: 'AS0001', kind: '丢失', who: '', at: '2026-09-28', note: '', by: '管理员' })
    const g = groupByHolder().find((x) => x.who === '赵立佳')
    expect(g).toBeTruthy()
    expect(g!.count).toBe(1)
  })
  it('离职者排最前; badge 三态: 离职/花名册外/在职无名牌', () => {
    ASSET_LEFT_EMPLOYEES.push('赵立佳')
    ASSET_LOGS.push({ id: lastId(), assetId: 'AS0001', kind: '调拨', who: '赵立佳', at: '2026-09-27', note: '', by: '管理员' })
    const gs = groupByHolder()
    expect(gs[0].who).toBe('赵立佳')
    expect(gs[0].left).toBe(true)
    expect(gs[0].unknown).toBe(false)
    expect(gs.find((x) => x.who === '陈珊')!.left).toBe(false)
    // 花名册 (directory 全员, AS1) 之外的人 → unknown
    ASSET_LOGS.push({ id: lastId(), assetId: 'ZC-2026-002', kind: '调拨', who: '临时工老王', at: '2026-09-28', note: '', by: '管理员' })
    const u = groupByHolder().find((x) => x.who === '临时工老王')
    expect(u!.unknown).toBe(true)
    expect(u!.left).toBe(false)
    expect(holderFlagOf('陈珊')).toEqual({ left: false, unknown: false })
    expect(holderFlagOf('张三丰')).toEqual({ left: false, unknown: true })
  })
  it('空态: 无任何挂名持有人 → groups 空', () => {
    for (const id of ['ZC-2026-001', 'ZC-2026-002']) {
      ASSET_LOGS.push({ id: lastId(), assetId: id, kind: '归还', who: '', at: '2026-09-29', note: '', by: '管理员' })
    }
    expect(groupByHolder()).toHaveLength(0)
  })
})
