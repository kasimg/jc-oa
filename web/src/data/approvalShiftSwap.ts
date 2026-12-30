/** 调班类型码 (断链修复刀: ext.workDate/targetShiftId 回写消费键, 必填闸 APR-1150) */
export const SHIFT_SWAP_FORM_TYPE = 30

/** 调班 ext 原文 (断链修复刀: workDate/targetShiftId 回写消费键; 空值折 undefined,
 *  必填缺失不预检交后端 APR-1150 原句带字段名上屏, 照补卡 workDate 口径) */
export function shiftSwapExtJson(workDate: string, targetShiftId: string): string {
  return workDate || targetShiftId
    ? JSON.stringify({ workDate: workDate || undefined, targetShiftId: targetShiftId || undefined })
    : ''
}