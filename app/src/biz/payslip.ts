import type { Tone } from "@/biz/states";

/** 工资条自助展示口径单源：确认状态语义色（状态文案 confirmStatusText 由服务端下发，不在前端造）。 */

/** 确认状态（0 未确认 / 1 已确认 / 2 有异议，PayrollSlipConfirmStatusEnum 同口径）→ 语义色。 */
export function slipStatusTone(confirmStatus: number): Tone {
  switch (confirmStatus) {
    case 0:
      return "warning";
    case 1:
      return "success";
    case 2:
      return "danger";
    default:
      return "neutral";
  }
}

/** 批次月份词面：YYYY 年 M 月（列表主标题唯一口径）。 */
export function slipMonthText(statYear: number, statMonth: number): string {
  return `${statYear} 年 ${statMonth} 月`;
}
