<script setup lang="ts">
// 招聘「人才库」页签 — GET /api/recruitment/talentpools 分页 (tag 标签等值包含筛 + keyword 姓名/手机模糊)
// 行内动作: 编辑 (标签/备注整新, add/update 弹窗合一复用)、详情 (池位 + 原档案 + 漏斗轨迹只读引用)、出池 (确认框)。
// 入池档位闸 (REC-1081) 与一人一池位 (REC-1082) 不前端预检 —— 列表行过期或被拒时后端原句经 submitWithToast 上屏;
// 出池为软删, 档案与轨迹原样保留、之后可再入池, 被拒 REC-1080 时确认框留在原地读原句。
import { computed, ref, shallowRef } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import RecruitmentTalentpoolDrawer from '@/components/RecruitmentTalentpoolDrawer.vue'
import RecruitmentTalentpoolModal from '@/components/RecruitmentTalentpoolModal.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  REC_TALENTPOOLS, STAGE_OPTIONS, loadRecruitmentTalentpools, queryTalentpoolFacets,
  removeRecruitmentTalentpool, stageBadge,
  type RecruitmentTalentpoolRow,
} from '@/data/recruitment'
import { submitWithToast, toast } from '@/stores/toast'

const keyword = ref('')

const poolCols: OaCol<RecruitmentTalentpoolRow>[] = [
  { key: 'candidateName', title: '候选人', strong: true, filterType: 'text' },
  { key: 'status', title: '入池时档位', type: 'badge', text: (r) => r.statusText || '—', tone: (r) => stageBadge(r.status), filterType: 'enum' },
  { key: 'tags', title: '标签', filterType: 'enum' },
  { key: 'remark', title: '入池备注', text: (r) => r.remark || '—', tdClass: 'max-w-[220px] truncate', tip: (r) => r.remark, filterType: 'text' },
  { key: 'joinedAt', title: '入池时间', text: (r) => r.joinedAt || '—', filterType: 'date' },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-40',
    acts: () => [
      { k: 'detail', t: '详情', icon: 'eye' },
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'out', t: '出池', icon: 'userMinus', danger: true },
    ],
  },
]

const {
  page,
  pageSize,
  colFilters,
  sort,
  filterEpoch,
  visibleCols,
  conflictCols,
  facetLoader,
  resetAll,
  seedLabels,
} = useServerTableFilter<RecruitmentTalentpoolRow>({
  cols: () => poolCols,
  total: () => REC_TALENTPOOLS.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  immediate: true,
  loadPage: async (q) => {
    await loadRecruitmentTalentpools({
      tag: '',
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryTalentpoolFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取人才库失败，请重试', 'err')
  },
})
seedLabels('status', STAGE_OPTIONS.map((s) => [String(s.code), s.label] as const))

function clearFilter(): void {
  keyword.value = ''
  resetAll()
}

const activeTags = computed<string[]>(() => {
  const f = colFilters.value.tags
  if (!f || !Array.isArray(f.values)) return []
  return f.values
})

/** 点行内标签 chip = 与列头 tags 筛选双向同步 */
function toggleTagFilter(tag: string): void {
  const next = { ...colFilters.value }
  if (activeTags.value.length === 1 && activeTags.value[0] === tag) delete next.tags
  else next.tags = { values: [tag] }
  colFilters.value = next
}

// 入池 / 整新弹窗 (add 与 update 共用一份壳, editRow 判模式)
const modalOpen = shallowRef(false)
const editPool = ref<RecruitmentTalentpoolRow | null>(null)
function openCreate(): void {
  editPool.value = null
  modalOpen.value = true
}
function openEdit(row: RecruitmentTalentpoolRow): void {
  editPool.value = row
  modalOpen.value = true
}

/** 面板动作把手 (筛选行右槽退役): 「候选人入池」钮住 recruitment 页 #tab-actions, 直调本面板 openCreate */
interface TalentpoolHandle { openCreate(): void }
defineExpose<TalentpoolHandle>({ openCreate })

// 详情抽屉
const detailOpen = shallowRef(false)
const detailPool = ref<RecruitmentTalentpoolRow | null>(null)
function openDetail(row: RecruitmentTalentpoolRow): void {
  detailPool.value = row
  detailOpen.value = true
}

// 出池确认
const removeTarget = ref<RecruitmentTalentpoolRow | null>(null)
const removeBusy = shallowRef(false)
async function confirmRemove(): Promise<void> {
  const row = removeTarget.value
  if (!row || removeBusy.value) return
  removeBusy.value = true
  if (await submitWithToast(() => removeRecruitmentTalentpool(row.id), '候选人已出池')) {
    removeTarget.value = null
  }
  removeBusy.value = false
}

// ──── 人才库列表 (OaTable 统一壳, 列表控件统一刀2批3: 服务端分页区内滚;
// 标签 chip 列走 cell 槽保点击筛选, 备注 truncate 走 tdClass + 悬浮 tip) ────

function poolIdOf(r: RecruitmentTalentpoolRow): string {
  return r.id
}

function onPoolAct(row: RecruitmentTalentpoolRow, key: string): void {
  if (key === 'detail') openDetail(row)
  else if (key === 'edit') openEdit(row)
  else if (key === 'out') removeTarget.value = row
}
</script>

<template>
  <div class="flex min-h-0 flex-col gap-4">
    <!-- 列表签 (样式组件统一刀3): 筛选条 + 表格同卡; 查询/清空内建, 防抖落值即查 -->
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      search-enabled
      search-placeholder="搜索候选人姓名 / 手机号"
      :cols="visibleCols"
      :rows="REC_TALENTPOOLS.rows"
      :total="REC_TALENTPOOLS.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="poolIdOf"
      empty-text="该筛选下暂无池内候选人"
      @reset="clearFilter"
      @act="onPoolAct"
    >
      <template #cell-candidateName="{ row }">
        {{ row.candidateName || '—' }}
        <span
          v-if="row.mobile"
          class="ml-1 font-normal text-ink-3"
        >{{ row.mobile }}</span>
      </template>
      <template #cell-tags="{ row }">
        <div
          v-if="row.tags.length"
          class="flex flex-wrap gap-1"
        >
          <button
            v-for="t in row.tags"
            :key="t"
            class="tag-chip"
            :class="activeTags.includes(t) ? 'derived' : ''"
            :title="activeTags.includes(t) ? '再次点击取消标签筛选' : `按标签「${t}」筛选`"
            @click="toggleTagFilter(t)"
          >
            {{ t }}
          </button>
        </div>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
    </ListPane>

    <!-- 弹窗 / 抽屉 / 确认 -->
    <RecruitmentTalentpoolModal
      v-model:open="modalOpen"
      :edit-row="editPool"
    />
    <RecruitmentTalentpoolDrawer
      v-model:open="detailOpen"
      :pool="detailPool"
    />
    <ConfirmBox
      v-if="removeTarget"
      title="候选人出池"
      :consequence="`将把「${removeTarget.candidateName}」移出人才库，标签与整新备注随池位作废。`"
      ok-text="确认出池"
      :busy="removeBusy"
      @close="removeTarget = null"
      @ok="confirmRemove"
    />
  </div>
</template>
