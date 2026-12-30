// 结算单收款账户纯函数 (自 settleBill.ts 拆出, 控 800 行巨文件红线)

/** 供应商的默认收款账户（主账户优先）：发起弹窗的默认选中项 */
export function defaultAcct<T extends { bank: string, acct: string, def?: boolean }>(accounts: T[] | null | undefined): T | null {
  return (accounts ?? []).find((a) => a.def) ?? accounts?.[0] ?? null
}

/** 异名收款账户判据（单源）：开户名与供应商名称均非空且去首尾空白后不一致 */
export function isDiffAccountHolder(b: { supplierName?: string, sup?: string, holder?: string } | null | undefined): boolean {
  const supName = (b?.supplierName || b?.sup || '').trim()
  const holder = (b?.holder ?? '').trim()
  return !!supName && !!holder && holder !== supName
}

/** 异名收款账户警示文案（单源） */
export function diffHolderWarningText(b: { supplierName?: string, sup?: string, holder?: string } | null | undefined): string {
  const supName = (b?.supplierName || b?.sup || '').trim()
  const holder = (b?.holder ?? '').trim()
  return `开户名「${holder}」与供应商名称「${supName}」不一致，打款前请务必核对。`
}
