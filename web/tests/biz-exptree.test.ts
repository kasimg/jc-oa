// 支出分类树纯函数语义单测 (F96, 搬 SRC biz/expTree.js + biz/finance.js 挂点段)
// 核心钉死: 最长前缀左匹配、删除拦截的每一条原因、映射校验、遮蔽提示、挂点差异留痕,
// 以及 EXP_TREE→REIM_EXP_TREE 派生与旧扁平 26 行逐字同 (单源切换不许动报销定档下拉口径)。
// 显式钉 mock 轨 (L04 system-tags-f117 先例): 六条写链自 L05 起缺省打真 POST, 本文件测的是
// 纯函数与本地 mutate, 必须零网络 —— API 轨的接线钉在 tests/exptree-wiring.test.ts。
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  EXP_MAP, EXP_TREE, REIM_EXP_TREE,
  buildExpMap, checkExpMap, checkHooks, expAdd, expChildren, expDeleteBlock,
  expDescendants, expIsLeaf, expMapShadow, expNode, expPath, expPathText,
  expRemove, expRename, expRoots, hookChanges, matchExpNote,
  type ExpMapRow,
} from '@/data/exptree'

const map = (id: string, note: string, node: string): ExpMapRow => ({ id, note, node })

describe('expTree 结构与路径 (F96)', () => {
  it('roots 恰为六个一级节点, 顺序 = 源 seed 顺序', () => {
    expect(expRoots(EXP_TREE).map((n) => n.id)).toEqual(['E1', 'E2', 'E3', 'E4', 'E5', 'E9'])
  })

  it('expPathText 全路径以「 / 」连接; 不存在的节点回 —', () => {
    expect(expPathText(EXP_TREE, 'E3-2-1')).toBe('生产成本-管理成本 / 水电 / 电费')
    expect(expPathText(EXP_TREE, 'E9')).toBe('其他')
    expect(expPathText(EXP_TREE, 'EX-不存在')).toBe('—')
  })

  it('expPath 带 guard 防环 (自引用也走得出且不卡死)', () => {
    const cyc = [{ id: 'A', pid: 'A', name: '甲' }]
    expect(expPath(cyc, 'A').length).toBeLessThanOrEqual(20)
  })

  it('expChildren / expDescendants 按 pid 层级', () => {
    expect(expChildren(EXP_TREE, 'E3-2').map((n) => n.id)).toEqual(['E3-2-1', 'E3-2-2'])
    expect(expDescendants(EXP_TREE, 'E3')).toContain('E3-2-1')
  })

  it('expIsLeaf 看的是有没有子节点 (SRC 原版误查 n.parent 恒真, 本仓按 pid 修正)', () => {
    expect(expIsLeaf(EXP_TREE, 'E3-2')).toBe(false)
    expect(expIsLeaf(EXP_TREE, 'E3-2-1')).toBe(true)
    expect(expIsLeaf(EXP_TREE, 'E9')).toBe(true)
  })

  it('REIM_EXP_TREE 派生与旧扁平 26 行逐字同 —— 报销定档下拉零改动回归钉', () => {
    const OLD: { code: string, name: string }[] = [
      { code: 'E1', name: '生产成本-人工成本' },
      { code: 'E1-1', name: '生产成本-人工成本 / 工资' },
      { code: 'E1-2', name: '生产成本-人工成本 / 社保' },
      { code: 'E1-3', name: '生产成本-人工成本 / 公积金' },
      { code: 'E2', name: '生产成本-项目成本' },
      { code: 'E2-1', name: '生产成本-项目成本 / 标注服务费' },
      { code: 'E2-2', name: '生产成本-项目成本 / 技术服务费' },
      { code: 'E2-3', name: '生产成本-项目成本 / 采集服务费' },
      { code: 'E2-4', name: '生产成本-项目成本 / 外协采购' },
      { code: 'E3', name: '生产成本-管理成本' },
      { code: 'E3-1', name: '生产成本-管理成本 / 房租' },
      { code: 'E3-2', name: '生产成本-管理成本 / 水电' },
      { code: 'E3-2-1', name: '生产成本-管理成本 / 水电 / 电费' },
      { code: 'E3-2-2', name: '生产成本-管理成本 / 水电 / 水费' },
      { code: 'E3-3', name: '生产成本-管理成本 / 物业' },
      { code: 'E3-4', name: '生产成本-管理成本 / 办公采购' },
      { code: 'E3-5', name: '生产成本-管理成本 / 差旅费' },
      { code: 'E3-6', name: '生产成本-管理成本 / 业务招待' },
      { code: 'E4', name: '财务成本' },
      { code: 'E4-1', name: '财务成本 / 手续费' },
      { code: 'E4-2', name: '财务成本 / 贷款利息' },
      { code: 'E5', name: '税费成本' },
      { code: 'E5-1', name: '税费成本 / 增值税' },
      { code: 'E5-2', name: '税费成本 / 附加税' },
      { code: 'E5-3', name: '税费成本 / 企业所得税' },
      { code: 'E9', name: '其他' },
    ]
    expect(REIM_EXP_TREE.value).toEqual(OLD)
  })
})

describe('matchExpNote 左匹配取最长 (F96)', () => {
  const maps = [map('M2', '服务费', 'E2-1'), map('M4', '技术服务费', 'E2-2'), map('M7', '电费', 'E3-2-1')]

  it('「技术服务费6月」命中更长的「技术服务费」而不是「服务费」', () => {
    expect(matchExpNote(maps, '技术服务费6月结算')?.id).toBe('M4')
  })

  it('前缀不成立则不命中; 空摘要不命中', () => {
    expect(matchExpNote(maps, '7月服务费')).toBeNull()
    expect(matchExpNote(maps, '')).toBeNull()
  })

  it('种子 EXP_MAP 上自检口径成立: 电费→E3-2-1、工资→E1-1; 「嘉创X月份工资」不以备注开头则不命中', () => {
    expect(matchExpNote(EXP_MAP, '电费')?.node).toBe('E3-2-1')
    expect(matchExpNote(EXP_MAP, '工资8月')?.node).toBe('E1-1')
    expect(matchExpNote(EXP_MAP, '嘉创8月份工资')).toBeNull() // 左匹配不是包含匹配
  })
})

describe('checkExpMap / buildExpMap / expMapShadow (F96)', () => {
  const tree = [{ id: 'A', pid: '', name: '一级' }, { id: 'A-1', pid: 'A', name: '细目' }]

  it('备注必填、节点必选、节点须在树里、只能指末级、同备注查重 (编辑自身豁免)', () => {
    expect(checkExpMap({ note: '  ', node: 'A-1' }, [], tree)).toBe('银行流水备注必填（如「技术服务费」）')
    expect(checkExpMap({ note: 'x', node: '' }, [], tree)).toBe('映射到的节点必选')
    expect(checkExpMap({ note: 'x', node: 'ZZ' }, [], tree)).toBe('这个节点已经不在分类树里了')
    expect(checkExpMap({ note: 'x', node: 'A' }, [], tree))
      .toBe('「一级」下面还有子分类 —— 映射只能指到末级分类，指到中间节点等于把它下面一整支的支出都归到它头上')
    expect(checkExpMap({ note: 'x', node: 'A-1' }, [map('m1', 'x', 'A-1')], tree))
      .toBe('已经有一条「x」了 —— 同一段备注配两条规则，谁生效要看谁更长，实际是谁也说不清')
    expect(checkExpMap({ note: 'x', node: 'A-1' }, [map('m1', 'x', 'A-1')], tree, map('m1', 'x', 'A-1'))).toBe('')
  })

  it('buildExpMap: 新增走 EM 前缀补 id, 编辑保原行字段且备注 trim', () => {
    const made = buildExpMap({ note: ' 运费 ', node: 'A-1' }, null, 'S1')
    expect(made).toMatchObject({ id: 'EMS1', note: '运费', node: 'A-1' })
    const edited = buildExpMap({ note: '运费2', node: 'A-1' }, map('m1', '运费', 'A-1'), 'S2')
    expect(edited.id).toBe('m1')
    expect(edited.note).toBe('运费2')
  })

  it('遮蔽提示双向: 被更长规则盖住 / 自己盖住更短规则; 编辑态豁免自身', () => {
    const maps = [map('a', '服务费', 'A-1'), map('b', '服务费用', 'A-1')]
    // 新备注「服务」会被两条更长规则抢走 (左匹配取最长)
    expect(expMapShadow(maps, '服务'))
      .toBe('以「服务」开头的摘要里，另有 2 条更长的规则会优先命中（服务费、服务费用）—— 左匹配取最长的那条')
    // 新备注比现有规则更长 → 反过来提醒「以这条为准」
    expect(expMapShadow([map('a', '水电', 'A-1')], '水电费'))
      .toBe('这条比 「水电」 更长，同时命中时以这条为准')
    // 编辑「服务费用」自己: 更长方向没有, 更短方向命中「服务费」→ 仍提示; 豁免 exist 后看更短方向
    expect(expMapShadow(maps, '服务费用', map('b', '服务费用', 'A-1')))
      .toBe('这条比 「服务费」 更长，同时命中时以这条为准')
    expect(expMapShadow(maps, '技术服务费')).toBe('')
  })
})

describe('expDeleteBlock 删除拦截 (F96)', () => {
  const tree = [
    { id: 'S', pid: '', name: '其他', sys: true },
    { id: 'P', pid: '', name: '有子' },
    { id: 'P-1', pid: 'P', name: '子' },
    { id: 'L', pid: '', name: '空叶' },
    { id: 'M', pid: '', name: '被映射' },
    { id: 'F', pid: '', name: '被流水' },
    { id: 'R', pid: '', name: '被报销' },
  ]
  const refs = {
    expMap: [map('x', 'n', 'M')],
    bankFlows: [{ detailNode: 'F' }, { detailNode: '', l1: 'P' }],
    reimbursements: [{ node: 'R' }],
  }

  it('每条拦截原因原样给人: sys/有子/映射/流水(细目或一级)/报销; 干净空叶放行', () => {
    expect(expDeleteBlock(tree, 'S', refs)).toBe('「其他」是系统默认条目，不可删除、不可改名')
    expect(expDeleteBlock(tree, 'P', refs)).toBe('该节点还有子节点，只有空叶子才能删除')
    expect(expDeleteBlock(tree, 'M', refs)).toBe('已有备注映射指向该节点，先解除映射')
    expect(expDeleteBlock(tree, 'F', refs)).toBe('已有银行流水记录挂在该节点上')
    expect(expDeleteBlock(tree, 'R', refs)).toBe('已有报销单以该节点为用途')
    expect(expDeleteBlock(tree, 'L', refs)).toBe('')
    expect(expDeleteBlock(tree, '不存在', refs)).toBe('节点不存在')
  })

  it('种子数据实况: E9 与所有被引用节点删不掉, 只有真空叶可删', () => {
    expect(expDeleteBlock(EXP_TREE, 'E9', { expMap: EXP_MAP })).toContain('系统默认条目')
    expect(expDeleteBlock(EXP_TREE, 'E3', { expMap: EXP_MAP })).toBe('该节点还有子节点，只有空叶子才能删除')
    expect(expDeleteBlock(EXP_TREE, 'E3-2-1', { expMap: EXP_MAP })).toBe('已有备注映射指向该节点，先解除映射')
  })
})

describe('节点 CRUD (F96, mock 轨本地 mutate)', () => {
  it('expAdd 新增返回 id 并挂上 pid; 空白名/同层重名抛拦截句 (与后端 EXP-0002/0003 同句)', async () => {
    const id = await expAdd('E3', 'F96 测试档')
    expect(id).toMatch(/^EX/)
    expect(expNode(EXP_TREE, id)?.pid).toBe('E3')
    await expect(expAdd('E3', 'F96 测试档')).rejects.toThrow('同一层下已有同名节点')
    await expect(expAdd('E3', '   ')).rejects.toThrow('名称不能为空')
    await expRemove(id)
    expect(expNode(EXP_TREE, id)).toBeNull()
  })

  it('expRename: sys 条目拒改, 同层重名拒改, 正常改名落地', async () => {
    await expect(expRename('E9', '改名')).rejects.toThrow('不可删除、不可改名')
    await expect(expRename('E3-1', '物业')).rejects.toThrow('同一层下已有同名节点')
    await expect(expRename('EX-不存在', '改名')).rejects.toThrow('节点不存在')
    await expRename('E3-4', '办公采购2')
    expect(expNode(EXP_TREE, 'E3-4')?.name).toBe('办公采购2')
    await expRename('E3-4', '办公采购') // 还原, 不污染种子
  })
})

describe('挂点纯函数 (F96, SRC biz/finance.js 段)', () => {
  it('hookChanges 只列差异且带全路径; 无差异为空', () => {
    const pathText = (id: string): string => expPathText(EXP_TREE, id)
    const cur = { settle: 'E2-4', salary: 'E1-1' }
    expect(hookChanges(cur, cur, pathText)).toEqual([])
    expect(hookChanges(cur, { settle: 'E2-1', salary: 'E1-1' }, pathText))
      .toEqual(['结算挂点：生产成本-项目成本 / 外协采购 → 生产成本-项目成本 / 标注服务费'])
  })

  it('checkHooks: 节点不存在/已停用都拦; 正常放行', () => {
    expect(checkHooks({ settle: 'ZZ', salary: 'E1-1' }, EXP_TREE)).toBe('结算挂点指向的节点不存在：ZZ')
    const tree = [{ id: 'A', pid: '', name: '甲', enabled: false }]
    expect(checkHooks({ settle: 'A', salary: 'A' }, tree)).toBe('节点「甲」已停用，不能作为结算挂点')
    expect(checkHooks({ settle: 'E2-4', salary: 'E1-1' }, EXP_TREE)).toBe('')
  })
})
