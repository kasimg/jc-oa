// fixture bad: App 业务域裸 .toFixed 与 Math.round(... * 100) / 100 —— 应被拦截。
export function leak(n: number): string {
  return n.toFixed(2)
}

export function roundMoney(v: number): number {
  return Math.round(v * 100) / 100
}
