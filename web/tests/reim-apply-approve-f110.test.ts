// F110 读侧残留 · 报销列表/抽屉展示对齐 —— 判定与文案单源在 src/biz/reim.ts (diff-R16 §4)。
// 刀3 切片②: 发起/审批写面随写端点退役, 本文件只剩读侧三块: 驳回意见回显、payNoteText、
// verBadge/空态/支出归集 (SRC Reim.vue:105,111,317,344-347,405-407)。
import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

import {
  REJECT_LOG_PREFIX,
  REJECT_VIEW_LABEL,
  REIM_EMPTY_NOTE,
  REIM_EMPTY_TEXT,
  currentRejectNote,
  expenseStageText,
  verBadge,
} from '@/biz/reim'
import type { Reimbursement } from '@/data/reimbursements'

const VIEW = 'src/views/reim/index.vue'
// 2026-10-14 巨页拆分: 查看抽屉抽到 ReimDetailDrawer, 扫描面=view+组件并集 (文案单源钉照旧)
const DRAWER = 'src/components/ReimDetailDrawer.vue'
const viewSrc = readFileSync(VIEW, 'utf8') + readFileSync(DRAWER, 'utf8')

/** 报销行 (只给本文件判定要看的格) */
function row(over: Record<string, unknown> = {}): Pick<Reimbursement, 'id' | 'state' | 'payNote' | 'ver' | 'logs'> {
  return { id: 'BXF11001', state: '待总经办审批', payNote: '技术服务费', ver: 1, logs: [], ...over }
}

describe('biz/reim: 驳回意见回显与文案 (SRC Reim.vue:344-347)', () => {
  it('前缀逐字 + 从「驳回 · …」留痕现取，只在已驳回态取 (reject_note 后端只写不读、不下发)', () => {
    expect(REJECT_VIEW_LABEL).toBe('驳回意见：')
    const r = row({ state: '已驳回', logs: [
      { what: '发起报销申请' },
      { what: `${REJECT_LOG_PREFIX}发票金额与申请金额不符` },
    ] })
    expect(currentRejectNote(r)).toBe('发票金额与申请金额不符')
    // 多条驳回取最新那条
    const r2 = row({ state: '已驳回', logs: [
      { what: `${REJECT_LOG_PREFIX}第一版` },
      { what: `${REJECT_LOG_PREFIX}第二版` },
    ] })
    expect(currentRejectNote(r2)).toBe('第二版')
    // 非已驳回态恒空 (重提后 state 变回待财务审批、这一格自然清空)
    expect(currentRejectNote(row({ state: '待财务审批', logs: [{ what: `${REJECT_LOG_PREFIX}旧` }] }))).toBe('')
    expect(currentRejectNote(row({ state: '已驳回', logs: [{ what: '发起报销申请' }] }))).toBe('')
  })
})

describe('biz/reim: 支出归集四态 (SRC biz/reim.js:84-92 expenseStage；核销金额此页恒 0)', () => {
  it('补 SRC 第 4 态「已打款 · 待核销」，在途含 待总经办 (CLONE 原为三态、在途仅 待付款)', () => {
    expect(expenseStageText(row({ state: '已付款' }) as never))
      .toBe('已打款 · 待核销 · 看板暂按单据挂载兜底计入；建议在「银行流水 · 支出核销」里核销到对应流水')
    expect(expenseStageText(row({ state: '待付款' }) as never))
      .toBe('在途支出 · 归属已确认，款未打出，本期不进收支看板')
    expect(expenseStageText(row({ state: '待总经办审批' }) as never))
      .toBe('在途支出 · 归属已确认，款未打出，本期不进收支看板')
    expect(expenseStageText(row({ state: '待财务审批' }) as never)).toBe('尚未归属确认')
    expect(expenseStageText(row({ state: '已驳回' }) as never)).toBe('尚未归属确认')
  })
})

describe('biz/reim: 版本 badge 与空态两句 (SRC Reim.vue:317,294)', () => {
  it('verBadge 与空态文案逐字', () => {
    expect(verBadge(2)).toBe('第 2 版')
    expect(verBadge(1)).toBe('第 1 版')
    expect(REIM_EMPTY_TEXT).toBe('还没有报销单')
    expect(REIM_EMPTY_NOTE).toBe('发起报销时发票是必填附件')
  })
})

describe('视图与文案单源 (F110 读侧扫描钉)', () => {
  it('列表 ver>1 badge、空态两句、支出归集吃 expenseStageText', () => {
    // 刀3批4 迁 OaTable: ver badge 走 cell-state 槽, 行变量随槽名 row (词面不变)
    expect(viewSrc).toContain('v-if="row.ver > 1"')
    expect(viewSrc).toContain('{{ verBadge(row.ver) }}')
    expect(viewSrc).toContain('{{ REIM_EMPTY_TEXT }}')
    expect(viewSrc).toContain('{{ REIM_EMPTY_NOTE }}')
    expect(viewSrc).toContain("['支出归集', expenseStageText(r)]")
    // 旧自造空态「没有匹配的报销单」不得残留
    expect(viewSrc).not.toContain('没有匹配的报销单')
  })

  it('打款备注两处 (网银卡展示 + 复制) 吃 payNoteText 单源，不再各自拼串', () => {
    expect(viewSrc).toContain('{{ payNoteText(row) }}')
    expect(viewSrc).toContain('const text = payNoteText(r)')
    // 视图里不得再出现旧的裸拼接（复制函数与网银卡各一份）
    expect(viewSrc).not.toContain('${r.payNote} ${r.id}')
    expect(viewSrc).not.toContain('{{ viewRow.payNote }} {{ viewRow.id }}')
  })

  it('驳回意见回显吃 currentRejectNote + 前缀 (查看抽屉)', () => {
    expect(viewSrc).toContain('<b>{{ REJECT_VIEW_LABEL }}</b>{{ currentRejectNote(row) }}')
  })
})
