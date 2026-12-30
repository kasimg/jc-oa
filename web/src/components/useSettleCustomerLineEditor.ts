// 客户结算明细行编辑态 (ticket 08 自 SettleCustomerDetailDrawer 抽出, 守单文件行数上限;
// ticket 09: 行身份区分同计价项多条明细; 草稿按 rowKey 独立保存; 仅主动编辑/添加/已存行提交;
// 「同项加一行」复制计价条件新建无 id 行; 「添加计价项」按候选 (含显式停用的历史项) 新建行)。
import { shallowRef } from 'vue'
import {
  addSplitLineOf,
  customerCellDraftOf,
  customerLineAmount,
  customerLineFinal,
  type CustomerCellDraft,
} from '@/biz/settleCustomer'
import type { SettleCustomerLine, SettleCustomerPricingOption } from '@/data/settleCustomer'

export function useSettleCustomerLineEditor() {
  const lines = shallowRef<SettleCustomerLine[]>([])
  const drafts = shallowRef<Record<string, CustomerCellDraft>>({})
  const activeKeys = new Set<string>()
  let seq = 0

  function stampRowKey(l: SettleCustomerLine, index: number): string {
    if (l.rowKey) return l.rowKey
    return l.id ? `id:${l.id}` : `new:${index}:${seq++}`
  }

  /** 装载一组行 (原保存行带 id 视为已主动录入; 未选模板行不提交) */
  function setLines(next: SettleCustomerLine[]): void {
    lines.value = next.map((l, i) => ({ ...l, rowKey: stampRowKey(l, i) }))
    drafts.value = Object.fromEntries(lines.value.map((l) => [l.rowKey!, customerCellDraftOf(l)]))
    activeKeys.clear()
    for (const l of lines.value) if (l.id) activeKeys.add(l.rowKey!)
  }

  function updateLine(key: string, patch: Partial<SettleCustomerLine>): void {
    activeKeys.add(key)
    const moneyChanged = 'qty' in patch || 'ar' in patch || 'coef' in patch || 'bonus' in patch
    lines.value = lines.value.map((l) => {
      if (l.rowKey !== key) return l
      const next = { ...l, ...patch }
      next.amount = customerLineAmount(next.qty, next.ar)
      next.finalAmount = customerLineFinal(moneyChanged ? { ...next, finalAmount: undefined } : next)
      return next
    })
  }

  function setDraft(row: SettleCustomerLine, patch: Partial<CustomerCellDraft>): void {
    const key = row.rowKey ?? ''
    const cur = drafts.value[key] ?? customerCellDraftOf(row)
    drafts.value = { ...drafts.value, [key]: { ...cur, ...patch } }
  }

  function numericInput(
    row: SettleCustomerLine,
    field: keyof CustomerCellDraft,
    raw: string,
    empty: string | number,
  ): void {
    setDraft(row, { [field]: raw })
    const t = raw.trim()
    updateLine(row.rowKey!, { [field]: t === '' ? empty : Number(t) })
  }

  function onArInput(row: SettleCustomerLine, e: Event): void {
    numericInput(row, 'ar', (e.target as HTMLInputElement).value, '')
  }

  function onQtyInput(row: SettleCustomerLine, e: Event): void {
    numericInput(row, 'qty', (e.target as HTMLInputElement).value, 0)
  }

  function onCoefInput(row: SettleCustomerLine, e: Event): void {
    numericInput(row, 'coef', (e.target as HTMLInputElement).value, '')
  }

  function onBonusInput(row: SettleCustomerLine, e: Event): void {
    numericInput(row, 'bonus', (e.target as HTMLInputElement).value, '')
  }

  function onRemarkInput(row: SettleCustomerLine, e: Event): void {
    const raw = (e.target as HTMLInputElement).value
    setDraft(row, { remark: raw })
    updateLine(row.rowKey!, { remark: raw })
  }

  /** 已有计价项增加一行: 原行不变, 新行独立填写数量/单价/系数/奖惩/备注; 不修改项目计价配置 */
  function addSplitLine(row: SettleCustomerLine): void {
    const rowKey = `split:${seq++}`
    const added = addSplitLineOf(row, rowKey)
    const idx = lines.value.findIndex((l) => l.rowKey === row.rowKey)
    const at = idx < 0 ? lines.value.length : idx + 1
    lines.value = [...lines.value.slice(0, at), added, ...lines.value.slice(at)]
    drafts.value = { ...drafts.value, [rowKey]: customerCellDraftOf(added) }
    activeKeys.add(rowKey)
  }

  /** 添加计价项 (项目当前配置候选, 可含显式查看的停用历史项): 新行取当时计价条件与预填价, 不修改配置 */
  function addPricingLine(option: SettleCustomerPricingOption): void {
    const rowKey = `add:${seq++}`
    const added: SettleCustomerLine = {
      rowKey,
      customerPricingId: option.customerPricingId || undefined,
      pricingKey: option.pricingKey,
      customerStageId: option.customerStageId,
      customerStageName: option.customerStageName,
      stage: option.stage,
      type: option.type,
      unit: option.unit,
      queue: option.queue,
      pricingRemark: option.pricingRemark,
      ar: option.ar,
      qty: 0,
      amount: 0,
      coef: 100,
      bonus: 0,
      finalAmount: 0,
      remark: '',
      details: [],
      diff: null,
    }
    lines.value = [...lines.value, added]
    drafts.value = { ...drafts.value, [rowKey]: customerCellDraftOf(added) }
    activeKeys.add(rowKey)
  }

  /** 提交行 = 已存行 + 本次主动编辑/添加的行; 未选模板行不保存 */
  function activeLines(): SettleCustomerLine[] {
    return lines.value.filter((l) => l.rowKey != null && activeKeys.has(l.rowKey))
  }

  return {
    lines, drafts, setLines, onArInput, onQtyInput, onCoefInput, onBonusInput, onRemarkInput,
    addSplitLine, addPricingLine, activeLines,
  }
}
