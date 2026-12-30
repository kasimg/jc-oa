<script setup lang="ts">
// 我的项目 — ADR 0018 表头合并排序筛选与交叉分面联动（零 Pinia 依赖）
// 数据纯前端现算, 与主站同源: 计价组合=projects parties+pricing 按供应商过滤 (F20 同源, itemApNow 取当前生效价);
// 累计完成量=Σ party.items.done; 已填日报=daily 按 sup 计数; 合格率=qualityOf(daily) (boards.ts 同源)
import { computed, onMounted, ref, shallowRef } from 'vue'
import { RouterLink } from 'vue-router'
import { Package } from 'lucide-vue-next'
import { ensureProjectsBoot, itemDoneDerived, PROJECTS, type ProjState } from '@/data/projects'
import { qualityOf } from '@/biz/board'
import { PROJECT_BADGE } from '@/biz/proj'
import { intFmt } from '@/utils/format'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { loadSession } from '../../session'

const session = loadSession()
// 首屏兜一次换水 (API 轨): 登录前模块自发的 bootstrap 多半 401, 这里带会话重试
onMounted(() => {
  void ensureProjectsBoot()
})

interface PortalProjRow {
  id: string
  name: string
  state: ProjState
  pricing: string // 「{类型} · {单位}」join('、'), 不露单价 (F140, SRC :29)
  done: number // 日报派生 (baseDone + 日报累计), 不读存值 (F140, SRC :30)
  dailyCount: number // 按日期去重的天数, 不是行数 (F140, SRC :31)
  quality: number | ''
}

const rows = computed<PortalProjRow[]>(() => {
  const sid = session?.sid
  const out: PortalProjRow[] = []
  for (const p of PROJECTS) {
    const party = p.parties.find((q) => q.sup === sid)
    if (!party) continue
    const daily = (p.daily ?? []).filter((d) => d.sup === sid)
    const done = itemDoneDerived(p, party)
    out.push({
      id: p.id,
      name: p.name,
      state: p.state,
      pricing: party.items.map((i) => `${i.type} · ${i.unit}`).join('、') || '—',
      done: done.reduce((s, n) => s + n, 0),
      dailyCount: new Set(daily.map((d) => d.date)).size,
      quality: qualityOf(daily),
    })
  }
  return out
})

const keyword = ref('')
const baseRows = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return rows.value
  return rows.value.filter((r) => r.name.toLowerCase().includes(q) || r.id.toLowerCase().includes(q))
})

// ──── 列配置 (ADR 0018: 6 列全启用表头合并排序筛选与交叉分面) ────
const cols: OaCol<PortalProjRow>[] = [
  { key: 'name', title: '项目', filterType: 'text', filterValue: (r) => r.name, sortValue: (r) => r.name },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (r) => r.state, sortValue: (r) => r.state },
  {
    key: 'pricing',
    title: '我的计价组合',
    filterType: 'multi',
    filterValues: (r) => (r.pricing === '—' ? [] : r.pricing.split('、')),
    sortValue: (r) => r.pricing,
    tdClass: 'text-[12.5px] leading-[1.6] text-ink-2',
  },
  { key: 'done', title: '累计完成量', num: true, strong: true, filterType: 'num', text: (r) => intFmt(r.done), filterValue: (r) => r.done, sortValue: (r) => r.done },
  { key: 'daily', title: '已填日报', num: true, filterType: 'num', text: (r) => String(r.dailyCount), filterValue: (r) => r.dailyCount, sortValue: (r) => r.dailyCount },
  {
    key: 'quality',
    title: '合格率',
    num: true,
    filterType: 'num',
    text: (r) => (r.quality === '' ? '—' : `${r.quality}%`),
    filterValue: (r) => (r.quality === '' ? null : r.quality),
    sortValue: (r) => (r.quality === '' ? null : r.quality),
  },
]

const {
  colFilters,
  sort,
  filteredRows: filtered,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRows.value, () => cols, {
  topFilterKey: () => keyword.value,
})

const hasAnyFilter = computed(() => keyword.value.trim() !== '' || hasActiveColFilters.value)
function resetFilters(): void {
  keyword.value = ''
  clearColFilters()
}

const page = shallowRef(1)
const pageSize = shallowRef(20)
</script>

<template>
  <div class="page-bounded">
    <p class="text-[13px] text-ink-3">
      你参与的全部项目 · 完成量按我方确认过的日报累计，不是你提交的草稿
    </p>

    <!-- L24 换水失败显式化: 真轨 boot 失败不再吞错回落种子 (suppliers 域警示条在壳上) -->
    <DataLoadBanner
      tag="projects"
      :retry="() => void ensureProjectsBoot()"
    />

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      search-enabled
      search-placeholder="搜索…"
      :cols="cols"
      :rows="filtered"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: PortalProjRow) => r.id"
      @reset="resetFilters"
    >
      <!-- 项目列: 链接进详情 + id 副行 (形态照原) -->
      <template #cell-name="{ row }">
        <RouterLink
          :to="`/portal/projects/${row.id}`"
          class="font-semibold text-accent hover:underline"
        >
          {{ row.name }}
        </RouterLink>
        <div class="mt-0.5 text-[11.5px] text-ink-3">
          {{ row.id }}
        </div>
      </template>
      <!-- 状态列: 试标中=灰点裸文本, 其余 badge (色档吃 biz/proj PROJECT_BADGE 单源) -->
      <template #cell-state="{ row }">
        <span
          v-if="row.state === '试标中'"
          class="inline-flex items-center gap-1.5 text-[12.5px] font-semibold text-ink-2"
        >
          <span class="h-[7px] w-[7px] rounded-full bg-ink-3" />
          {{ row.state }}
        </span>
        <span
          v-else
          class="badge"
          :class="PROJECT_BADGE[(row as PortalProjRow).state]"
        >
          {{ row.state }}
        </span>
      </template>
      <template #empty>
        <div
          v-if="hasAnyFilter"
          class="py-6 text-center text-[12.5px] text-ink-3"
        >
          <div>没有符合条件的项目</div>
          <button
            type="button"
            class="btn warn mt-2.5"
            @click="resetFilters"
          >
            清空全部筛选
          </button>
        </div>
        <div
          v-else
          class="grid justify-items-center px-6 py-12 text-center"
        >
          <div class="grid h-11 w-11 place-items-center rounded-[12px] bg-accent-soft text-accent">
            <Package class="h-5 w-5" />
          </div>
          <div class="mt-3 text-[13.5px] font-semibold text-ink">
            还没有参与任何项目
          </div>
          <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
            等我方把你加进项目的供应商名单后，这里会列出项目与你的计价明细
          </div>
        </div>
      </template>
    </ListPane>
  </div>
</template>
