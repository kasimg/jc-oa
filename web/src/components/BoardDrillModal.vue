<script setup lang="ts">
// /board 下钻弹窗（F12，基准 sync-ref-board-drill-status/-supplier.png）：
// ① 项目列表弹窗 = 当前口径项目（全量/按 PM 过滤由父级给 rows），搜索+分页（TablePager），
//    行内「供应商」钮开 ②「供应商明细：{项目名}」二级弹窗（每条计价明细一行，行点击进供应商主档）。
// 2026-11-18 刀2c: 两表各 ListPane 化（一卡两段；手拼搜索行/手写「共 N 条」计数退役，归筛选签与
// 分页条单源；弹窗内表 maxHeight 模式 :cap="false" 透传，滚动归抽屉壳不挂视口帽）；自绘 #empty
// 图标壳删（留 empty-text 标准空态）；名称链接 ×2 退役改 :row-click 整行跳转（目标同原
// RouterLink；行内「供应商」钮 .stop 归 OaTable actions 内建）。
import { computed, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { boardSupRows, type BoardDrillRow, type BoardSupRow } from '@/data/boards'
import { PROJECTS, type Project, type ProjState } from '@/data/projects'
import {
  PROJECT_BADGE,
} from '@/biz/proj';
import { PROJECT_STATES } from '@/biz/state-texts.gen';
import { intFmt, money } from '@/utils/format'

const props = defineProps<{
  open: boolean
  title: string
  /** 副题尾段：全量=「点行进项目详情」，PM 过滤=项目经理名 */
  subTail: string
  from: string
  to: string
  rows: BoardDrillRow[]
}>()

const emit = defineEmits<{ close: [] }>()

// 整行跳转 (刀2c 名称链接退役): 目标同原 RouterLink, 弹窗态随页签 keep-alive 保留 (同 board 页 goProject)
const router = useRouter()
function goProject(id: string): void {
  void router.push(`/project/${id}`)
}
function goSup(id: string): void {
  void router.push(`/supplier/${id}`)
}

const search = shallowRef('')

// 列排序（F133：SRC Board.vue:245 只项目列 sortable + DataTable.vue:175 同 key 翻转/换列重置升序；
// 字符串 localeCompare zh —— SRC DataTable.vue:117-127 同式）
const sortKey = ref<'name' | null>(null)
const sortDir = ref(1)
function toggleSort(): void {
  if (sortKey.value === 'name') sortDir.value = -sortDir.value
  else { sortKey.value = 'name'; sortDir.value = 1 }
}

watch(() => props.open, (v) => {
  if (v) {
    search.value = ''
    page.value = 1
    sortKey.value = null
    sortDir.value = 1
    closeSup()
  }
})

// search-keys 收窄 ['name','id','pm']（SRC Board.vue:497；旧版连客户名一起搜是自造，F133 收窄）
const filtered = computed(() => {
  const k = search.value.trim()
  if (!k) return props.rows
  return props.rows.filter((r) => [r.name, r.code, r.pm].some((s) => s.includes(k)))
})

const sorted = computed(() => {
  if (sortKey.value !== 'name') return filtered.value
  const dir = sortDir.value
  return [...filtered.value].sort((a, b) => String(a.name).localeCompare(String(b.name), 'zh') * dir)
})

// 分页 (OaTable 内建切片, 刀4批B usePager 退位改具名 shallowRef 对, 批5 五处先例): 搜索变化回第一页
// (原 @input="reset" 语义); 行数缩水夹页归 OaTable 内建 (原 watch 越界回退随壳退役)
const page = shallowRef(1)
const pageSize = shallowRef(10)
watch(search, () => { page.value = 1 })

/** 清空 = 搜索词清空 (归 ListPane 极简顶栏「清空全部」钮) */
function clearFilter(): void {
  search.value = ''
}

/** 状态徽标: 试标中=灰点裸文本, 其余带底 badge（projects 列表同款） */
function stateBadge(s: string): string {
  return PROJECT_BADGE[s as ProjState] || ''
}

// ──── 两表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原自绘轻量表随壳统一 .tbl 形态
// (批5 board 先例); 项目列排序归表头 API (sortKey/sortDir 受控映射 asc/desc/'', 排序计算仍在本组件
// localeCompare zh 单源, F133 语义原样); 箭头字形 ▲/▼ → ↑/↓ 随全仓主形态统一 (刀3批1 判例);
// 「供应商」钮收编 actions (原 accent-soft 软底药丸 → 壳标准 btn blue sm 实底蓝, 行钮统一微差点名);
// 表头排序时 @sort 回抛仍走 toggleSort (name 单列, 忽略 key 与原点击语义一致);
// 刀2c: op 列空表头退役 (title 显式「操作」); 名称列链接退役 (cell 槽只留纯文本 + code 副行, 跳转归
// :row-click 整行) ────
type DrillSortDir = 'asc' | 'desc' | ''
const sortDirStr = computed<DrillSortDir>(() => (sortKey.value === 'name' ? (sortDir.value > 0 ? 'asc' : 'desc') : ''))

const drillCols: OaCol<BoardDrillRow>[] = [
  { key: 'name', title: '项目', sortable: true, strong: true },
  { key: 'cust', title: '客户', tdClass: 'text-ink-2', text: (r) => r.cust },
  { key: 'pm', title: '负责人', tdClass: 'text-ink-2', text: (r) => r.pm },
  { key: 'state', title: '状态' },
  { key: 'est', title: '预估量', num: true, text: (r) => intFmt(r.est) },
  { key: 'done', title: '执行完成量（分单位）', num: true, text: (r) => (r.doneUnits.length ? r.doneUnits.map((u) => `${u.unit} ${intFmt(u.done)}`).join(' · ') : '—') },
  { key: 'heads', title: '投入人力', num: true, text: (r) => intFmt(r.heads) },
  { key: 'op', title: '操作', width: 'w-[76px]', type: 'actions', acts: () => [{ k: 'sup', t: '供应商', icon: 'users' }] },
]

function onDrillAct(r: BoardDrillRow, k: string): void {
  if (k === 'sup') openSup(r)
}

// —— ② 供应商明细二级弹窗 ——
const supProj = ref<Project | null>(null)
const supRows = computed(() => (supProj.value ? boardSupRows(supProj.value) : []))
const supPage = shallowRef(1)
const supPageSize = shallowRef(20)
watch(supProj, () => { supPage.value = 1 })
const supCols: OaCol<BoardSupRow>[] = [
  { key: 'name', title: '供应商', strong: true },
  { key: 'type', title: '数据类型 · 计价单位', tdClass: 'text-ink-2', text: (r) => `${r.type} · ${r.unit}` },
  { key: 'stage', title: '执行环节', tdClass: 'text-ink-2', text: (r) => r.stage || '—' },
  { key: 'done', title: '已完成量', num: true, text: (r) => intFmt(r.done) },
  { key: 'ap', title: '应付金额', num: true, text: (r) => money(r.ap) },
]
function openSup(r: BoardDrillRow): void {
  supProj.value = PROJECTS.find((p) => p.id === r.id) ?? null
}
function closeSup(): void {
  supProj.value = null
}
</script>

<template>
  <!-- K8: 自绘居中壳收编 Drawer lg (面板级滚动随壳原生不造内滚层, 分页条随内容流) -->
  <Drawer
    :open="open"
    :title="title"
    size="lg"
    module="finance"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ rows.length }} 个项目 · {{ from }} ~ {{ to }} · {{ subTail }}
    </template>

    <!-- 一卡两段 (ListPane): 抽屉内下钻表维持 :header-filter="false" + 搜索框; 滚动归抽屉壳 -->
    <ListPane
      v-model:search="search"
      v-model:page="page"
      v-model:page-size="pageSize"
      class="mt-4"
      :header-filter="false"
      search-enabled
      search-placeholder="搜索…"
      :cap="false"
      :cols="drillCols"
      :rows="sorted"
      :row-key="(r: BoardDrillRow) => r.id"
      :sort-key="sortKey === 'name' ? 'name' : ''"
      :sort-dir="sortDirStr"
      :row-click="(r: BoardDrillRow) => goProject(r.id)"
      empty-text="没有符合条件的项目"
      @sort="toggleSort"
      @act="onDrillAct"
      @reset="clearFilter"
    >
      <!-- 名称列: 链接退役 (刀2c) 改整行点击进项目详情; 槽只留纯文本 (strong 归列配置) + code 副行 -->
      <template #cell-name="{ row }">
        {{ row.name }}
        <div class="text-[11.5px] font-normal leading-[1.5] text-ink-3">
          {{ row.code }}
        </div>
      </template>
      <template #cell-state="{ row }">
        <span
          v-if="row.state === PROJECT_STATES.trial"
          class="inline-flex items-center gap-[5px] text-[11.5px] text-ink-2"
        >
          <span class="h-[7px] w-[7px] rounded-full bg-ink-3" />
          {{ row.state }}
        </span>
        <span
          v-else
          class="badge"
          :class="stateBadge(row.state)"
        >
          {{ row.state }}
        </span>
      </template>
    </ListPane>

    <template #footer>
      <div class="flex items-center justify-between">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-4 w-4" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>

  <!-- ② 供应商明细二级抽屉 (Z4「富表格二级不合壳」翻案 K8 正式收编, zIndex z-[60] 叠层盖住主抽屉) -->
  <Drawer
    v-if="supProj"
    :open="true"
    :title="`供应商明细：${supProj.name}`"
    size="lg"
    module="finance"
    z-index="z-[var(--z-modal-popover)]"
    @close="closeSup"
  >
    <template #subtitle>
      共 {{ supProj.parties.length }} 家供应商 · {{ supRows.length }} 条计价明细
    </template>
    <!-- 无筛选签空档 (filters 缺省 [], 刀2c): 卡片直接从表格开始; 空态走 empty-text 标准词面
         (原 v-if 空文案块退役); 供应商名链接退役改整行点击进主档 (:row-click) -->
    <ListPane
      v-model:page="supPage"
      v-model:page-size="supPageSize"
      class="mt-4"
      :header-filter="false"
      :cap="false"
      :cols="supCols"
      :rows="supRows"
      :row-click="(r: BoardSupRow) => goSup(r.sup)"
      empty-text="这个项目还没有供应商"
    />

    <template #footer>
      <div class="flex items-center justify-between">
        <button
          class="btn"
          @click="closeSup"
        >
          <X class="h-4 w-4" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
