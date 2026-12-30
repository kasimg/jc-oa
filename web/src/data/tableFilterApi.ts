// 服务端表头筛选与交叉分面通用 HTTP 适配器 (ADR 0018 / wire-contract)
// 供 data/*.ts 各服务端分页域复用（Ticket 03 / 08–12），零业务域耦合、零 Pinia 依赖。
import { get } from '@/api/http'
import { listOf, numOrNull, str, unwrap, type Envelope } from '@/data/helpers'
import {
  appendTableFilterParams,
  DEFAULT_FACET_LIMIT,
  type ColumnFilterMap,
  type FacetOption,
  type FacetResult,
} from '@/biz/tableFilter'

export interface ServerFacetResponseRow {
  items?: unknown[]
  totalDistinct?: unknown
  truncated?: unknown
}

export interface ServerFacetShell {
  rows?: ServerFacetResponseRow | null
  hiddenColumns?: Record<string, string[]> | null
}

/** 通用请求服务端交叉分面端点 GET <endpointPath>?facetCol=...&facetKw=...&colFilters=... */
export async function queryServerFacets(
  endpointPath: string,
  colKey: string,
  keyword: string,
  activeFilters: ColumnFilterMap,
  extraParams?: Record<string, string | number | undefined | null>,
  opts: { limit?: number; actionLabel?: string } = {},
): Promise<FacetResult> {
  const params = new URLSearchParams()
  if (extraParams) {
    for (const [k, v] of Object.entries(extraParams)) {
      if (v !== undefined && v !== null && String(v) !== '') {
        params.set(k, String(v))
      }
    }
  }
  appendTableFilterParams(params, activeFilters)
  params.set('facetCol', colKey)
  const kw = keyword.trim()
  if (kw) params.set('facetKw', kw)
  params.set('limit', String(opts.limit ?? DEFAULT_FACET_LIMIT))

  const env = await get<Envelope<ServerFacetShell>>(`${endpointPath}?${params.toString()}`)
  const shell = unwrap(env, opts.actionLabel ?? '读取列筛选项')
  const body = shell.rows ?? {}
  const items: FacetOption[] = listOf<Record<string, unknown>>(body.items).map((raw) => ({
    value: str(raw.value),
    label: str(raw.label) || str(raw.value),
    count: numOrNull(raw.count) ?? 0,
  }))
  return {
    items,
    totalDistinct: numOrNull(body.totalDistinct) ?? items.length,
    truncated: body.truncated === true,
  }
}
