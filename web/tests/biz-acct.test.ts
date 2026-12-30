// 会计科目纯函数语义单测 (F98, 照 SRC AcctPolicy.deriveLeaf / validateReferences + AcctSubjects.vue exportSubjects)
// 核心钉死: leaf 不信种子声明值、只信编码树推导 (8 条声明与推导不一致)、
// 映射对支出细目 100% 覆盖且引用的科目都存在 (SRC 启动期校验的两条)、导出列与推导值同步。
import { describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API → 数组真轨初始空 (L23); 本文件测「种子形状/现算吃种子」,
// mock 轨语义, 须显式 stub (assets-wiring L21 先例)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  ACCT_EXP_MAPS, ACCT_SUBJECTS, acctLeafCodes, acctSubjectNames, acctSubjectRows, acctSubjectsCsv,
} from '@/data/acct'
import { EXP_TREE } from '@/data/exptree'

describe('acct 种子规模 (SRC acct-subjects.json / acct-map-default.json 逐字)', () => {
  it('63 个科目 · 编码唯一 · 26 条映射 · 映射序 = 表序', () => {
    expect(ACCT_SUBJECTS).toHaveLength(63)
    expect(new Set(ACCT_SUBJECTS.map((s) => s.code)).size).toBe(63)
    expect(ACCT_EXP_MAPS).toHaveLength(26)
    expect(new Set(ACCT_EXP_MAPS.map((m) => m.node)).size).toBe(26)
    // 页面不排序不分页：表序就是种子序（原站实测前 12 行同序）
    expect(ACCT_SUBJECTS.slice(0, 12).map((s) => s.code))
      .toEqual(['1001', '1002', '1122', '1123', '1331', '1221', '1221.99', '1601', '1602', '1606', '2202', '2203'])
  })
  it('类别只有 资产/负债/权益/成本/损益 五类（按种子出现序），方向只有 借/贷', () => {
    expect([...new Set(ACCT_SUBJECTS.map((s) => s.cat))]).toEqual(['资产', '负债', '权益', '成本', '损益'])
    expect([...new Set(ACCT_SUBJECTS.map((s) => s.dir))].sort()).toEqual(['借', '贷'])
  })
})

describe('acctLeafCodes (SRC: 明细科目由编码树推导，不是手工标的)', () => {
  it('判据只有一条：没有以「本编码.」开头的下级', () => {
    const rows = acctSubjectRows()
    expect(rows.filter((s) => !s.leaf).map((s) => s.code))
      .toEqual(['1221', '2211', '2221', '2241', '5001', '5401', '6601', '6602', '6603'])
    expect(rows.filter((s) => s.leaf)).toHaveLength(54)
  })
  it('种子里 8 条手工声明与推导不一致 —— 渲染取推导值 (银行存款有辅助核算仍是明细)', () => {
    const rows = acctSubjectRows()
    expect(rows.filter((s) => s.leaf !== s.declared).map((s) => s.code))
      .toEqual(['1002', '1122', '1123', '1331', '1601', '2202', '2203', '6001'])
    const bank = rows.find((s) => s.code === '1002')!
    expect(bank.declared).toBe(false) // 声明「汇总」会把期初挡在门外
    expect(bank.leaf).toBe(true)
    expect(bank.aux).toEqual(['账户'])
  })
  it('三级编码 (1221.99) 只把 1221 记为有下级，不影响同族兄弟', () => {
    const leaves = acctLeafCodes([{ code: '1221', name: '', cat: '资产', dir: '借', leaf: false },
      { code: '1221.99', name: '', cat: '资产', dir: '借', leaf: true }])
    expect([...leaves]).toEqual(['1221.99'])
  })
})

describe('映射完整性 (SRC validateReferences + 启动期 100% 覆盖校验)', () => {
  it('26 条映射与支出分类树节点集双向相等：细目不漏、映射不指向不存在的细目', () => {
    const tree = new Set(EXP_TREE.map((n) => n.id))
    const mapped = new Set(ACCT_EXP_MAPS.map((m) => m.node))
    expect([...tree].filter((x) => !mapped.has(x))).toEqual([])
    expect([...mapped].filter((x) => !tree.has(x))).toEqual([])
  })
  it('借贷方引用的科目都存在（挂在缺失科目上会让余额算重）', () => {
    const known = new Set(ACCT_SUBJECTS.map((s) => s.code))
    const bad = ACCT_EXP_MAPS.flatMap((m) => [m.debit, m.credit].filter((c) => c && !known.has(c)))
    expect(bad).toEqual([])
  })
  it('高危条目只有 E5-1 一条，文案含原站的 ** 星号（SRC 未做 markdown 渲染，照抄）', () => {
    const warned = ACCT_EXP_MAPS.filter((m) => m.warn)
    expect(warned.map((m) => m.node)).toEqual(['E5-1'])
    expect(warned[0]!.warn).toContain('增值税缴纳是**清偿负债**，不是费用')
    expect(warned[0]!.debit).toBe('2221.01') // 借方是负债科目而非损益 —— 这条最容易错
  })
})

describe('acctSubjectNames / acctSubjectsCsv (页面两处消费方)', () => {
  it('编码 → 名称，未知编码回空串（SRC nameOf[code] || \'\' 同语义）', () => {
    const names = acctSubjectNames()
    expect(names['5401']).toBe('主营业务成本')
    expect(names['9999']).toBeUndefined()
    expect(names['9999'] || '').toBe('')
  })
  it('CSV 六列 · 64 行 · 明细列取推导值 · 名称不带缩进 · 辅助核算用 / 连接', () => {
    const lines = acctSubjectsCsv().split('\r\n')
    expect(lines[0]).toBe('编码,名称,类别,方向,明细,辅助核算')
    expect(lines).toHaveLength(64)
    expect(lines[2]).toBe('1002,银行存款,资产,借,是,账户')
    expect(lines[6]).toBe('1221,其他应收款,资产,借,否,员工')
    expect(lines).not.toContain('　库存现金') // 全角空格只是表内缩进，不进导出
  })
})
