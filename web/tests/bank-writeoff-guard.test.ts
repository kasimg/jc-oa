// OPT-08 契约钉死: 无单据核销「强制表态」守卫 (借 SRC/biz/bank.js:396-400 checkMatch +
// web/src/biz/__tests__/biz-finance.test.js:974-976 断言集)。守卫是纯本地函数;
// 落账动作 L06 起双轨, 本文件走 mock 轨 (显式 stub 'mock', 同 tests/biz-exptree.test.ts 先例),
// API 轨的三键回灌与入参形状钉在 tests/fin-wiring.test.ts 的 L06 段。
import { beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 未设置 VITE_API_DOMAINS = 全实 API, mock 轨必须显式 stub (否则本文件会打真 fetch)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { BANK_FLOWS, type BankFlow, type WriteOffCandidate, checkNoDocWriteOff, confirmWriteOffNoDoc, writeOffCandidates } from '@/data/banks'
import { SETTLE_BILLS, supName } from '@/data/settles'

const fakeCand: WriteOffCandidate[] = [{ kind: '结算付款', docId: 'SB-TEST', target: '测试供应商', proj: '', amount: 1000, basis: '测试候选' }]

/** 造一笔挂进数组的合成流水: payer 决定候选有无, id 带 TEST 前缀防与种子撞号 */
function seedFlow(id: string, payer: string): BankFlow {
  const f: BankFlow = { id, date: '2026-09-10', dir: '支出', summary: '测试流水', detailNode: '', source: '', state: '待核销', amount: 1000, payer, account: '嘉创工商银行', proj: '', writeOffTo: '' }
  BANK_FLOWS.push(f)
  return f
}
/** 种子结算单没有停在「待付款」的, 测试内就地提一张 —— 有候选场景的 payer 源 */
function candPayer(): string {
  const bill = SETTLE_BILLS[0]
  expect(bill).toBeTruthy()
  bill.state = '待付款'
  const name = supName(bill.sup)
  expect(name).toBeTruthy()
  return name
}

describe('checkNoDocWriteOff: 一条都不选就落账=没判断过 (SRC biz-finance.test.js:974-976 语义)', () => {
  it('有候选、不指定项目、无备注 → 拦截且点名「没判断过」', () => {
    expect(checkNoDocWriteOff({ cands: fakeCand, proj: '', note: '' })).toContain('等于没判断过')
  })
  it('有候选但写了备注 → 放行 (表态过)', () => {
    expect(checkNoDocWriteOff({ cands: fakeCand, proj: '', note: '电话核对过' })).toBe('')
  })
  it('有候选但手工指定了项目 → 放行', () => {
    expect(checkNoDocWriteOff({ cands: fakeCand, proj: 'D101', note: '' })).toBe('')
  })
  it('无候选 (未归类池兜底) → 直接放行', () => {
    expect(checkNoDocWriteOff({ cands: [], proj: '', note: '' })).toBe('')
  })
  it('纯空白备注不算表态', () => {
    expect(checkNoDocWriteOff({ cands: fakeCand, proj: '', note: '   ' })).toContain('等于没判断过')
  })
})

describe('confirmWriteOffNoDoc: 无单据核销落账 (mock 轨本地 mutate)', () => {
  beforeEach(() => {
    BANK_FLOWS.splice(0, BANK_FLOWS.length)
  })

  it('有候选 + 零表态 → 拒绝, 流水保持待核销', async () => {
    const f = seedFlow('TEST-NODOC-BLOCKED', candPayer())
    expect(writeOffCandidates(f).length).toBeGreaterThan(0)
    await expect(confirmWriteOffNoDoc(f.id, { proj: '', note: '' })).rejects.toThrow('等于没判断过')
    expect(f.state).toBe('待核销')
  })

  it('有候选 + 备注表态 → 落账: 已核销 · 无单据 · 备注留痕 (trim 后落库)', async () => {
    const f = seedFlow('TEST-NODOC-NOTE', candPayer())
    await expect(confirmWriteOffNoDoc(f.id, { proj: '', note: ' 与对方电话核对, 非项目支出 ' })).resolves.toBeUndefined()
    expect(f.state).toBe('已核销')
    expect(f.writeOffTo).toBe('')
    expect(f.proj).toBe('') // 未手工指定 = 非项目支出
    expect(f.matchNote).toBe('与对方电话核对, 非项目支出')
  })

  it('手工指定项目 → 归属落定, 无需备注 (SRC manualProj 优先语义)', async () => {
    const f = seedFlow('TEST-NODOC-PROJ', candPayer())
    await expect(confirmWriteOffNoDoc(f.id, { proj: 'D101', note: '' })).resolves.toBeUndefined()
    expect(f.proj).toBe('D101')
  })

  it('无候选兜底: 不写备注也能落账 (未归类池的出口)', async () => {
    const f = seedFlow('TEST-NODOC-POOLED', '某某查无候选商贸行')
    expect(writeOffCandidates(f)).toHaveLength(0)
    await expect(confirmWriteOffNoDoc(f.id, { proj: '', note: '' })).resolves.toBeUndefined()
    expect(f.state).toBe('已核销')
  })

  it('重复落账 → 拒绝 (一笔支出流水最多核销一次)', async () => {
    const f = seedFlow('TEST-NODOC-TWICE', '某某查无候选商贸行')
    await expect(confirmWriteOffNoDoc(f.id, { proj: '', note: '' })).resolves.toBeUndefined()
    await expect(confirmWriteOffNoDoc(f.id, { proj: '', note: '' })).rejects.toThrow('最多核销一张单据')
  })

  it('已剔除的流水不能再核销 (剔除与核销互斥)', async () => {
    const f = seedFlow('TEST-NODOC-EXCLUDED', '某某查无候选商贸行')
    f.state = '已剔除'
    await expect(confirmWriteOffNoDoc(f.id, { proj: '', note: '' })).rejects.toThrow('剔除与核销互斥')
  })

  it('流水不存在 → 显式失败', async () => {
    await expect(confirmWriteOffNoDoc('TEST-NOPE', { proj: '', note: 'x' })).rejects.toThrow('流水不存在')
  })
})
