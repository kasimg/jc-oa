// 项目全期预估与经营核算数据层 (operating-accounts ticket 07):
// GET /api/projectForecast?project=<code> 读行 (字段级脱敏由服务端 hiddenColumns/@Masked 下发);
// POST /api/projectForecast/{original,remaining,confirm} 写动作; 写后自闭环重读当前项目.
// 全期预估只读展示, 不进入应收应付/月度台账.
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import {
  BOOT_ERRORS, assertApiOn, bootErrorText, listOf, logHydrate, str, unwrap, unwrapRow,
  type Envelope,
} from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

export const FORECAST_API_ON: boolean = domainOn('proj')

interface ForecastAdjustment {
  id: string
  amount: string
  unknown: boolean
  basis: string
  operatorName: string
  createdAt: string
}

interface ForecastConfirm {
  item: string
  itemText: string
  basis: string
  operatorName: string
  createdAt: string
}

export interface ProjectForecastRow {
  project: string
  projectName: string
  accountingState: string
  accountingStateText: string
  workEnded: boolean
  customerSettled: boolean
  settlementMissing: boolean
  missingSettlementMonths: string[]
  revenueConfirmed: boolean
  supplierCostConfirmed: boolean
  otherExpenseConfirmed: boolean
  expenseConfirmedComplete: boolean
  revenueOriginalKnown: boolean
  revenueOriginalAmount: string
  revenueOriginalBasis: string
  revenueOriginalBy: string
  revenueOriginalAt: string
  revenueConfirmedKnown: boolean
  revenueConfirmedAmount: string
  revenueRemainingKnown: boolean
  revenueRemainingAmount: string
  revenueRemainingBasis: string
  revenueRemainingBy: string
  revenueRemainingAt: string
  revenueLatestKnown: boolean
  revenueLatestAmount: string
  revenueDeviationKnown: boolean
  revenueDeviationAmount: string
  revenueAdjustments: ForecastAdjustment[]
  expenseOriginalKnown: boolean
  expenseOriginalAmount: string
  expenseOriginalBasis: string
  expenseOriginalBy: string
  expenseOriginalAt: string
  expenseConfirmedAmount: string
  supplierCostAmount: string
  otherExpenseAmount: string
  internalBaseCostAmount: string
  expenseRemainingKnown: boolean
  expenseRemainingAmount: string
  expenseRemainingBasis: string
  expenseRemainingBy: string
  expenseRemainingAt: string
  expenseLatestKnown: boolean
  expenseLatestAmount: string
  expenseDeviationKnown: boolean
  expenseDeviationAmount: string
  expenseAdjustments: ForecastAdjustment[]
  resultState: string
  resultStateText: string
  expectedBalanceKnown: boolean
  expectedBalanceAmount: string
  confirmedBalanceKnown: boolean
  confirmedBalanceAmount: string
  confirmations: ForecastConfirm[]
}

interface ForecastOriginalInput {
  kind: string
  amount?: string
  unknown: boolean
  basis: string
}

interface ForecastRemainingInput {
  kind: string
  amount?: string
  unknown: boolean
  basis: string
}

interface ForecastConfirmInput {
  item: string
  basis: string
}

/** 项目 code → 当前行 (GET 读口按项目查) */
export const FORECAST_ROWS = reactive<Record<string, ProjectForecastRow>>({})
/** 项目 code → hiddenColumns.projectForecast (角色字段脱敏隐藏列) */
export const FORECAST_HIDDEN = reactive<Record<string, string[]>>({})

export const forecastTag = (project: string): string => `projectForecast:${project}`

const forecastSeq = reqSeq()

function recordOf(v: unknown): Record<string, unknown> {
  return v !== null && typeof v === 'object' && !Array.isArray(v) ? v as Record<string, unknown> : {}
}

function adjustmentsOf(v: unknown): ForecastAdjustment[] {
  return listOf<unknown>(v).map((item) => {
    const r = recordOf(item)
    return {
      id: str(r.id), amount: str(r.amount), unknown: r.unknown === true,
      basis: str(r.basis), operatorName: str(r.operatorName), createdAt: str(r.createdAt),
    }
  })
}

function confirmsOf(v: unknown): ForecastConfirm[] {
  return listOf<unknown>(v).map((item) => {
    const r = recordOf(item)
    return {
      item: str(r.item), itemText: str(r.itemText), basis: str(r.basis),
      operatorName: str(r.operatorName), createdAt: str(r.createdAt),
    }
  })
}

/** 后端行 → 本地行 (被隐藏字段缺键 → 空串/false; 展示层结合 hiddenColumns 跳过) */
export function forecastRowOf(raw: unknown): ProjectForecastRow {
  const r = recordOf(raw)
  return {
    project: str(r.project),
    projectName: str(r.projectName),
    accountingState: str(r.accountingState),
    accountingStateText: str(r.accountingStateText),
    workEnded: r.workEnded === true,
    customerSettled: r.customerSettled === true,
    settlementMissing: r.settlementMissing === true,
    missingSettlementMonths: listOf<unknown>(r.missingSettlementMonths).map(str).filter(Boolean),
    revenueConfirmed: r.revenueConfirmed === true,
    supplierCostConfirmed: r.supplierCostConfirmed === true,
    otherExpenseConfirmed: r.otherExpenseConfirmed === true,
    expenseConfirmedComplete: r.expenseConfirmedComplete === true,
    revenueOriginalKnown: r.revenueOriginalKnown === true,
    revenueOriginalAmount: str(r.revenueOriginalAmount),
    revenueOriginalBasis: str(r.revenueOriginalBasis),
    revenueOriginalBy: str(r.revenueOriginalBy),
    revenueOriginalAt: str(r.revenueOriginalAt),
    revenueConfirmedKnown: r.revenueConfirmedKnown === true,
    revenueConfirmedAmount: str(r.revenueConfirmedAmount),
    revenueRemainingKnown: r.revenueRemainingKnown === true,
    revenueRemainingAmount: str(r.revenueRemainingAmount),
    revenueRemainingBasis: str(r.revenueRemainingBasis),
    revenueRemainingBy: str(r.revenueRemainingBy),
    revenueRemainingAt: str(r.revenueRemainingAt),
    revenueLatestKnown: r.revenueLatestKnown === true,
    revenueLatestAmount: str(r.revenueLatestAmount),
    revenueDeviationKnown: r.revenueDeviationKnown === true,
    revenueDeviationAmount: str(r.revenueDeviationAmount),
    revenueAdjustments: adjustmentsOf(r.revenueAdjustments),
    expenseOriginalKnown: r.expenseOriginalKnown === true,
    expenseOriginalAmount: str(r.expenseOriginalAmount),
    expenseOriginalBasis: str(r.expenseOriginalBasis),
    expenseOriginalBy: str(r.expenseOriginalBy),
    expenseOriginalAt: str(r.expenseOriginalAt),
    expenseConfirmedAmount: str(r.expenseConfirmedAmount),
    supplierCostAmount: str(r.supplierCostAmount),
    otherExpenseAmount: str(r.otherExpenseAmount),
    internalBaseCostAmount: str(r.internalBaseCostAmount),
    expenseRemainingKnown: r.expenseRemainingKnown === true,
    expenseRemainingAmount: str(r.expenseRemainingAmount),
    expenseRemainingBasis: str(r.expenseRemainingBasis),
    expenseRemainingBy: str(r.expenseRemainingBy),
    expenseRemainingAt: str(r.expenseRemainingAt),
    expenseLatestKnown: r.expenseLatestKnown === true,
    expenseLatestAmount: str(r.expenseLatestAmount),
    expenseDeviationKnown: r.expenseDeviationKnown === true,
    expenseDeviationAmount: str(r.expenseDeviationAmount),
    expenseAdjustments: adjustmentsOf(r.expenseAdjustments),
    resultState: str(r.resultState),
    resultStateText: str(r.resultStateText),
    expectedBalanceKnown: r.expectedBalanceKnown === true,
    expectedBalanceAmount: str(r.expectedBalanceAmount),
    confirmedBalanceKnown: r.confirmedBalanceKnown === true,
    confirmedBalanceAmount: str(r.confirmedBalanceAmount),
    confirmations: confirmsOf(r.confirmations),
  }
}

/** 读取单项目经营核算行 (服务端只回本项目; 失败挂 BOOT_ERRORS 由页面警示重试) */
export async function loadProjectForecast(project: string): Promise<ProjectForecastRow | null> {
  if (!project || !FORECAST_API_ON) return FORECAST_ROWS[project] ?? null
  const tag = forecastTag(project)
  const seq = forecastSeq.next()
  try {
    const shell = unwrap(await get<Envelope<{
      rows?: unknown
      hiddenColumns?: Record<string, string[]>
    }>>(`/projectForecast?project=${encodeURIComponent(project)}`), '读取项目经营核算')
    if (!forecastSeq.isLatest(seq)) return FORECAST_ROWS[project] ?? null
    delete BOOT_ERRORS[tag]
    FORECAST_HIDDEN[project] = shell.hiddenColumns?.projectForecast ?? []
    const rows = listOf<unknown>(shell.rows)
    if (!rows.length) {
      delete FORECAST_ROWS[project]
      return null
    }
    const row = forecastRowOf(rows[0])
    FORECAST_ROWS[project] = row
    return row
  } catch (e) {
    if (!forecastSeq.isLatest(seq)) return FORECAST_ROWS[project] ?? null
    BOOT_ERRORS[tag] = bootErrorText(e)
    logHydrate(tag, e)
    return FORECAST_ROWS[project] ?? null
  }
}

async function writeForecast(
  project: string, path: string, body: Record<string, unknown>, action: string,
): Promise<ProjectForecastRow> {
  assertApiOn(FORECAST_API_ON, '项目经营核算', action)
  const raw = unwrapRow(await post<Envelope<unknown>>(path, body), action, '项目经营核算不存在')
  const row = forecastRowOf(raw)
  FORECAST_ROWS[project] = row
  await loadProjectForecast(project)
  return FORECAST_ROWS[project] ?? row
}

/** 录入原始预估 (每项目每类只录一次, 不可覆盖) */
export async function saveForecastOriginal(
  project: string, input: ForecastOriginalInput,
): Promise<ProjectForecastRow> {
  return writeForecast(project, '/projectForecast/original', {
    project, kind: input.kind, amount: input.amount, unknown: input.unknown, basis: input.basis,
  }, '保存原始预估')
}

/** 调整剩余预估 (追加历史, 只覆盖尚未确认部分) */
export async function adjustForecastRemaining(
  project: string, input: ForecastRemainingInput,
): Promise<ProjectForecastRow> {
  return writeForecast(project, '/projectForecast/remaining', {
    project, kind: input.kind, amount: input.amount, unknown: input.unknown, basis: input.basis,
  }, '调整剩余预估')
}

/** 人工确认经营核算项 */
export async function confirmForecastItem(
  project: string, input: ForecastConfirmInput,
): Promise<ProjectForecastRow> {
  return writeForecast(project, '/projectForecast/confirm', {
    project, item: input.item, basis: input.basis,
  }, '确认核算项')
}
