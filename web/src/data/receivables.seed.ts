// 应收款 mock 轨演示种子 (Q24 外置二批, 2026-10-14): 演示数据只住这里, receivables.ts 只留类型/双轨逻辑。
// 纯字面量裸常量出稿 (只 import type, 无运行时模块环)。
import type { Receivable } from './receivables'

/** 应收款演示档(原内联种子原样搬迁, 不改一字) */
export const RECEIVABLES_SEED: Receivable[] = [  // —— 原站真实快照(4 笔, 挂本仓客户/项目档案) ——
  {
    id: 'AR-2607-01', customer: 'C101', customerShort: '快手', proj: 'PRJ-D101', amount: 412000, state: '已回款', due: '2026-08-08', gotAt: '2026-08-05', invoice: '25********01', dunning: 0, remark: 'C 刷新后重写-1788359794680', contractId: 'CTdemo0102', termKey: 'T1',
    logs: [
      { at: '2026-07-08 10:12:00', who: '管理员', what: '开票并生成待收款' },
      { at: '2026-08-05 14:20:00', who: '沈枭雄', what: '确认收款到账' },
    ], dunLogs: [], settleFiles: [],
  },
  {
    id: 'AR-2607-02', customer: 'C102', customerShort: '达佳互联', proj: 'PRJ-D102', amount: 236000, state: '已录入', due: '2026-08-12', gotAt: '', invoice: '25********02', dunning: 2, contractId: 'CTdemo0105', termKey: 'T1',
    logs: [
      { at: '2026-07-12 09:30:00', who: '管理员', what: '开票并生成待收款' },
      { at: '2026-07-25 10:00:00', who: '白慧娟', what: '谈定账期, 补约定回款日 2026-08-12' },
    ],
    dunLogs: [
      { at: '2026-08-20 11:05:00', who: '白慧娟', way: '电话', note: '财务走款中, 答应 8 月底付' },
      { at: '2026-09-05 15:40:00', who: '白慧娟', way: '邮件', note: '催款函已发, 等采购部回签' },
    ], settleFiles: [],
  },
  {
    id: 'AR-2607-03', customer: 'C103', customerShort: '哔哩哔哩', proj: 'PRJ-D103', amount: 186000, state: '已录入', due: '2026-07-25', gotAt: '', invoice: '25********04', dunning: 3,
    logs: [{ at: '2026-07-22 16:00:00', who: '管理员', what: '开票并生成待收款' }],
    dunLogs: [
      { at: '2026-08-01 10:20:00', who: '赵一凡', way: '电话', note: '说验收单在走流程' },
      { at: '2026-08-15 14:10:00', who: '赵一凡', way: '企业微信', note: '承诺 8 月内安排' },
      { at: '2026-09-02 09:50:00', who: '赵一凡', way: '上门', note: '当面确认 9 月中旬付款' },
    ], settleFiles: [],
  },
  {
    id: 'AR-2608-01', customer: 'C104', customerShort: '小马智行', proj: 'PRJ-D104', amount: 540000, state: '整理中', due: '2026-08-30', gotAt: '', invoice: '25********05', dunning: 0,
    logs: [{ at: '2026-06-30 11:00:00', who: '管理员', what: '开票并生成待收款' }],
    dunLogs: [], settleFiles: [],
  },
  // —— 原站测试垃圾档(无约定回款日, 复刻「不算超期但收不回」警示) ——
  {
    id: 'AR-2608-0260802', customer: '1', customerShort: '声谷传媒', proj: 'PMU446KKY', amount: 100, state: '已录入', due: '', gotAt: '', invoice: '', dunning: 0,
    logs: [{ at: '2026-08-02 10:00:00', who: '管理员', what: 'AR 手动录入' }], dunLogs: [], settleFiles: [],
  },
  {
    id: 'AR-2608-026080260803', customer: '1', customerShort: '声谷传媒', proj: 'PMU446KKY', amount: 100, state: '已录入', due: '', gotAt: '', invoice: '', dunning: 0,
    logs: [{ at: '2026-08-03 10:00:00', who: '管理员', what: 'AR 手动录入' }], dunLogs: [], settleFiles: [],
  },
  // —— [演示] 补种 ——
  {
    id: 'AR-2608-11', customer: 'C101', customerShort: '快手', proj: 'PRJ-D101', amount: 150000, state: '已回款', due: '2026-08-25', gotAt: '2026-08-28', invoice: '', dunning: 0,
    logs: [
      { at: '2026-07-20 10:00:00', who: '管理员', what: 'AR 手动录入' },
      { at: '2026-08-28 16:00:00', who: '沈枭雄', what: '确认收款到账' },
    ], dunLogs: [], settleFiles: [],
  },
  // —— [演示] 哔哩哔哩合同的回款佐证 (F130): 条款收满必须有 AR 顶着, 不然 per-term 口径下全冒「逾期未收」——
  // 两笔都无票: 「收了钱没开票」与「开了票没收钱」(AR-2607-02) 是演示上的互补两面
  {
    id: 'AR-2608-12', customer: 'C103', customerShort: '哔哩哔哩', proj: 'PRJ-D103', amount: 90000, state: '已回款', due: '2025-09-10', gotAt: '2025-09-12', invoice: '', dunning: 0, contractId: 'CTdemo0103', termKey: 'T1',
    logs: [
      { at: '2025-09-01 10:00:00', who: '赵一凡', what: 'AR 手动录入' },
      { at: '2025-09-12 11:00:00', who: '赵一凡', what: '确认收款到账' },
    ], dunLogs: [], settleFiles: [],
  },
  {
    id: 'AR-2608-13', customer: 'C103', customerShort: '哔哩哔哩', proj: 'PRJ-D103', amount: 210000, state: '已回款', due: '2026-08-31', gotAt: '2026-08-30', invoice: '', dunning: 0, contractId: 'CTdemo0103', termKey: 'T2',
    logs: [
      { at: '2026-08-15 10:00:00', who: '赵一凡', what: 'AR 手动录入' },
      { at: '2026-08-30 15:30:00', who: '赵一凡', what: '确认收款到账' },
    ], dunLogs: [], settleFiles: [],
  },
  {
    id: 'AR-2609-01', customer: 'C101', customerShort: '快手', proj: 'PRJ-D101', amount: 286000, state: '已录入', due: '2026-10-20', gotAt: '', invoice: '', dunning: 1,
    logs: [{ at: '2026-09-01 09:00:00', who: '管理员', what: '开票并生成待收款' }],
    dunLogs: [{ at: '2026-09-15 10:30:00', who: '沈枭雄', way: '电话', note: '客户确认按 10-20 账期走款' }], settleFiles: [],
  },
  {
    id: 'AR-2609-02', customer: 'C102', customerShort: '达佳互联', proj: 'PRJ-D102', amount: 78000, state: '整理中', due: '2026-11-10', gotAt: '', invoice: '', dunning: 0,
    logs: [{ at: '2026-09-02 14:00:00', who: '白慧娟', what: '商务整理结算口径' }], dunLogs: [], settleFiles: [],
  },
  {
    id: 'AR-2609-03', customer: 'C103', customerShort: '哔哩哔哩', proj: 'PRJ-D103', amount: 182000, state: '已录入', due: '2026-10-05', gotAt: '', invoice: '', dunning: 0,
    logs: [{ at: '2026-09-03 10:00:00', who: '管理员', what: '开票并生成待收款' }], dunLogs: [], settleFiles: [],
  },
  {
    id: 'AR-2609-04', customer: 'C104', customerShort: '小马智行', proj: 'PRJ-D104', amount: 312000, state: '已录入', due: '2026-11-15', gotAt: '', invoice: '', dunning: 0,
    logs: [{ at: '2026-09-04 11:00:00', who: '管理员', what: 'AR 手动录入' }], dunLogs: [], settleFiles: [],
  },
  {
    id: 'AR-2607-08', customer: 'C105', customerShort: '中启金融', proj: 'PRJ-D105', amount: 66000, state: '已回款', due: '2026-07-30', gotAt: '2026-07-30', invoice: '', dunning: 0,
    logs: [
      { at: '2026-06-28 10:00:00', who: '管理员', what: '开票并生成待收款' },
      { at: '2026-07-30 15:00:00', who: '白慧娟', what: '确认收款到账' },
    ], dunLogs: [], settleFiles: [],
  },
]
