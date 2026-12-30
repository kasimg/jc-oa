<script setup lang="ts">
// 供应商承接与结算页签 (2026-10-14 自 views/supplier/index.vue 抽出, A4 巨页拆分):
// 承接任务按计价明细 (完成量由日报派生, biz/daily) + 结算申请/结算单 (settles.ts 单源过滤), 三表各带分页条。
// 列表壳 OaTable (列表控件统一刀3批2): 三表列配置化, 状态色点走 cell 槽 (页内 dot 映射非 badge 形态留页面)。
import { computed, ref, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import OaActiveFilterBar from '@/components/OaActiveFilterBar.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { PROJECTS } from '@/data/projects'
import { itemApNow } from '@/biz/pricing'
import {
  appliesNewestFirst,
  applyTotal,
} from '@/biz/settle';
import { BILL_KEYS } from '@/biz/state-texts.gen';
import { APPLY_STATES } from '@/biz/state-texts.gen';
import { SETTLE_APPLIES, SETTLE_BILLS, projName } from '@/data/settles'
import { intFmt, money } from '@/utils/format'
import { dailyDoneMap, partyDoneItems } from '@/biz/daily'
import { applyPortalStatus, applyPortalTone, billPortalStatus, billPortalTone } from '@/biz/settlePortal'
import type { SettleApply, SettleBill } from '@/data/settles'

const props = defineProps<{ id: string, isSupplier?: boolean }>()
const id = props.id
// 门户「我的资料」形态 (mode=supplier 挂本签): 状态列/色点走 biz/settlePortal 的供应商词面与色档
const isSupplier = !!props.isSupplier
const router = useRouter()

/** 整行进详情 (名称列链接退役, 页面模板统一线刀3): 点行进项目详情, 目标路由不变 */
function goProj(r: UndertakeRow): void {
  void router.push(`/project/${r.projId}`)
}

/** 承接任务(按计价明细): 该供应商在每个计价条目上一行, 执行价取当前生效区间价。
 *  完成量由日报派生 (biz/daily, 与后端契约 §5-B「done = base_done + Σ日报 读侧现算」同式),
 *  不读计价行上存的 done。被加进项目但还没配计价条目也出一行占位（组合格那格见模板）
 *  —— 这一行在, 人才知道这家在项目上、缺的只是条目 (SRC SupplierDetail.vue:121-126,594-596)。 */
interface UndertakeRow { projId: string, projName: string, projState: string, it: { type: string, unit: string, stage: string, ap: number | null, done: number } | null }
const undertakeRows = computed<UndertakeRow[]>(() => {
  const out: UndertakeRow[] = []
  for (const p of PROJECTS) {
    const sums = dailyDoneMap(p)
    for (const q of p.parties) {
      if (q.sup !== id) continue
      const head = { projId: p.id, projName: p.name, projState: p.state }
      const items = partyDoneItems(q, sums)
      if (items.length)
        out.push(...items.map((i) => ({ ...head, it: { type: i.type, unit: i.unit, stage: i.stage, ap: itemApNow(i), done: i.done } })))
      else out.push({ ...head, it: null })
    }
  }
  return out
})
/** 结算申请 / 结算单: settles.ts 单源按供应商过滤（排除草稿, ADR-0022）。申请列表最新优先 */
const applyRows = computed(() => appliesNewestFirst(SETTLE_APPLIES.filter((a) => a.sup === id && a.state !== APPLY_STATES.draft)))
const billRows = computed(() => SETTLE_BILLS.filter((b) => b.sup === id))

const uPage = shallowRef(1)
const uSize = shallowRef(20)
const aPage = shallowRef(1)
const aSize = shallowRef(20)
const bPage = shallowRef(1)
const bSize = shallowRef(20)

const uTableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)
const aTableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)
const bTableRef = ref<{ openColFilter?: (key: string, el?: HTMLElement) => void } | null>(null)

const uCols: OaCol<UndertakeRow>[] = [
  { key: 'projName', title: '项目', strong: true, filterType: 'enum' },
  { key: 'projState', title: '状态', filterType: 'enum' },
  { key: 'stage', title: '执行环节', filterType: 'enum', filterValue: (r) => (r.it ? r.it.stage || '' : ''), text: (r) => (r.it ? (r.it.stage || '—') : '—') },
  { key: 'it', title: '数据类型 · 单位', filterType: 'enum', filterValue: (r) => (r.it ? `${r.it.type} · ${r.it.unit}` : '') },
  { key: 'ap', title: '执行价 AP', num: true, filterType: 'num', filterValue: (r) => r.it?.ap ?? null, sortValue: (r) => r.it?.ap ?? null, text: (r) => (r.it ? (r.it.ap == null ? '待定' : money(r.it.ap)) : '—') },
  { key: 'done', title: '已完成量', num: true, filterType: 'num', filterValue: (r) => r.it?.done ?? null, sortValue: (r) => r.it?.done ?? null, text: (r) => (r.it ? `${intFmt(r.it.done)} ${r.it.unit}` : '—') },
  { key: 'pay', title: '应付金额', num: true, filterType: 'num', filterValue: (r) => (r.it ? r.it.done * (r.it.ap ?? 0) : null), sortValue: (r) => (r.it ? r.it.done * (r.it.ap ?? 0) : null), text: (r) => (r.it ? money(r.it.done * (r.it.ap ?? 0)) : '—') },
]

const aCols: OaCol<SettleApply>[] = [
  { key: 'id', title: '申请单号', num: true, strong: true, filterType: 'text' },
  { key: 'proj', title: '项目', filterType: 'enum', filterValue: (a) => projName(a.proj), text: (a) => projName(a.proj) },
  { key: 'month', title: '结算周期', num: true, filterType: 'month' },
  { key: 'amount', title: '金额', num: true, strong: true, filterType: 'num', filterValue: (a) => applyTotal(a), sortValue: (a) => applyTotal(a), text: (a) => money(applyTotal(a)) },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (a) => (isSupplier ? applyPortalStatus(a) : a.state), text: (a) => (isSupplier ? applyPortalStatus(a) : a.state) },
]

const bCols: OaCol<SettleBill>[] = [
  { key: 'id', title: '结算单号', num: true, strong: true, filterType: 'text' },
  { key: 'payer', title: '打款公司', filterType: 'enum', filterValue: (b) => b.payer || '', text: (b) => b.payer || '—' },
  { key: 'month', title: '月份', num: true, filterType: 'month' },
  { key: 'amount', title: '金额', num: true, strong: true, filterType: 'num', filterValue: (b) => b.amount, sortValue: (b) => b.amount, text: (b) => money(b.amount) },
  { key: 'stamp', title: '盖章件', filterType: 'enum', filterValue: (b) => (b.stampFiles.length ? `${b.stampFiles.length} 份` : '缺'), text: (b) => (b.stampFiles.length ? `${b.stampFiles.length} 份` : '缺') },
  { key: 'inv', title: '发票', filterType: 'enum', filterValue: (b) => (b.invFiles.length ? `${b.invFiles.length} 张` : '缺'), text: (b) => (b.invFiles.length ? `${b.invFiles.length} 张` : '缺') },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (b) => (isSupplier ? billPortalStatus(b.state) : b.state), text: (b) => (isSupplier ? billPortalStatus(b.state) : b.state) },
]

const uFilter = useTableHeaderFilter(() => undertakeRows.value, () => uCols)
const aFilter = useTableHeaderFilter(() => applyRows.value, () => aCols)
const bFilter = useTableHeaderFilter(() => billRows.value, () => bCols)

function removeFilter(target: typeof uFilter.colFilters, key: string): void {
  const next = { ...target.value }
  delete next[key]
  target.value = next
}

/** 门户色档 → 色点类 (色档单源在 biz/settlePortal) */
const DOT_CLS: Record<string, string> = { up: 'bg-up', down: 'bg-down', mute: 'bg-line', warn: 'bg-warn', info: 'bg-info' }

/** 结算申请状态色点: 供应商形态走门户色档; 主站原档 已结算绿 / 已回退红 / 草稿灰 / 在途橙 */
function applyDot(a: SettleApply): string {
  if (isSupplier) return DOT_CLS[applyPortalTone(applyPortalStatus(a))] ?? 'bg-line'
  const s = a.state
  if (s === APPLY_STATES.done) return 'bg-up'
  if (s === APPLY_STATES.returned) return 'bg-down'
  if (s === APPLY_STATES.draft) return 'bg-line'
  return 'bg-warn'
}
/** 结算单状态色点: 供应商形态走门户色档; 主站原档 支付成功绿 / 支付失败红 / 其余在途橙 (SRC :619-620 —— 失败不是「还没办」) */
function billDot(b: SettleBill): string {
  if (isSupplier) return DOT_CLS[billPortalTone(b.state)] ?? 'bg-warn'
  const s = b.state
  if (s === BILL_KEYS.paid) return 'bg-up'
  if (s === BILL_KEYS.fail) return 'bg-down'
  return 'bg-warn'
}
</script>

<template>
  <div
    class="card mt-4"
  >
    <div class="flex flex-wrap items-center justify-between gap-2 px-[18px] pb-3 pt-4">
      <div class="text-[15px] font-bold">
        承接任务（按计价明细）
      </div>
      <OaActiveFilterBar
        :cols="uCols as OaCol<unknown>[]"
        :col-filters="uFilter.colFilters.value"
        :conflict-cols="uFilter.conflictCols.value"
        @open="(k, el) => uTableRef?.openColFilter?.(k, el)"
        @remove="(k) => removeFilter(uFilter.colFilters, k)"
        @clear-all="uFilter.clearColFilters"
      />
    </div>
    <div class="border-t border-line">
      <OaTable
        ref="uTableRef"
        v-model:page="uPage"
        v-model:page-size="uSize"
        v-model:col-filters="uFilter.colFilters.value"
        v-model:sort="uFilter.sort.value"
        header-filter
        :show-inline-filter-bar="false"
        :cols="uCols"
        :rows="uFilter.filteredRows.value"
        :facet-loader="uFilter.facetLoader"
        :conflict-cols="uFilter.conflictCols.value"
        :filter-epoch="uFilter.filterEpoch.value"
        :row-click="goProj"
        empty-text="暂无承接任务 —— 还没有被加入任何项目的计价明细"
        @clear-all="uFilter.clearColFilters"
      >
        <template #cell-it="{ row }">
          <span
            v-if="!row.it"
            class="text-ink-3"
          >未维护计价明细</span>
          <span v-else>{{ row.it.type }} · {{ row.it.unit }}</span>
        </template>
      </OaTable>
    </div>

    <div class="flex flex-wrap items-center justify-between gap-2 border-t border-line px-[18px] pb-3 pt-4">
      <div class="text-[15px] font-bold">
        结算申请
      </div>
      <OaActiveFilterBar
        :cols="aCols as OaCol<unknown>[]"
        :col-filters="aFilter.colFilters.value"
        :conflict-cols="aFilter.conflictCols.value"
        @open="(k, el) => aTableRef?.openColFilter?.(k, el)"
        @remove="(k) => removeFilter(aFilter.colFilters, k)"
        @clear-all="aFilter.clearColFilters"
      />
    </div>
    <div class="border-t border-line">
      <OaTable
        ref="aTableRef"
        v-model:page="aPage"
        v-model:page-size="aSize"
        v-model:col-filters="aFilter.colFilters.value"
        v-model:sort="aFilter.sort.value"
        header-filter
        :show-inline-filter-bar="false"
        :cols="aCols"
        :rows="aFilter.filteredRows.value"
        :facet-loader="aFilter.facetLoader"
        :conflict-cols="aFilter.conflictCols.value"
        :filter-epoch="aFilter.filterEpoch.value"
        :row-key="(a: SettleApply) => a.id"
        empty-text="暂无结算申请"
        @clear-all="aFilter.clearColFilters"
      >
        <template #cell-state="{ row }">
          <span class="inline-flex items-center gap-1.5"><span
            class="h-[8px] w-[8px] rounded-full"
            :class="applyDot(row)"
          /><b>{{ isSupplier ? applyPortalStatus(row) : row.state }}</b></span>
        </template>
      </OaTable>
    </div>

    <div class="flex flex-wrap items-center justify-between gap-2 border-t border-line px-[18px] pb-3 pt-4">
      <div class="text-[15px] font-bold">
        结算单
      </div>
      <OaActiveFilterBar
        :cols="bCols as OaCol<unknown>[]"
        :col-filters="bFilter.colFilters.value"
        :conflict-cols="bFilter.conflictCols.value"
        @open="(k, el) => bTableRef?.openColFilter?.(k, el)"
        @remove="(k) => removeFilter(bFilter.colFilters, k)"
        @clear-all="bFilter.clearColFilters"
      />
    </div>
    <div class="border-t border-line">
      <OaTable
        ref="bTableRef"
        v-model:page="bPage"
        v-model:page-size="bSize"
        v-model:col-filters="bFilter.colFilters.value"
        v-model:sort="bFilter.sort.value"
        header-filter
        :show-inline-filter-bar="false"
        :cols="bCols"
        :rows="bFilter.filteredRows.value"
        :facet-loader="bFilter.facetLoader"
        :conflict-cols="bFilter.conflictCols.value"
        :filter-epoch="bFilter.filterEpoch.value"
        :row-key="(b: SettleBill) => b.id"
        empty-text="暂无结算单"
        @clear-all="bFilter.clearColFilters"
      >
        <template #cell-id="{ row }">
          {{ row.id }}
          <span
            v-if="row.supplement"
            class="badge warn plain ml-1.5"
          >补</span>
        </template>
        <template #cell-state="{ row }">
          <span class="inline-flex items-center gap-1.5"><span
            class="h-[8px] w-[8px] rounded-full"
            :class="billDot(row)"
          /><b>{{ isSupplier ? billPortalStatus(row.state) : row.state }}</b></span>
        </template>
      </OaTable>
    </div>
  </div>
</template>
