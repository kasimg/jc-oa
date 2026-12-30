// 2026-11-07 假入口清账: 7 枚「导出（mock）」改真导出后的列口径钉 ——
// ① 列集合 = 页面表格看得见的列 (勾选框 / 操作 / 查看钮不出), 表头逐字照页面列头;
// ② 字段权限: 服务端 HIDE 整键不发 → 本角色看不到这列 → 整列不进文件 (表头也不留);
// ③ 打码列: 文件里是行上那份 (服务端已降级的) 显示值, 不回主档另查原名。
import { describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { csvTable, type CsvCol } from '@/utils/csv'
import { SETTLE_APPLIES, SETTLE_BILLS, apScheduleRows, payTodoRows } from '@/data/settles'
import type { PayTodoRow, SettleApply, SettleBill } from '@/data/settles'
import { apScheduleCsv, billRest, payTodoCsv, settleBillCsv, settleBillDetailCsv } from '@/data/settleExport'
import { flowRecCsv, type FlowInstLog } from '@/data/flows'
import { SUPPLIERS } from '@/data/suppliers'

vi.stubGlobal('localStorage', {
  getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
  setItem: () => undefined,
  removeItem: () => undefined,
})

/** CSV 行 (行间 CRLF; 格内换行是单 LF 且被引号包住, 不会被这里拆开) */
const lines = (csv: string): string[] => csv.split('\r\n')
const head = (csv: string): string => lines(csv)[0] ?? ''

function mkBill(p: Partial<SettleBill>): SettleBill {
  return {
    id: 'SB-EXP-001', sup: 'S-EXP', supplierName: '导出测供应商', payer: '镇江嘉创', month: '2026-07', payMonth: '2026-08',
    amount: 1000, bonus: 0, mid: 400, end: 600, bank: '工行镇江支行', acct: '6222****0001',
    applies: [], released: [], genAt: '2026-08-01', genBy: '张云', batchNote: '',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-07'],
    supplement: false, ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [], logs: [],
    state: '待付款',
    ...p,
  } as SettleBill
}

function mkApply(p: Partial<SettleApply>): SettleApply {
  return {
    id: 'SA-EXP-001', at: '2026-07-31 18:20', pm: '沈枭雄', sup: 'S-EXP', supplierName: '导出测供应商', proj: 'PRJ-EXP',
    month: '2026-07', payMonth: '2026-08', payer: '镇江嘉创', way: '月末全付', state: '已结算',
    ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 1000, price: 1, amount: 1000, bonus: 0, note: '' }],
    ...p,
  } as SettleApply
}

/** 模拟服务端 HIDE: 整键不发 (不是 null, 是没有这个键) */
function hide<T extends object>(row: T, ...keys: string[]): T {
  const out = { ...row } as Record<string, unknown>
  for (const k of keys) delete out[k]
  return out as T
}

/** 临时挂几行进结算单台账跑真派生 (payTodoRows/apScheduleRows 读全局), 跑完原样摘掉 */
function withBills<R>(bills: SettleBill[], fn: () => R): R {
  SETTLE_BILLS.push(...bills)
  try {
    return fn()
  } finally {
    for (const b of bills) SETTLE_BILLS.splice(SETTLE_BILLS.indexOf(b), 1)
  }
}

describe('csvTable 表格导出单源 (utils/csv)', () => {
  type Row = { name: string, amount?: number }
  const COLS: CsvCol<Row>[] = [
    { head: '名称', cell: (r) => r.name },
    { head: '金额', cell: (r) => r.amount ?? '', acl: (r) => r.amount },
  ]

  it('受控列: 行集全缺 (整键不发 / 算出 NaN) → 整列不进文件, 表头也不留', () => {
    expect(csvTable(COLS, [{ name: 'a' }, { name: 'b' }])).toBe('名称\r\na\r\nb')
    expect(csvTable(COLS, [{ name: 'a', amount: Number.NaN }])).toBe('名称\r\na')
  })
  it('受控列: 有一行看得到就整列保留, 缺的那格出空; 空行集只出表头 (没有数据可漏)', () => {
    expect(csvTable(COLS, [{ name: 'a', amount: 0 }, { name: 'b' }])).toBe('名称,金额\r\na,0\r\nb,')
    expect(csvTable(COLS, [])).toBe('名称,金额')
  })
  it('非受控列行集全空也照出 (页面上这列就是空的, 不是被藏)', () => {
    expect(csvTable([{ head: '备注', cell: () => '' }], [{ name: 'a' }])).toBe('备注\r\n')
  })
})

describe('/ap 付款待办「导出所选」(payTodoCsv)', () => {
  const HEAD = '业务类型,单号,收款方,摘要,金额（元）,状态,拆批（月中 / 月末）,材料'

  it('列集合 = 页面八列 (勾选框 / 操作列不出), 结算行拆批与材料照页面拼', () => {
    const rows = withBills([mkBill({ stampFiles: [{ id: 'f1', name: '盖章.pdf', size: 1, type: 'stamp', at: '2026-08-02 09:00', by: '供应商' }] })],
      () => payTodoRows().filter((r) => r.id === 'SB-EXP-001'))
    const csv = payTodoCsv(rows)
    expect(head(csv)).toBe(HEAD)
    expect(lines(csv)[1]).toBe('结算付款,SB-EXP-001,导出测供应商,2026-07,"1,000.00",待付款,400.00 / 600.00,盖章 1 发票 0')
  })
  it('金额被字段权限隐藏 (结算单 amount 整键不发) → 金额列整列不进文件', () => {
    const rows = withBills([hide(mkBill({}), 'amount')], () => payTodoRows().filter((r) => r.id === 'SB-EXP-001'))
    expect(head(payTodoCsv(rows))).toBe('业务类型,单号,收款方,摘要,状态,拆批（月中 / 月末）,材料')
  })
  it('打码列: 收款方取行内已降级的 supplierName, 不回供应商主档拿原名', () => {
    const real = SUPPLIERS[0]
    expect(real).toBeTruthy()
    const rows = withBills([mkBill({ sup: real?.id ?? '', supplierName: '供应商甲***' })],
      () => payTodoRows().filter((r) => r.id === 'SB-EXP-001'))
    const csv = payTodoCsv(rows)
    expect(csv).toContain('供应商甲***')
    expect(csv).not.toContain(real?.name ?? '(主档为空)')
  })
  it('报销行没有拆批与材料 → 两格出「—」(页面同款), 金额列不因结算单隐藏而丢', () => {
    const reim: PayTodoRow = {
      kind: '报销付款', id: 'BXMU-EXP', payee: '李四', summary: '差旅', payNote: '', amount: 88, state: '待付款',
      canMark: true, mid: 0, end: 0, stampCount: 0, invCount: 0, supplement: false,
    }
    expect(lines(payTodoCsv([reim]))[1]).toBe('报销付款,BXMU-EXP,李四,差旅,88.00,待付款,—,—')
  })
})

describe('/ap 打款汇总表 · 应付排期表 (apScheduleCsv, 页头与表内两枚同一份)', () => {
  const HEAD = '结算单号,需付款名称,供应商付款信息,项目名称,应付款金额,月中,月末,付款主体,付款方式,状态'

  it('列集合 = 页面十列; 补结算标带在单号后, 付款信息三行照页面换行', () => {
    const rows = withBills([mkBill({ supplement: true })], () => apScheduleRows().filter((r) => r.id === 'SB-EXP-001'))
    const csv = apScheduleCsv(rows)
    expect(head(csv)).toBe(HEAD)
    expect(csv).toContain('SB-EXP-001（补结算）')
    expect(csv).toContain('"导出测供应商\n6222****0001\n工行镇江支行"')
  })
  it('月中 / 月末被隐藏 → 两列整列剔除, 其余列不动', () => {
    const rows = withBills([hide(mkBill({}), 'mid', 'end')], () => apScheduleRows().filter((r) => r.id === 'SB-EXP-001'))
    expect(head(apScheduleCsv(rows))).toBe('结算单号,需付款名称,供应商付款信息,项目名称,应付款金额,付款主体,付款方式,状态')
  })
  it('打码列: 需付款名称取行内已降级值', () => {
    const rows = withBills([mkBill({ supplierName: '供应商乙***' })], () => apScheduleRows().filter((r) => r.id === 'SB-EXP-001'))
    expect(lines(apScheduleCsv(rows))[1]?.startsWith('SB-EXP-001,供应商乙***,')).toBe(true)
  })
})

describe('/settle 结算单「导出所选」(settleBillCsv)', () => {
  const HEAD = '结算单号,供应商,打款公司,付款月份,关联申请,金额（元）,拆批（月中 / 月末）,材料,付款备注,当前节点 / 后续'

  it('列集合 = 页面十列 (勾选框 / 行尾按钮列不出); 格内小字行 (周期 / 后续) 照页面换行带出', () => {
    const b = mkBill({ state: '待财务审批', periods: ['2026-07', '2026-06'], applies: ['SA-1', 'SA-2'] })
    const csv = settleBillCsv([b])
    expect(head(csv)).toBe(HEAD)
    expect(csv).toContain('"2026-08\n周期 2026-07、2026-06"')
    expect(csv).toContain('2 张')
    expect(csv).toContain('"盖章件 缺\n发票 缺"')
    expect(csv).toContain(`"待财务审批\n后续：${billRest(b)}"`)
  })
  it('金额与拆批被隐藏 → 两列整列剔除', () => {
    expect(head(settleBillCsv([hide(mkBill({}), 'amount', 'mid', 'end')]))).toBe('结算单号,供应商,打款公司,付款月份,关联申请,材料,付款备注,当前节点 / 后续')
  })
  it('打码列: 供应商列 = 行内 supplierName (已降级), 隐藏时回落供应商编号 (页面同款)', () => {
    expect(lines(settleBillCsv([mkBill({ supplierName: '供应商丙***' })]))[1]?.split(',')[1]).toBe('供应商丙***')
    expect(lines(settleBillCsv([hide(mkBill({}), 'supplierName')]))[1]?.split(',')[1]).toBe('S-EXP')
  })
})

describe('审批中心 · 审批记录「导出」(flowRecCsv)', () => {
  const rec = (p: Partial<FlowInstLog>): FlowInstLog => ({
    at: '2026-10-01 09:00', flow: '请假', doc: 'FA-1 · 张三', node: '部门负责人', act: '通过', by: '李四', acct: 'lisi', note: '同意', ...p,
  })

  it('列集合 = 页面七列 (「查看」跳转钮不出); 操作人「姓名（账号）」, 引擎跳过那格不挂账号', () => {
    const csv = flowRecCsv([rec({}), rec({ act: '跳过', by: '系统', acct: '' })])
    expect(head(csv)).toBe('时间,流程,单据,节点,操作,操作人,意见')
    expect(lines(csv)[1]).toBe('2026-10-01 09:00,请假,FA-1 · 张三,部门负责人,通过,李四（lisi）,同意')
    expect(lines(csv)[2]).toBe('2026-10-01 09:00,请假,FA-1 · 张三,部门负责人,跳过,系统,同意')
  })
})

describe('结算单页头导出 · 明细 CSV 回落 (settleBillDetailCsv, 与真轨 xlsx 明细 sheet 同列)', () => {
  const DETAIL_HEAD = '结算单号,供应商,打款公司,付款月份,结算周期,状态,应付金额（元）,已付（元）,待付（元）,申请单号,项目,申请周期,付款方式,申请状态,结算金额（元）,发起人'

  it('十六列逐字; 一申请一行, 同单多申请多行、续行单信息留空 (合并格语义); 已付/待付总额吃登记派生', () => {
    const a1 = mkApply({})
    const a2 = mkApply({ id: 'SA-EXP-002' })
    SETTLE_APPLIES.push(a1, a2)
    try {
      const b = mkBill({ applies: ['SA-EXP-001', 'SA-EXP-002'], paidAmount: 150, state: '支付中' })
      const csv = settleBillDetailCsv([b])
      expect(head(csv)).toBe(DETAIL_HEAD)
      expect(lines(csv)).toHaveLength(3) // 表头 + 两申请行
      expect(lines(csv)[1]).toBe('SB-EXP-001,导出测供应商,镇江嘉创,2026-08,2026-07,支付中,"1,000.00",150.00,850.00,SA-EXP-001,PRJ-EXP,2026-07,月末全付,已结算,"1,000.00",沈枭雄')
      expect(lines(csv)[2]?.startsWith(',,,,,,,,,SA-EXP-002')).toBe(true) // 续行单信息留空 (xlsx 合并格语义)
    } finally {
      SETTLE_APPLIES.splice(SETTLE_APPLIES.indexOf(a1), 1)
      SETTLE_APPLIES.splice(SETTLE_APPLIES.indexOf(a2), 1)
    }
  })

  it('无申请单出一行空申请格 (单不丢); 字段权限 HIDE: amount/paidAmount 整键不发 → 金额列整列剔除', () => {
    const empty = settleBillDetailCsv([mkBill({ applies: [] })])
    expect(lines(empty)).toHaveLength(2)
    expect(lines(empty)[1]).toContain('SB-EXP-001')
    expect(lines(empty)[1]?.endsWith(',,,,,,')).toBe(true) // 申请七列空
    const b = hide(mkBill({ paidAmount: 0 }), 'amount', 'paidAmount')
    const csv = settleBillDetailCsv([b])
    expect(head(csv)).not.toContain('应付金额')
    expect(head(csv)).not.toContain('已付（元）')
    expect(head(csv)).not.toContain('待付（元）')
    expect(head(csv)).not.toContain('结算金额')
    expect(head(csv)).toContain('结算单号')
    expect(head(csv)).toContain('申请单号')
  })
})
