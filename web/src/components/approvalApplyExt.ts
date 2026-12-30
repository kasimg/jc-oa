// ApprovalApplyModal 表单初值、重提预填与 ext JSON 序列化纯逻辑 (拆出以满足 800 行硬红线)
import {
  ASSET_ISSUE_FORM_TYPE, ASSET_LOAN_FORM_TYPE,
  ASSET_RETURN_FORM_TYPE, ASSET_REPAIR_FORM_TYPE, ASSET_SCRAP_FORM_TYPE,
  CANCEL_LEAVE_FORM_TYPE, LEAVE_FORM_TYPE, OUTING_FORM_TYPE, OVERTIME_FORM_TYPE,
  PATCH_CARD_FORM_TYPE, RESIGN_FORM_TYPE, TRIP_FORM_TYPE,
  attendanceExtJson, buildCustomCtrlsPayload, isCustomFormType,
  parseCtrlSnapshot, parseLinesRows, parseLinesSnapshot, resignExtJson,
  type ApprovalCtrlMeta, type ApprovalRow,
} from '@/data/approval'
import { SHIFT_SWAP_FORM_TYPE, shiftSwapExtJson } from '@/data/approvalShiftSwap'
import { LEAVE_CODES } from '@/data/leave'

export interface ApprovalApplyFormState {
  formType: number | null
  reason: string
  startDate: string
  endDate: string
  leaveType: number | null
  startSlot: number | null
  endSlot: number | null
  place: string
  startTime: string
  endTime: string
  originFormId: string
  workDate: string
  targetShiftId: string
  stageNo: number | null
  punchedAt: string
  assetCode: string
  assetUse: string
  assetDueOn: string
  assetFault: string
  assetSentOn: string
  assetVendor: string
  assetFee: string
  assetScrapReason: string
  assetScrapOn: string
  assetReturnNote: string
  amount: string
  marriageDate: string
  reMarried: boolean
  maternityKind: number
  babies: number
  relativeType: number
  deathDate: string
  leaveHours: string
}

/** 新建/重开表单初值工厂 (单源，供 reactive 与 watch(open) 共用) */
export function createApprovalApplyForm(initialType?: number, initialAssetCode?: string): ApprovalApplyFormState {
  return {
    formType: initialType ?? null,
    reason: '',
    startDate: '',
    endDate: '',
    leaveType: 0,
    startSlot: 0,
    endSlot: 0,
    place: '',
    startTime: '',
    endTime: '',
    originFormId: '',
    workDate: '',
    targetShiftId: '',
    stageNo: 0,
    punchedAt: '',
    assetCode: initialAssetCode ?? '',
    assetUse: '',
    assetDueOn: '',
    assetFault: '',
    assetSentOn: '',
    assetVendor: '',
    assetFee: '',
    assetScrapReason: '',
    assetScrapOn: '',
    assetReturnNote: '',
    amount: '',
    marriageDate: '',
    reMarried: false,
    maternityKind: 0,
    babies: 0,
    relativeType: 0,
    deathDate: '',
    leaveHours: '',
  }
}

export interface PrefillResult {
  resignReasonDesc: string
  resignRemark: string
  ctrlValues: Record<string, string>
}

/** 重提预填：从旧单行反解 ext JSON 写入 form，返回离职说明与动态控件快照 */
export function prefillApprovalApplyForm(form: ApprovalApplyFormState, row: ApprovalRow): PrefillResult {
  let ext: Record<string, unknown> = {}
  try {
    ext = row.ext ? (JSON.parse(row.ext) as Record<string, unknown>) : {}
  } catch {
    ext = {}
  }
  const s = (k: string): string => (ext[k] === null || ext[k] === undefined ? '' : String(ext[k]))
  Object.assign(form, {
    formType: row.formType,
    reason: row.reason,
    startDate: row.startDate,
    endDate: row.endDate || '',
    leaveType: row.leaveType ?? 0,
    startSlot: row.startSlot ?? 0,
    endSlot: row.endSlot ?? 0,
    place: s('place'),
    startTime: s('startTime'),
    endTime: s('endTime'),
    originFormId: s('originFormId'),
    workDate: s('workDate'),
    targetShiftId: s('targetShiftId'),
    stageNo: Number(s('stageNo')) || 0,
    punchedAt: s('punchedAt').length >= 16 ? s('punchedAt').slice(11, 16) : '',
    assetCode: s('asset'),
    assetUse: s('use'),
    assetDueOn: s('dueOn'),
    assetFault: s('fault'),
    assetSentOn: s('sentOn'),
    assetVendor: s('vendor'),
    assetFee: s('fee'),
    assetScrapReason: s('reason'),
    assetScrapOn: s('scrapOn'),
    assetReturnNote: s('note'),
    amount: row.amount !== null ? String(row.amount) : '',
  })
  const ctrlValues: Record<string, string> = {}
  for (const item of parseCtrlSnapshot(row.ext)) {
    ctrlValues[item.k] = item.v
  }
  Object.assign(ctrlValues, parseLinesSnapshot(row.ext))
  if (row.formType === ASSET_ISSUE_FORM_TYPE && !ctrlValues.lines && s('asset')) {
    ctrlValues.lines = JSON.stringify([{ asset: s('asset') }])
  }
  return {
    resignReasonDesc: s('leaveReasonDesc'),
    resignRemark: s('remark'),
    ctrlValues,
  }
}

export interface BuildExtContext {
  form: ApprovalApplyFormState
  isHourUnitLeave: boolean
  resignReasonDesc: string
  resignRemark: string
  customControls: string[]
  customMeta: Record<string, ApprovalCtrlMeta>
  ctrlValues: Record<string, string>
  ctrlValuesForArea: Record<string, string>
}

function buildLeaveExt(form: ApprovalApplyFormState, isHourUnitLeave: boolean): string {
  const payload: Record<string, unknown> = {}
  if (form.leaveType === LEAVE_CODES.marriage) {
    payload.marriageDate = form.marriageDate || undefined
    payload.reMarried = form.reMarried || undefined
  }
  if (form.leaveType === LEAVE_CODES.maternity) {
    payload.maternityKind = form.maternityKind || undefined
    payload.babies = form.babies || undefined
  }
  if (form.leaveType === LEAVE_CODES.bereavement) {
    payload.relativeType = form.relativeType || undefined
    payload.deathDate = form.deathDate || undefined
  }
  if (isHourUnitLeave) {
    const hours = Number(form.leaveHours)
    if (!Number.isFinite(hours) || hours <= 0) {
      throw new Error('请先选择开始/结束时刻：请假时长由时间自动计算，结束须晚于开始')
    }
    Object.assign(payload, { hours, startTime: form.startTime || undefined, endTime: form.endTime || undefined })
  }
  return JSON.stringify(payload)
}

/** 按审批类型拼 ext JSON 原文；内置型另合并模板通用控件快照 */
export function buildApprovalApplyExt(ctx: BuildExtContext): string {
  const { form, customControls, customMeta, ctrlValues, ctrlValuesForArea } = ctx
  const t = form.formType
  const isCustom = isCustomFormType(t)
  const isAssetIssue = t === ASSET_ISSUE_FORM_TYPE
  const isAsset = isAssetIssue || t === ASSET_LOAN_FORM_TYPE || t === ASSET_RETURN_FORM_TYPE
    || t === ASSET_REPAIR_FORM_TYPE || t === ASSET_SCRAP_FORM_TYPE

  let ext = ''
  if (isCustom) {
    return buildCustomCtrlsPayload(customControls, customMeta, ctrlValuesForArea)
  }
  if (t === RESIGN_FORM_TYPE) {
    ext = resignExtJson({ leaveReasonDesc: ctx.resignReasonDesc, remark: ctx.resignRemark })
  } else if (isAsset) {
    if (isAssetIssue) {
      const rows = parseLinesRows(ctrlValues.lines) ?? []
      for (let i = 0; i < rows.length; i++) {
        const qty = Number(rows[i]?.number)
        if (!Number.isFinite(qty) || qty < 1) {
          throw new Error(`领用明细第 ${i + 1} 行的数量须不小于 1`)
        }
      }
      return buildCustomCtrlsPayload(customControls, customMeta, ctrlValuesForArea)
    }
    if (!form.assetCode.trim()) throw new Error('请选择资产')
    if (t === ASSET_LOAN_FORM_TYPE && !form.assetDueOn) throw new Error('请填写预计归还日期')
    if (t === ASSET_REPAIR_FORM_TYPE) {
      if (!form.assetFault.trim()) throw new Error('请填写故障描述')
      if (!form.assetSentOn) throw new Error('请填写送修日期')
    }
    if (t === ASSET_SCRAP_FORM_TYPE) {
      if (!form.assetScrapReason.trim()) throw new Error('请填写报废原因')
      if (!form.assetScrapOn) throw new Error('请填写报废日期')
    }
    ext = JSON.stringify({
      asset: form.assetCode.trim(),
      use: form.assetUse.trim() || undefined,
      dueOn: form.assetDueOn || undefined,
      fault: form.assetFault.trim() || undefined,
      sentOn: form.assetSentOn || undefined,
      vendor: form.assetVendor.trim() || undefined,
      fee: form.assetFee.trim() || undefined,
      reason: form.assetScrapReason.trim() || undefined,
      scrapOn: form.assetScrapOn || undefined,
      note: form.assetReturnNote.trim() || undefined,
    })
  } else if (t === LEAVE_FORM_TYPE) {
    ext = buildLeaveExt(form, ctx.isHourUnitLeave)
  } else if (t === PATCH_CARD_FORM_TYPE) {
    if (!form.punchedAt) throw new Error('请选择补卡时间')
    ext = JSON.stringify({
      workDate: form.workDate || undefined,
      stageNo: form.stageNo || undefined,
      punchedAt: form.workDate && form.punchedAt
        ? `${form.workDate} ${form.punchedAt}:00`
        : undefined,
    })
  } else if (t === TRIP_FORM_TYPE || t === OUTING_FORM_TYPE || t === OVERTIME_FORM_TYPE) {
    ext = attendanceExtJson(t, form)
  } else if (t === SHIFT_SWAP_FORM_TYPE) {
    ext = shiftSwapExtJson(form.workDate, form.targetShiftId)
  } else if (t === CANCEL_LEAVE_FORM_TYPE && form.originFormId.trim()) {
    ext = JSON.stringify({ originFormId: form.originFormId.trim() })
  }

  const ctrls = buildCustomCtrlsPayload(customControls, customMeta, ctrlValuesForArea)
  return ctrls ? JSON.stringify({ ...JSON.parse(ext || '{}'), ...JSON.parse(ctrls) }) : ext
}
