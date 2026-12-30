<script setup lang="ts">
// 招聘「候选人」页签 — GET /api/recruitment/funnel 漏斗计数卡(点选即按状态筛选) + /candidates 分页
// (渠道/职位/关键词筛选; 行显挂靠职位名, 建档/编辑弹窗职位下拉可空);
// 行内快捷入口 (V116 联动): 50 录用档出「Offer」钮 (预带候选开签发弹窗, 档位不符 REC-1071 原句上屏)、
// 终局档 32/43/54 出「入池」钮 (非终局由 REC-1081 拒, 前端只按档位显示、不预检判定);
// 流转弹窗 50→53 的已接受 Offer 前置闸 REC-1077 不做前端预检, 被拒原句经 submitWithToast 上屏。
// 写动作全走 coding-write-modal 壳 + submitWithToast, REC-1xxx 后端原句上屏 (data 层只抛异常)。
import { computed, ref, shallowRef } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import RecruitmentCandidateDrawer from '@/components/RecruitmentCandidateDrawer.vue'
import RecruitmentCandidateModal from '@/components/RecruitmentCandidateModal.vue'
import RecruitmentOfferModal from '@/components/RecruitmentOfferModal.vue'
import RecruitmentTalentpoolModal from '@/components/RecruitmentTalentpoolModal.vue'
import RecruitmentTransitionModal from '@/components/RecruitmentTransitionModal.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  POOLABLE_STAGES, REC_CANDIDATES, REC_CHANNELS, REC_FUNNEL, REC_JOB_OPTIONS, STAGE_OPTIONS, STAGES,
  allowedTargets, deleteRecruitmentCandidate, loadRecruitmentCandidates, queryCandidateFacets, stageBadge,
  type RecruitmentCandidateRow,
} from '@/data/recruitment'
import { submitWithToast, toast } from '@/stores/toast'

const keyword = ref('')

const candCols: OaCol<RecruitmentCandidateRow>[] = [
  { key: 'name', title: '姓名', strong: true, filterType: 'text' },
  { key: 'mobile', title: '手机号', filterType: 'text' },
  { key: 'intentPosition', title: '意向职位', filterType: 'text' },
  { key: 'positionName', title: '挂靠职位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'channelName', title: '渠道', text: (r) => r.channelName || '—', filterType: 'enum' },
  { key: 'status', title: '档位', type: 'badge', text: (r) => r.statusText, tone: (r) => stageBadge(r.status), filterType: 'enum' },
  { key: 'applyDate', title: '投递日期', text: (r) => r.applyDate || '—', filterType: 'date' },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-48',
    acts: (r) => [
      { k: 'detail', t: '详情', icon: 'eye' },
      // 状态机许可出边非空才出流转钮 (终局档 32/43/53/54 不可逆, 不出死钮)
      ...(allowedTargets(r.status).length ? ([{ k: 'transition', t: '流转状态', icon: 'branch' }] as OaRowAct[])  : []),
      // V116 快捷入口: 只按档位显示 (50 录用签 Offer; 32/43/54 入池), 判定以后端闸为准
      ...(r.status === STAGES.hired ? ([{ k: 'offer', t: 'Offer', icon: 'send' }] as OaRowAct[])  : []),
      ...(POOLABLE_STAGES.includes(r.status) ? ([{ k: 'pool', t: '入池', icon: 'userPlus' }] as OaRowAct[])  : []),
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const {
  page: candPage,
  pageSize: candSize,
  colFilters,
  sort,
  filterEpoch,
  visibleCols,
  conflictCols,
  facetLoader,
  resetAll,
  seedLabels,
} = useServerTableFilter<RecruitmentCandidateRow>({
  cols: () => candCols,
  total: () => REC_CANDIDATES.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  immediate: true,
  loadPage: async (q) => {
    await loadRecruitmentCandidates({
      status: '',
      channelId: '',
      positionId: '',
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    seedLabels('channelName', REC_CHANNELS.map((c) => [c.id, c.name] as const))
    seedLabels('positionName', REC_JOB_OPTIONS.map((j) => [j.positionId, j.title || j.positionName] as const))
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryCandidateFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取候选人失败，请重试', 'err')
  },
})
seedLabels('status', STAGE_OPTIONS.map((s) => [String(s.code), s.label] as const))

function onCandReset(): void {
  keyword.value = ''
  resetAll()
}

/** 漏斗八档计数卡: 档位恒全列出 (缺计数出 0), 点选即与列头 status 筛选双向同步 */
const funnelCards = computed(() => STAGE_OPTIONS.map((o) => ({
  code: o.code,
  label: o.label,
  count: REC_FUNNEL.stages.find((s) => s.status === o.code)?.count ?? 0,
})))

const activeStageCode = computed(() => {
  const f = colFilters.value.status
  if (!f || !Array.isArray(f.values) || f.values.length !== 1) return ''
  return f.values[0] ?? ''
})

function toggleStatusFilter(code: number): void {
  const codeStr = String(code)
  const next = { ...colFilters.value }
  if (activeStageCode.value === codeStr) delete next.status
  else next.status = { values: [codeStr] }
  colFilters.value = next
}

// 建档/编辑弹窗
const candModalOpen = shallowRef(false)
const editCandidate = ref<RecruitmentCandidateRow | null>(null)
function openCreateCandidate(): void {
  editCandidate.value = null
  candModalOpen.value = true
}
function openEditCandidate(row: RecruitmentCandidateRow): void {
  editCandidate.value = row
  candModalOpen.value = true
}

/** 面板动作把手 (筛选行右槽退役): 「候选人建档」钮住 recruitment 页 #tab-actions, 直调本面板 openCreateCandidate */
interface CandidateHandle { openCreate(): void }
defineExpose<CandidateHandle>({ openCreate: openCreateCandidate })

// 流转弹窗 (行状态许可出边非空才出钮; 过期行由后端 REC-1021/1022 拒并回原句;
// 40→50/43 的录用前置闸 REC-1066 与 50→53 的已接受 Offer 前置闸 REC-1077 都不前端预检 ——
// 被拒原句经 submitWithToast 上屏, 以后端为准)
const transOpen = shallowRef(false)
const transCandidate = ref<RecruitmentCandidateRow | null>(null)
function openTransition(row: RecruitmentCandidateRow): void {
  transCandidate.value = row
  transOpen.value = true
}

// 详情抽屉
const detailOpen = shallowRef(false)
const detailCandidate = ref<RecruitmentCandidateRow | null>(null)
function openDetail(row: RecruitmentCandidateRow): void {
  detailCandidate.value = row
  detailOpen.value = true
}

// 删除候选人
const delCandTarget = ref<RecruitmentCandidateRow | null>(null)
const delCandBusy = shallowRef(false)
async function confirmDeleteCandidate(): Promise<void> {
  const row = delCandTarget.value
  if (!row || delCandBusy.value) return
  delCandBusy.value = true
  if (await submitWithToast(() => deleteRecruitmentCandidate(row.id), '候选人已删除')) {
    delCandTarget.value = null
  }
  delCandBusy.value = false
}

// V116 快捷入口: 录用档行开签发弹窗 (预带候选), 终局档行开入池弹窗 (预带候选);
// 弹窗本体与 Offer/人才库页签同款复用, 只多传 presetCandidate
const offerQuickOpen = shallowRef(false)
const offerQuickPreset = ref<RecruitmentCandidateRow | null>(null)
function openQuickOffer(row: RecruitmentCandidateRow): void {
  offerQuickPreset.value = row
  offerQuickOpen.value = true
}

const poolQuickOpen = shallowRef(false)
const poolQuickPreset = ref<RecruitmentCandidateRow | null>(null)
function openQuickPool(row: RecruitmentCandidateRow): void {
  poolQuickPreset.value = row
  poolQuickOpen.value = true
}

// ──── 候选人列表 (OaTable 统一壳, 列表控件统一刀2批3: 服务端分页区内滚;
// 行钮 6 个条件出列超三收更多: 详情/流转状态常显位, Offer/入池/编辑/删除进菜单) ────

function candIdOf(r: RecruitmentCandidateRow): string {
  return r.id
}

function onCandAct(row: RecruitmentCandidateRow, key: string): void {
  if (key === 'detail') openDetail(row)
  else if (key === 'transition') openTransition(row)
  else if (key === 'offer') openQuickOffer(row)
  else if (key === 'pool') openQuickPool(row)
  else if (key === 'edit') openEditCandidate(row)
  else if (key === 'del') delCandTarget.value = row
}
</script>

<template>
  <div class="flex min-h-0 flex-col gap-4">
    <!-- 漏斗计数卡 (点选即筛选) + 三组合计条 -->
    <section class="card p-4">
      <div class="grid grid-cols-4 gap-2 xl:grid-cols-8">
        <button
          v-for="c in funnelCards"
          :key="c.code"
          class="rounded-[10px] border px-3 py-2.5 text-left transition-colors"
          :class="activeStageCode === String(c.code)
            ? 'border-accent bg-accent-soft'
            : 'border-line bg-panel hover:border-accent/50'"
          :title="activeStageCode === String(c.code) ? '再次点击取消状态筛选' : `按「${c.label}」筛选候选人`"
          @click="toggleStatusFilter(c.code)"
        >
          <div class="text-[11.5px] text-ink-3">
            {{ c.label }}
          </div>
          <div class="mt-0.5 text-[17px] font-bold text-ink">
            {{ c.count }}
          </div>
        </button>
      </div>
      <p class="mt-2.5 flex flex-wrap gap-x-4 gap-y-1 text-[12px] text-ink-3">
        <!-- 三组合计为展示口径 (后端漏斗端点直给); 筛选按单档走, 组合不接筛选 (candidates 端点只吃单 status) -->
        <span>招聘中 {{ REC_FUNNEL.recruitingTotal }}</span>
        <span>已入职 {{ REC_FUNNEL.employedTotal }}</span>
        <span>已淘汰 {{ REC_FUNNEL.eliminatedTotal }}</span>
        <span>候选人总数 {{ REC_FUNNEL.candidateTotal }}</span>
      </p>
    </section>

    <!-- 候选人列表 (表头筛选与漏斗卡双向同步) -->
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="candPage"
      v-model:page-size="candSize"
      header-filter
      search-enabled
      search-placeholder="搜索姓名 / 手机号"
      :cols="visibleCols"
      :rows="REC_CANDIDATES.rows"
      :total="REC_CANDIDATES.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="candIdOf"
      empty-text="该筛选下暂无候选人"
      @reset="onCandReset"
      @act="onCandAct"
    />

    <!-- 弹窗 / 抽屉 / 确认 -->
    <RecruitmentCandidateModal
      v-model:open="candModalOpen"
      :edit-row="editCandidate"
    />
    <RecruitmentTransitionModal
      v-model:open="transOpen"
      :candidate="transCandidate"
    />
    <RecruitmentCandidateDrawer
      v-model:open="detailOpen"
      :candidate="detailCandidate"
    />
    <RecruitmentOfferModal
      v-model:open="offerQuickOpen"
      :preset-candidate="offerQuickPreset"
    />
    <RecruitmentTalentpoolModal
      v-model:open="poolQuickOpen"
      :preset-candidate="poolQuickPreset"
    />

    <ConfirmBox
      v-if="delCandTarget"
      title="删除候选人"
      :consequence="`将删除候选人「${delCandTarget.name}」（${delCandTarget.mobile}）。`"
      ok-text="确认删除"
      :busy="delCandBusy"
      @close="delCandTarget = null"
      @ok="confirmDeleteCandidate"
    />
  </div>
</template>
