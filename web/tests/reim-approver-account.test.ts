// U09 · 报销链留痕的「实际审批人 = 姓名 + 账号」读侧面 (甲方需求 0924-2 第 4 条 / TASKS U09)
//
// 刀3 切片②: 发起/审批写端点退役 (引擎链回写), 本文件收读侧与展示面:
//  ① approverText 三分支 —— 全仓审批链共用的「姓名（账号）」拼法;
//  ② 演示种子的留痕一步都不带账号 —— 历史/演示档说不出账号就是「—」，不回填不猜。
// 写侧「created_by 真落库」钉在后端 ReimEngineMigrationFlowTest RE02 (引擎链留痕),
// 「logs[].acct 读侧反查」钉在后端 ReimApproverAccountU09Test (真库链)。
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { REIMBURSEMENTS } from '@/data/reimbursements'
import { approverText } from '@/utils/format'

describe('展示层: approverText 三分支 (全仓审批链共用这一份拼法)', () => {
  it('有账号 → 姓名（账号）', () => {
    expect(approverText('林川', 'linchuan')).toBe('林川（linchuan）')
  })
  it('说不出账号 → 纯姓名 (2026-10-19 翻案: 旧「（—）」全角破折号被读成「(一)」像人名, 占位退役)', () => {
    expect(approverText('周敏', '')).toBe('周敏')
    expect(approverText('系统管理员', '')).toBe('系统管理员')
  })
  it('只有账号没姓名 → 显账号; 两样都没有才空', () => {
    expect(approverText('', 'zhoumin')).toBe('zhoumin')
    expect(approverText('', '')).toBe('')
  })
})

describe('种子: 演示档一步都没有账号', () => {
  it('REIMBURSEMENTS 每条留痕的 acct 都空 (账号只由真实点击或后端回读带进来)', () => {
    for (const r of REIMBURSEMENTS) {
      for (const l of r.logs) expect(l.acct || '', `${r.id}/${l.what}`).toBe('')
    }
  })
})
