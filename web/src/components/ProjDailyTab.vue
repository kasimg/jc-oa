<script setup lang="ts">
// 日报页签 — 对照 docs/sync/diff-R12-project-domain.md §1.6 (F73, 0924-01 起按天分组)
// 一天一行 (biz/daily 的 dailyRows, 与「今日日报」同一口径同一段代码, BR-DR-5) · 关键字筛选签
// (SRC DataTable 默认可搜 = 全行逐字段匹配, 过滤逻辑留本页 computed);
// 列表壳 ListPane (刀2c): 一卡两段; 表头排序走排序 API (排序计算仍在本页 useSort, desc 先行语义原样);
// 点日期看当日明细 = 右侧抽屉 (SRC 用 Drawer 820px, 非居中弹窗); 「补填 / 修改」带日期打开填写弹窗;
// 抽屉内「数据类型·计价单位」明细表 OaTable (刀4: maxHeight 模式 = 抽屉壳面板级滚动, 不挂视口帽)
// 2026-11-18 刀2c: 卡头退役 —— 标题与「共 N 天」计数删 (页签标题已带「日报 · N 天」单源),
// 「填写日报」经 defineExpose 把手进父页页头, 批量删除进 OaTable 选中条 #batch-actions,
// 手写「共 N 条」计数删 (归分页条单源), 自绘 #empty 图标壳删 (留标准空态词面)。
import { computed, ref, shallowRef, watch } from 'vue'
import { Trash2, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { daySummary, dailyRows } from '@/biz/daily'
import type { Project } from '@/data/projects'
import { delDaily } from '@/data/projectDaily'
import { submitWithToast } from '@/stores/toast'
import { intFmt, todayText } from '@/utils/format'
import HBarList from '@/components/HBarList.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const props = defineProps<{ project: Project }>()
const auth = useAuthStore() // P2 按钮闸: /project/daily-add = project.daily

const emit = defineEmits<{ fill: [date?: string] }>()

const today = todayText()

type DailyRow = ReturnType<typeof dailyRows>[number]

const dayPick = ref('')

const rows = computed(() => dailyRows(props.project))
const defaultDailyCompare = (a: DailyRow, b: DailyRow): number => b.date.localeCompare(a.date)
/** 搜索: SRC DataTable 未给 search-keys = 全行逐字段匹配 */
const kw = shallowRef('')
const shown = computed(() => {
  const k = kw.value.trim().toLowerCase()
  if (!k) return rows.value
  return rows.value.filter((r) => Object.values(r).some((v) => String(v ?? '').toLowerCase().includes(k)))
})

const page = shallowRef(1)
const pageSize = shallowRef(20)

/** 面板动作把手 (卡头退役, 刀2c): 「填写日报」钮住父页页头, 本面板只转发现有 fill 事件
 *  (填写弹窗 ProjDailyModal 与 requirePricing 闸都留父页, 逻辑不动) */
export interface ProjDailyHandle { fill: (date?: string) => void }
function fill(date?: string): void {
  emit('fill', date)
}
defineExpose<ProjDailyHandle>({ fill })

// ──── 多选删除 (2026-11-11): 勾选键 = 日期, 后端按天物理删; 全选/勾选态归 OaTable (v-model:selected),
// 删除钮归选中条 #batch-actions (勾 0 行时选中条整条不出现 = 内建禁用语义, 刀2c); 项目实例换人
// (keep-alive 复用) 清空勾选, 防把 A 项目勾选带到 B 项目误删 ────
const selected = ref<string[]>([])
watch(() => props.project.id, () => { selected.value = [] })
const delOpen = shallowRef(false)
const delBusy = shallowRef(false)
async function confirmDelete(): Promise<void> {
  if (delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => delDaily(props.project.id, [...selected.value]), '所选日报已删除')) {
    delOpen.value = false
    selected.value = []
  }
  delBusy.value = false
}

// ──── 列配置: 四列启用表头合并排序筛选 (默认按日期倒序) ────
const dailyCols: OaCol<DailyRow>[] = [
  { key: 'date', title: '日期', filterType: 'date', filterValue: (r) => r.date },
  { key: 'qty', title: '日产量', num: true, filterType: 'num', filterValue: (r) => r.qty, sortValue: (r) => r.qty, text: (r) => intFmt(r.qty) },
  { key: 'rate', title: '合格率', num: true, filterType: 'num', filterValue: (r) => r.rate, sortValue: (r) => r.rate, text: (r) => (r.rate == null ? '—' : `${r.rate}%`) },
  { key: 'people', title: '投产人力', num: true, filterType: 'num' },
]

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  resetAll,
} = useTableHeaderFilter(() => shown.value, () => dailyCols, { defaultCompare: defaultDailyCompare })

function clearAllDailyFilters(): void {
  kw.value = ''
  resetAll()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜索日期 / 产量 / 合格率…',
  onUpdateSearch: (v: string) => { kw.value = v },
  cols: dailyCols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearAllDailyFilters,
})))

/** 当日明细 (只读): 计价组合 / 环节维度归集 (汇总单轨: 供应商维度拆分与家数已收) */
const daySum = computed(() => (dayPick.value ? daySummary(props.project, dayPick.value) : null))
function short(n: string): string {
  return n.length > 8 ? `${n.slice(0, 8)}…` : n
}

// ──── 抽屉内「数据类型·计价单位」明细表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳
// 面板级滚动; 原无分页迁后带统一分页 (批2 详情子表先例); 行集随 dayPick 换, 换日回第一页;
// 原表无空态行, 迁后得壳标准空态词面 (批3 客户列表先例) ────
type SupUnitRow = ReturnType<typeof daySummary>['supUnit'][number]
const sumPage = shallowRef(1)
const sumPageSize = shallowRef(20)
watch(dayPick, () => { sumPage.value = 1 })
const sumCols: OaCol<SupUnitRow>[] = [
  { key: 'key', title: '数据类型 · 计价单位' },
  { key: 'qty', title: '日产量', num: true, text: (x) => intFmt(x.qty) },
  { key: 'rate', title: '合格率', num: true, text: (x) => (x.rate == null ? '—' : `${x.rate}%`) },
]
</script>

<template>
  <!-- 一卡两段 (ListPane, 刀2c): 筛选迁入左侧 182px 筛选栏，hide-top-bar 隐藏旧顶部筛选行 -->
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="kw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:selected="selected"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜索日期 / 产量 / 合格率…"
      :cols="dailyCols"
      :rows="filteredRows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :default-compare="defaultDailyCompare"
      :row-key="(r: DailyRow) => r.date"
      :selectable="auth.hasPoint(PT['project.daily'])"
      empty-text="这个项目还没有日报"
      @reset="clearAllDailyFilters"
    >
      <!-- 批量删除 (选中条 #batch-actions, 刀2c): 勾 0 行时选中条整条不出现, 确认弹窗与删除逻辑留本页 -->
      <template #batch-actions>
        <button
          v-if="auth.hasPoint(PT['project.daily'])"
          class="btn danger"
          @click="delOpen = true"
        >
          <Trash2 class="h-[14px] w-[14px]" /> 删除
        </button>
      </template>
      <!-- 日期列: 点日期开当日明细抽屉 + 今天徽标 + 补填/修改带日期 (原形态原词面, 经面板把手转发 fill) -->
      <template #cell-date="{ row }">
        <button
          class="font-semibold text-accent hover:underline"
          @click="dayPick = row.date"
        >
          {{ row.date }}
        </button>
        <span
          v-if="row.date === today"
          class="badge up plain ml-1.5"
        >今天</span>
        <button
          v-if="auth.hasPoint(PT['project.daily'])"
          class="btn blue sm ml-1.5"
          @click="fill(row.date)"
        >
          补填 / 修改
        </button>
      </template>
    </ListPane>

    <!-- 当日明细(只读, BR-DR-5: 与今日日报同一口径、同一段代码) — 壳收编通用 Drawer (Z2f): 宽 820 / z-50 缺省 / 面板级滚动(壳原生) -->
    <Drawer
      v-if="daySum"
      :open="true"
      variant="dialog"
      :title="`日报明细 · ${dayPick}`"
      size="md"
      @close="dayPick = ''"
    >
      <template #subtitle>
        {{ project.name }}{{ dayPick === today ? ' · 今天' : '' }}
      </template>

      <div>
        <div class="mt-2 grid grid-cols-3 gap-6">
          <div>
            <div class="text-[11.5px] text-ink-3">
              日产量合计
            </div>
            <div class="mt-1 text-[22px] font-bold leading-[1.1] text-ink">
              {{ intFmt(daySum.total) }}
            </div>
            <div class="mt-1.5 text-[11.5px] text-ink-3">
              {{ daySum.rows.length }} 条日报
            </div>
          </div>
          <div>
            <div class="text-[11.5px] text-ink-3">
              合格率（按产量加权）
            </div>
            <div class="mt-1 text-[22px] font-bold leading-[1.1] text-ink">
              {{ daySum.rate == null ? '—' : daySum.rate }}<small
                v-if="daySum.rate != null"
                class="ml-[3px] text-[12.5px] font-semibold text-ink-3"
              >%</small>
            </div>
          </div>
          <div>
            <div class="text-[11.5px] text-ink-3">
              投产人力合计
            </div>
            <div class="mt-1 text-[22px] font-bold leading-[1.1] text-ink">
              {{ daySum.people }}
            </div>
          </div>
        </div>

        <OaTable
          v-model:page="sumPage"
          v-model:page-size="sumPageSize"
          :cap="false"
          class="mt-5"
          :cols="sumCols"
          :rows="daySum.supUnit"
          empty-text="这一天没有计价明细"
        />

        <div class="mt-5">
          <div class="text-[13px] font-bold text-ink">
            按环节（投产人力）
          </div>
          <div class="mt-3">
            <HBarList
              v-if="Object.keys(daySum.byStage).length"
              :rows="Object.entries(daySum.byStage).map(([k, v]) => ({ label: short(k), value: v }))"
              :fmt="(n) => `${n} 人`"
            />
            <div
              v-else
              class="text-[12.5px] text-ink-3"
            >
              还没有按环节的人力填报
            </div>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="flex items-center justify-between gap-4">
          <button
            class="btn"
            @click="dayPick = ''"
          >
            <X class="h-[14px] w-[14px]" /> 关闭
          </button>
        </div>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="delOpen"
      title="删除日报"
      :consequence="`将删除已勾选的 ${selected.length} 天日报，删除后不可恢复。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delOpen = false"
      @ok="confirmDelete"
    />
  </div>
</template>
