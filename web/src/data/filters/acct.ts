// 会计科目筛选下拉选项 — 筛选统一管理起点档 (杂项修复刀 2026-11-13; 形态约定见 filters/payroll.ts 头注)

/** 科目类别 (AcctSubjectSeed.cat 值域, 注释钉五类; 真轨后端行若有新类别只是暂筛不到, 不炸) */
export const subjectCatOpts: { v: string, t: string }[] = [
  { v: '资产', t: '资产' },
  { v: '负债', t: '负债' },
  { v: '权益', t: '权益' },
  { v: '成本', t: '成本' },
  { v: '损益', t: '损益' },
]
