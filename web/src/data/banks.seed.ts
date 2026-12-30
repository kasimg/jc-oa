// 银行账户/流水/解析规则 mock 轨演示种子 (Q24 外置二批, 2026-10-14): 演示数据只住这里,
// banks.ts 只留类型/核销口径/双轨逻辑。纯字面量裸常量出稿 (只 import type)。
import type { BankAccount, BankFlow, ParseRule } from './banks'

/** 账户演示档(原 banks.ts 内联种子原样搬迁, 不改一字) */
export const BANK_ACCOUNTS_SEED: BankAccount[] = [  { id: 'BA-01', name: '嘉创工商银行', entity: '镇江嘉创', bank: '工商银行', rule: '镇江-工商银行（csv）', monthIn: 1860000, monthOut: 1240000, balance: 3820000 },
  { id: 'BA-02', name: '嘉创建设银行', entity: '镇江嘉创', bank: '建设银行', rule: '镇江-建设银行（xls）', monthIn: 620000, monthOut: 410000, balance: 1250000 },
  { id: 'BA-03', name: '嘉创江苏银行', entity: '镇江嘉创', bank: '江苏银行', rule: '镇江-江苏银行（xls）', monthIn: 220000, monthOut: 186000, balance: 680000 },
  { id: 'BA-04', name: '嘉创浦发银行', entity: '镇江嘉创', bank: '浦发银行', rule: '镇江-浦发银行（xls）', monthIn: 130000, monthOut: 96000, balance: 410000 },
  { id: 'BA-05', name: '嘉创招商银行', entity: '镇江嘉创', bank: '招商银行', rule: '镇江-招商银行（xlsx）', monthIn: 380000, monthOut: 271000, balance: 920000 },
  { id: 'BA-06', name: '毕节农商银行', entity: '毕节嘉创', bank: '农商银行', rule: '毕节-农商银行（xlsx）', monthIn: 150000, monthOut: 132000, balance: 260000 },
  { id: 'BA-07', name: '马鞍山中行', entity: '马鞍山', bank: '中国银行', rule: '马鞍山浪听-中国银行（xls）', monthIn: 180000, monthOut: 154000, balance: 340000 },
]

/** 流水演示档(原样搬迁, 不改一字) */
export const BANK_FLOWS_SEED: BankFlow[] = [  { id: 'BF-015', date: '2026-08-08', dir: '支出', summary: '电费', detailNode: 'E3-2-1', source: '附录4 关键词归类', state: '待核销', amount: 13400, payer: '国网江苏电力', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-014', date: '2026-08-05', dir: '支出', summary: '嘉创7月份工资', detailNode: 'E1-1', source: '附录4 关键词归类', state: '待核销', amount: 498600, payer: '嘉创7月份工资', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-013', date: '2026-07-22', dir: '支出', summary: '水费', detailNode: 'E3-2-2', source: '附录4 关键词归类', state: '待核销', amount: 2100, payer: '镇江水务', account: '嘉创建设银行', proj: '', writeOffTo: '' },
  { id: 'BF-012', date: '2026-07-20', dir: '支出', summary: '6月增值税申报', detailNode: 'E5-1', source: '附录4 关键词归类', state: '待核销', amount: 78400, payer: '国家税务总局镇江市税务局', account: '嘉创招商银行', proj: '', writeOffTo: '' },
  { id: 'BF-011', date: '2026-07-18', dir: '支出', summary: '跨行汇划手续费', corrected: true, detailNode: 'E4-1', source: '附录4 关键词归类', state: '待核销', amount: 320, payer: '工商银行', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-010', date: '2026-07-15', dir: '支出', summary: 'Q3 办公室房租', detailNode: 'E3-1', source: '自动匹配', state: '待核销', amount: 96000, payer: '镇江保利物业', account: '嘉创建设银行', proj: '', writeOffTo: '' },
  { id: 'BF-009', date: '2026-07-12', dir: '支出', summary: '成都云标7月标注款', detailNode: 'E2-1', source: '附录4 关键词归类', state: '待核销', amount: 231000, payer: '成都云标数据服务有限公司', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-008', date: '2026-07-08', dir: '支出', summary: '电费', detailNode: 'E3-2-1', source: '附录4 关键词归类', state: '待核销', amount: 12800, payer: '国网江苏电力', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-007', date: '2026-07-05', dir: '支出', summary: '嘉创6月份工资', detailNode: 'E1-1', source: '附录4 关键词归类', state: '待核销', amount: 486200, payer: '嘉创6月份工资', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-006', date: '2026-06-20', dir: '支出', summary: '5月增值税申报', detailNode: 'E5-1', source: '附录4 关键词归类', state: '待核销', amount: 64200, payer: '国家税务总局镇江市税务局', account: '嘉创招商银行', proj: '', writeOffTo: '' },
  { id: 'BF-005', date: '2026-06-14', dir: '支出', summary: '成都云标6月标注款', detailNode: 'E2-1', source: '附录4 关键词归类', state: '待核销', amount: 198000, payer: '成都云标数据服务有限公司', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-004', date: '2026-06-09', dir: '支出', summary: '电费', detailNode: 'E3-2-1', source: '附录4 关键词归类', state: '待核销', amount: 11900, payer: '国网江苏电力', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-003', date: '2026-06-05', dir: '支出', summary: '嘉创5月份工资', detailNode: 'E1-1', source: '附录4 关键词归类', state: '待核销', amount: 471300, payer: '嘉创5月份工资', account: '嘉创工商银行', proj: '', writeOffTo: '' },
  { id: 'BF-002', date: '2026-05-15', dir: '支出', summary: 'Q2 办公室房租', detailNode: 'E3-1', source: '自动匹配', state: '待核销', amount: 96000, payer: '镇江保利物业', account: '嘉创建设银行', proj: '', writeOffTo: '' },
  { id: 'BF-001', date: '2026-05-06', dir: '支出', summary: '嘉创4月份工资', detailNode: 'E1-1', source: '附录4 关键词归类', state: '待核销', amount: 462800, payer: '嘉创4月份工资', account: '嘉创工商银行', proj: '', writeOffTo: '' },
]

/** 解析规则演示档(原样搬迁, 不改一字) */
export const PARSE_RULES_SEED: ParseRule[] = [  { id: 'PR-01', name: '毕节-农商银行', format: 'xlsx', account: '毕节农商银行', headerRows: 5, enabled: true },
  { id: 'PR-02', name: '马鞍山浪听-中国银行', format: 'xls', account: '马鞍山中行', headerRows: 8, enabled: true },
  { id: 'PR-03', name: '镇江-工商银行', format: 'csv', account: '嘉创工商银行', headerRows: 4, enabled: true },
  { id: 'PR-04', name: '镇江-建设银行', format: 'xls', account: '嘉创建设银行', headerRows: 0, enabled: true },
  { id: 'PR-05', name: '镇江-江苏银行', format: 'xls', account: '嘉创江苏银行', headerRows: 6, enabled: true },
  { id: 'PR-06', name: '镇江-浦发银行', format: 'xls', account: '嘉创浦发银行', headerRows: 5, enabled: true },
  { id: 'PR-07', name: '镇江-招商银行', format: 'xlsx', account: '嘉创招商银行', headerRows: 6, enabled: true },
]
