// 客户结算审批快捷入口状态机 (自 SettleCustomerDetailDrawer 抽出, 控制抽屉行数; 域前缀件共置):
// 批内一致且有可做动作 → 摘要条唯一「审批结算申请」钮; 通过/驳回/财务驳回/撤回/修改重提,
// 成功后只回填执行侧三键并保留客户未保存输入; 失败原位显错不关层。
import { computed, shallowRef, type Ref } from 'vue'
import { getActivePinia } from 'pinia'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  applyPassLabels,
  applyRowActs,
  checkSettleAction,
  rejectModalTitle,
} from '@/biz/settle'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import type { SettleCustomerView } from '@/data/settleCustomer'
import { passApply, rejectApply, withdrawApply, type SettleApply } from '@/data/settles'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'

/** 结算记录审批快捷入口 (供客户结算明细抽屉与测试共用同一套判据) */
export function useSettleCustomerApproval(opts: {
  view: Ref<SettleCustomerView | null>
  onApproved: () => Promise<void>
}) {
  const { view, onApproved } = opts
  // 无 pinia 时 (旧抽屉测试裸挂载) 不取会话: 无审批动作则按钮不显 (生产恒有 pinia)
  const auth = getActivePinia() ? useAuthStore() : null
  const hasPoint = (pt: string): boolean => auth?.hasPoint(pt) ?? false
  const applyRows = computed<SettleApply[]>(() => view.value?.apply?.rows ?? [])
  const applyRow = computed<SettleApply | null>(() => applyRows.value[0] ?? null)
  const applyUniform = computed(() => !!applyRows.value[0]
    && applyRows.value.every((r) => r.state === applyRows.value[0]?.state))
  const approvalActs = computed(() => (applyRow.value && applyUniform.value
    ? applyRowActs(applyRow.value, hasPoint, auth?.account?.name ?? '', auth?.isAdminSession() ?? false)
    : []))
  const showApprovalBtn = computed(() => approvalActs.value.length > 0)
  const saving = shallowRef(false)
  const approvalOpen = shallowRef(false)
  const passId = shallowRef('')
  const passErr = shallowRef('')
  const passNote = shallowRef('')
  const rejectId = shallowRef('')
  const rejectNote = shallowRef('')
  const rejectMsg = shallowRef('')
  const withdrawAsk = shallowRef<SettleApply[] | null>(null)
  const initOpen = shallowRef(false)
  const initRow = shallowRef<SettleApply | null>(null)
  const passTarget = computed(() => applyRows.value.find((a) => a.id === passId.value) ?? null)
  const rejectTarget = computed(() => applyRows.value.find((a) => a.id === rejectId.value) ?? null)
  const { isDirty: rejectDirty } = useFormDirty(() => ({ rejectNote: rejectNote.value }), () => !!rejectTarget.value)

  function resetState(): void {
    approvalOpen.value = false
    saving.value = false
    passId.value = ''
    passErr.value = ''
    passNote.value = ''
    rejectId.value = ''
    rejectNote.value = ''
    rejectMsg.value = ''
    withdrawAsk.value = null
    initOpen.value = false
    initRow.value = null
  }

  function startPass(note = ''): void {
    if (saving.value || !applyRow.value) return
    passNote.value = note
    if (applyRow.value.state === APPLY_STATES.fin) {
      passId.value = applyRow.value.id
      passErr.value = ''
      return
    }
    void executePass(applyRow.value, note)
  }

  function startReject(note = ''): void {
    if (saving.value || !applyRow.value) return
    const clean = note.trim()
    if (applyRow.value.state === APPLY_STATES.done || !clean) {
      rejectId.value = applyRow.value.id
      rejectNote.value = clean
      rejectMsg.value = ''
      return
    }
    void executeReject(applyRow.value, clean)
  }

  function askWithdraw(): void {
    const raw = applyRow.value
    if (!saving.value && raw) withdrawAsk.value = [raw]
  }

  function openResubmit(): void {
    const raw = applyRow.value
    if (raw) {
      initRow.value = raw
      initOpen.value = true
    }
  }

  function closeInit(): void {
    initOpen.value = false
    initRow.value = null
  }

  async function closeApprovalAndRefresh(): Promise<void> {
    approvalOpen.value = false
    passId.value = ''
    rejectId.value = ''
    withdrawAsk.value = null
    await onApproved()
  }

  /** 审批写动作统一出口: 防重 + 成功关层刷新 + 失败原位回显 */
  async function actWrite(fn: () => Promise<void>, okMsg: string, onErr: (msg: string) => void): Promise<void> {
    if (saving.value) return
    saving.value = true
    try {
      await fn()
      toast(okMsg)
      saving.value = false
      await closeApprovalAndRefresh()
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e)
      onErr(msg)
      toast(msg, 'err')
    } finally {
      saving.value = false
    }
  }

  function executePass(raw: SettleApply, note: string): Promise<void> {
    const bad = checkSettleAction(raw, 'pass')
    if (bad) {
      passErr.value = bad
      toast(bad, 'err')
      return Promise.resolve()
    }
    passErr.value = ''
    // 待供应商确认: 管理员逐家代确认未确认行; 其它节点只对锚行调一次
    const targets = raw.state === APPLY_STATES.sup ? applyRows.value.filter((r) => !r.supplierConfirmed) : [raw]
    return actWrite(async () => {
      for (const r of targets) await passApply(r, '', note)
    }, '已通过', (m) => { passErr.value = m })
  }

  function confirmPass(): Promise<void> {
    const raw = passTarget.value
    if (!raw) return Promise.resolve()
    return executePass(raw, passNote.value)
  }

  function executeReject(raw: SettleApply, note: string): Promise<void> {
    const bad = checkSettleAction(raw, 'reject', { note })
    if (bad) {
      rejectMsg.value = bad
      toast(bad, 'err')
      return Promise.resolve()
    }
    return actWrite(() => rejectApply(raw, note), '已驳回，退回发起人', (m) => { rejectMsg.value = m })
  }

  function confirmReject(): Promise<void> {
    const raw = rejectTarget.value
    if (!raw) return Promise.resolve()
    return executeReject(raw, rejectNote.value.trim())
  }

  function confirmWithdraw(): Promise<void> {
    const raw = withdrawAsk.value?.[0]
    if (!raw) return Promise.resolve()
    const bad = checkSettleAction(raw, 'withdraw')
    if (bad) {
      toast(bad, 'err')
      return Promise.resolve()
    }
    return actWrite(() => withdrawApply(raw), '已撤回', () => {})
  }

  function onResubmitSaved(): void {
    closeInit()
    void closeApprovalAndRefresh()
  }

  return {
    applyRows, applyRow, applyUniform, approvalActs, showApprovalBtn,
    saving, approvalOpen, passId, passErr, rejectId, rejectNote, rejectMsg,
    withdrawAsk, initOpen, initRow, passTarget, rejectTarget, rejectDirty,
    startPass, startReject, askWithdraw, openResubmit, closeInit,
    confirmPass, confirmReject, confirmWithdraw, onResubmitSaved,
    applyPassLabels, rejectModalTitle, resetState,
  }
}
