// 需求动作弹窗宿主状态 (列表/详情同域共用): 三弹窗的目标行 + 形态, 只持开关, 提交生命周期在弹窗内。
// 同域私有 hook (views/demand 内互引), 不上公共层 —— 第二域复用再抽件登记。
import { shallowRef, type ShallowRef } from 'vue'
import type { DemandActionModalKind } from '@/biz/demand'
import type { DemandDetail, DemandFormMode, DemandRow } from '@/data/demand'

interface DemandActHost {
  formOpen: ShallowRef<boolean>
  formMode: ShallowRef<DemandFormMode>
  formRow: ShallowRef<DemandDetail | DemandRow | null>
  actionOpen: ShallowRef<boolean>
  actionKind: ShallowRef<DemandActionModalKind>
  actionRow: ShallowRef<DemandRow | null>
  rateOpen: ShallowRef<boolean>
  rateRow: ShallowRef<DemandRow | null>
  openCreate: () => void
  openProxy: () => void
  openEdit: (row: DemandDetail | DemandRow) => void
  openAction: (kind: DemandActionModalKind, row: DemandRow) => void
  openRate: (row: DemandRow) => void
}

export function useDemandActHost(): DemandActHost {
  const formOpen = shallowRef(false)
  const formMode = shallowRef<DemandFormMode>('create')
  const formRow = shallowRef<DemandDetail | DemandRow | null>(null)
  const actionOpen = shallowRef(false)
  const actionKind = shallowRef<DemandActionModalKind>('finish')
  const actionRow = shallowRef<DemandRow | null>(null)
  const rateOpen = shallowRef(false)
  const rateRow = shallowRef<DemandRow | null>(null)

  function openCreate(): void {
    formMode.value = 'create'
    formRow.value = null
    formOpen.value = true
  }

  function openProxy(): void {
    formMode.value = 'proxy'
    formRow.value = null
    formOpen.value = true
  }

  function openEdit(row: DemandDetail | DemandRow): void {
    formMode.value = 'edit'
    formRow.value = row
    formOpen.value = true
  }

  function openAction(kind: DemandActionModalKind, row: DemandRow): void {
    actionKind.value = kind
    actionRow.value = row
    actionOpen.value = true
  }

  function openRate(row: DemandRow): void {
    rateRow.value = row
    rateOpen.value = true
  }

  return {
    formOpen, formMode, formRow, actionOpen, actionKind, actionRow, rateOpen, rateRow,
    openCreate, openProxy, openEdit, openAction, openRate,
  }
}