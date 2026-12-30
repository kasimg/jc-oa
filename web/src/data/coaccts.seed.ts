// 共管账户 mock 轨演示种子 (Q24 外置二批, 2026-10-14): 演示数据只住这里,
// coaccts.ts 只留类型/校验逻辑。纯字面量裸常量出稿 (只 import type)。
import type { CoAcct } from './coaccts'

/** 共管账户演示档(原内联种子原样搬迁, 不改一字) */
export const CO_ACCOUNTS_SEED: CoAcct[] = [  { id: 'CA1', payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0900 2231', kind: '普通账户', logs: [] },
  { id: 'CA2', payer: '镇江嘉创', bank: '建设银行', acctNo: '3200 1662 1052 0004', kind: '普通账户', logs: [] },
  { id: 'CA3', payer: '镇江嘉创', bank: '江苏银行', acctNo: '5231 0188 0001 2260', kind: '普通账户', logs: [] },
  { id: 'CA4', payer: '镇江嘉创', bank: '招商银行', acctNo: '5109 0210 4610 0301', kind: '普通账户', logs: [] },
  { id: 'CA5', payer: '镇江嘉创', bank: '浦发银行', acctNo: '9812 0078 0100 8866', kind: '普通账户', logs: [] },
  { id: 'CA6', payer: '毕节嘉创', bank: '农商银行', acctNo: '8100 2201 0031 7742', kind: '普通账户', logs: [] },
  { id: 'CA7', payer: '马鞍山', bank: '中国银行', acctNo: '4055 6820 1188 0021', kind: '普通账户', logs: [] },
  { id: 'CA8', payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0988 0001', kind: '还款账户', logs: [] },
  { id: 'CA9', payer: '镇江嘉创', bank: '江苏银行', acctNo: '5231 0188 0099 0001', kind: '还款账户', logs: [] },
]
