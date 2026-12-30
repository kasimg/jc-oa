<script setup lang="ts">
// 看板「各项目完成量 / 合格率 / 投入人力」表格卡 (样式漏网清剿刀A): 从 board/index.vue 抽出,
// 看板签只留 KpiStrip + 图表卡, 表格归本子件 (page.kanban-tab「KpiStrip 与表格壳同文件共现」拆分)。
// 整行点击 emit pick 回父页跳项目详情 (名称不做链接, rowclick-policy 同口径)。
import { shallowRef } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { boardProjTableRows } from '@/data/boards'
import { moneyMax as money } from '@/utils/format'

type BoardProjRow = ReturnType<typeof boardProjTableRows>[number]

const props = defineProps<{ rows: BoardProjRow[] }>()
const emit = defineEmits<{ pick: [id: string] }>()

const projCols: OaCol<BoardProjRow>[] = [
  { key: 'name', title: '项目', filterType: 'text' },
  { key: 'done', title: '执行完成量（分单位）', num: true, filterType: 'num', text: (r) => (r.doneUnits.length ? r.doneUnits.map((u) => `${u.unit} ${money(u.done)}`).join(' · ') : '—'), filterValue: (r) => r.doneUnits.reduce((s, u) => s + u.done, 0), sortValue: (r) => r.doneUnits.reduce((s, u) => s + u.done, 0) },
  { key: 'quality', title: '合格率', num: true, width: 'w-[84px]', filterType: 'num', text: (r) => (r.quality === '' ? '—' : `${r.quality}%`), filterValue: (r) => (r.quality === '' ? null : r.quality), sortValue: (r) => (r.quality === '' ? null : r.quality) },
  { key: 'heads', title: '投入人力', num: true, width: 'w-[84px]', filterType: 'num', filterValue: (r) => r.heads, sortValue: (r) => r.heads },
]
const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
} = useTableHeaderFilter(() => props.rows, () => projCols)
const projPage = shallowRef(1)
const projPageSize = shallowRef(20)
</script>

<template>
  <div class="card flex min-h-0 min-w-0 flex-col">
    <div class="border-b border-line px-list-pad py-2.5 text-[13px] font-bold">
      各项目完成量 / 合格率 / 投入人力
    </div>
    <OaTable
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="projPage"
      v-model:page-size="projPageSize"
      header-filter
      :cols="projCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BoardProjRow) => r.id"
      :row-click="(r: BoardProjRow) => emit('pick', r.id)"
      empty-text="当前筛选下没有项目"
    >
      <template #cell-name="{ row }">
        <!-- 名称不做链接: 整行点击进项目详情 -->
        <span class="font-semibold text-ink">{{ row.name }}</span>
        <div class="text-[11.5px] leading-[1.5] text-ink-3">
          {{ row.pm }}
        </div>
      </template>
      <template #foot>
        <tr
          v-if="filteredRows.length"
          class="font-semibold"
        >
          <td>合计</td>
          <td class="num">
            —
          </td>
          <td class="text-right">
            —
          </td>
          <td class="num">
            {{ filteredRows.reduce((s, r) => s + r.heads, 0) }}
          </td>
        </tr>
      </template>
    </OaTable>
  </div>
</template>