// 薪酬区路由/接口路径助手 — 保密区薪酬管理 (V333) 前端唯一判定点。
// 保密页路由固定 /payroll-confidential: 该页发出的 /payroll/* 请求按同构镜像改走
// /api/payroll-confidential/* (http 封装统一经 payrollScopedPath 改写, 数据层零散改 URL);
// 导出文件名按区加「保密区」前缀便于与普通薪酬落盘文件区分。
// 纯函数以 window.location.pathname 为源 (单标签页同一时刻只有一页在屏), node 单测无 window 回落 normal。

type PayrollZone = 'normal' | 'confidential'

/** 当前所在薪酬区 (仅路径前缀判定; 其余页面恒 normal) */
export function currentPayrollZone(): PayrollZone {
  if (typeof window !== 'undefined' && window.location.pathname.startsWith('/payroll-confidential')) {
    return 'confidential'
  }
  return 'normal'
}

/** 保密区页发出的 /payroll 相对接口路径 → 镜像前缀 /payroll-confidential; 其余原样 */
export function payrollScopedPath(path: string): string {
  if (currentPayrollZone() !== 'confidential') return path
  if (path === '/payroll') return '/payroll-confidential'
  if (path.startsWith('/payroll/')) return '/payroll-confidential' + path.slice('/payroll'.length)
  return path
}

/** 导出文件名按区加前缀 (保密区页落盘文件带「保密区」字样) */
export function payrollExportName(name: string): string {
  return currentPayrollZone() === 'confidential' ? `保密区${name}` : name
}