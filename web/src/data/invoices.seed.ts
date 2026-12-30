// 发票/客户开票映射 mock 轨演示种子 (Q24 外置二批, 2026-10-14): 演示数据只住这里,
// invoices.ts 只留类型/双轨逻辑。纯字面量裸常量出稿 (只 import type)。
import type { CustMapRow, Invoice } from './invoices'

/** 销项发票演示档(原内联种子原样搬迁, 不改一字) */
export const INVOICES_SEED: Invoice[] = [  // —— 销项: 原站快照 (docs/api-samples/ar-bootstrap.json, C001→C101 快手 / C002→C102 达佳 / C003→C103 B站 / C004→C104 小马智行) ——
  { no: '25********01', dir: '销项', pay: '已收款', tax: '6%', date: '2026-07-08', proj: 'PRJ-D101', type: '专票', amount: 412000, deduct: '全额抵扣', customer: 'C101', customerShort: '快手' },
  { no: '25********02', dir: '销项', pay: '未收款', tax: '6%', date: '2026-07-12', proj: 'PRJ-D102', type: '专票', amount: 268000, deduct: '全额抵扣', customer: 'C102', customerShort: '达佳互联' },
  { no: '25********03', dir: '销项', pay: '红冲', tax: '6%', date: '2026-07-20', proj: 'PRJ-D102', type: '专票', amount: -32000, deduct: '全额抵扣', customer: 'C102', customerShort: '达佳互联' },
  { no: '25********04', dir: '销项', pay: '未收款', tax: '6%', date: '2026-07-22', proj: 'PRJ-D103', type: '普票', amount: 186000, deduct: '不抵扣', customer: 'C103', customerShort: '哔哩哔哩' },
  { no: '25********05', dir: '销项', pay: '已收款', tax: '6%', date: '2026-06-30', proj: 'PRJ-D104', type: '专票', amount: 540000, deduct: '全额抵扣', customer: 'C104', customerShort: '小马智行' },
  { no: '25********06', dir: '销项', pay: '已收款', tax: '6%', date: '2026-06-28', proj: 'PRJ-D101', type: '专票', amount: 310000, deduct: '全额抵扣', customer: 'C101', customerShort: '快手' },
  { no: '25********07', dir: '销项', pay: '已收款', tax: '6%', date: '2026-06-15', proj: 'PRJ-D102', type: '专票', amount: 240000, deduct: '全额抵扣', customer: 'C102', customerShort: '达佳互联' },
  { no: '25********08', dir: '销项', pay: '已收款', tax: '6%', date: '2026-05-30', proj: 'PRJ-D101', type: '专票', amount: 260000, deduct: '全额抵扣', customer: 'C101', customerShort: '快手' },
  { no: '25********09', dir: '销项', pay: '已收款', tax: '6%', date: '2026-05-20', proj: 'PRJ-D103', type: '普票', amount: 120000, deduct: '不抵扣', customer: 'C103', customerShort: '哔哩哔哩' },
  { no: '25********10', dir: '销项', pay: '已收款', tax: '6%', date: '2026-04-25', proj: 'PRJ-D102', type: '专票', amount: 180000, deduct: '全额抵扣', customer: 'C102', customerShort: '达佳互联' },
  { no: '25********11', dir: '销项', pay: '已收款', tax: '6%', date: '2026-03-18', proj: 'PRJ-D101', type: '专票', amount: 180000, deduct: '全额抵扣', customer: 'C101', customerShort: '快手' },
  // —— 幽灵票: 原站开票汇总表独有(明细无此票), 补入后汇总现算与原站矩阵逐格一致 ——
  { no: '25********12', dir: '销项', pay: '已收款', tax: '6%', date: '2026-01-18', proj: 'PRJ-D102', type: '专票', amount: 120000, deduct: '全额抵扣', customer: 'C102', customerShort: '达佳互联' },
  { no: '25********13', dir: '销项', pay: '已收款', tax: '6%', date: '2026-02-14', proj: 'PRJ-D102', type: '专票', amount: 140000, deduct: '全额抵扣', customer: 'C102', customerShort: '达佳互联' },
  { no: '25********14', dir: '销项', pay: '已收款', tax: '6%', date: '2026-04-12', proj: 'PRJ-D101', type: '专票', amount: 220000, deduct: '全额抵扣', customer: 'C101', customerShort: '快手' },
  { no: '25********15', dir: '销项', pay: '已收款', tax: '6%', date: '2026-04-08', proj: 'PRJ-D103', type: '专票', amount: 90000, deduct: '全额抵扣', customer: 'C103', customerShort: '哔哩哔哩' },
  { no: '25********16', dir: '销项', pay: '已收款', tax: '6%', date: '2026-05-11', proj: 'PRJ-D102', type: '专票', amount: 210000, deduct: '全额抵扣', customer: 'C102', customerShort: '达佳互联' },
  { no: '25********17', dir: '销项', pay: '已收款', tax: '6%', date: '2026-06-09', proj: 'PRJ-D103', type: '专票', amount: 150000, deduct: '全额抵扣', customer: 'C103', customerShort: '哔哩哔哩' },
  // —— 进项 (AP 侧, 自 settles.ts INPUT_INVOICES 迁入; customer 字段存供应商 id) ——
  { no: 'JX*******21', dir: '进项', pay: '已收款', tax: '6%', date: '2026-07-16', proj: 'PRJ-D101', type: '专票', amount: 231000, deduct: '全额抵扣', customer: 'S001', customerShort: '' },
  { no: 'JX*******22', dir: '进项', pay: '已收款', tax: '6%', date: '2026-07-18', proj: 'PRJ-D102', type: '专票', amount: 88000, deduct: '待认证', customer: 'S002', customerShort: '' },
]

/** 客户开票映射演示档(原样搬迁, 不改一字) */
export const CUST_MAP_SEED: CustMapRow[] = [  { pdf: '北京快手科技有限公司', cust: 'C101', customerShort: '快手' },
  { pdf: '北京达佳互联信息技术有限公司', cust: 'C102', customerShort: '达佳互联' },
  { pdf: '上海哔哩哔哩科技有限公司', cust: 'C103', customerShort: '哔哩哔哩' },
  { pdf: '小马智行（北京）科技有限公司', cust: 'C104', customerShort: '小马智行' },
]
