<script setup lang="ts">
// 招聘「Offer」页签 — GET /api/recruitment/offers 分页 (状态/关键词筛选) + 行内动作按状态机许可动态出:
//   待发 → 编辑 / 发送 / 撤回;  已发待接受 → 接受 / 拒绝 / 撤回;  终局三档不出动作钮 (REC-1076 同口径)。
// 行状态可能已过期 (别人先动了), 过期行提交被拒时后端原句经 submitWithToast 上屏, 前端不预检。
// 「详情」复用候选人详情抽屉 (已加 Offer 历史段, 数据源 /candidate-offers 反查该候选全部签发时序)。
// 写弹窗全走 coding-write-modal 壳 (签发/编辑 = RecruitmentOfferModal, 回执 = RecruitmentOfferReplyModal,
// 撤回为无参数动作走 ConfirmBox, 失败确认框留在原地供读拒因原句)。
import { ref, shallowRef } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import RecruitmentCandidateDrawer from '@/components/RecruitmentCandidateDrawer.vue'
import RecruitmentOfferModal from '@/components/RecruitmentOfferModal.vue'
import RecruitmentOfferReplyModal from '@/components/RecruitmentOfferReplyModal.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  OFFER_STATUSES, OFFER_STATUS_OPTIONS, REC_OFFERS, loadRecruitmentOffers, offerStatusBadge,
  queryOfferFacets, sendRecruitmentOffer, withdrawRecruitmentOffer,
  type RecruitmentCandidateRow, type RecruitmentOfferRow,
} from '@/data/recruitment'
import { submitWithToast, toast } from '@/stores/toast'

const keyword = ref('')

const offerCols: OaCol<RecruitmentOfferRow>[] = [
  { key: 'candidateName', title: '候选人', strong: true, filterType: 'text' },
  { key: 'salary', title: '薪资', tip: (r) => r.remark, filterType: 'num' },
  { key: 'entryDate', title: '预计入职日', text: (r) => r.entryDate || '—', filterType: 'date' },
  { key: 'validUntil', title: '有效期截止', text: (r) => r.validUntil || '—', filterType: 'date' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.statusText, tone: (r) => offerStatusBadge(r.status), tip: (r) => r.opinion, filterType: 'enum' },
  { key: 'sentAt', title: '发出时间', text: (r) => r.sentAt || '—', filterType: 'date' },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-48',
    acts: (r) => [
      ...(r.status === OFFER_STATUSES.pending ? ([{ k: 'send', t: '发送', icon: 'send' }, { k: 'edit', t: '编辑' }] as OaRowAct[])  : []),
      ...(r.status === OFFER_STATUSES.sent ? ([{ k: 'accept', t: '接受', icon: 'check' }, { k: 'decline', t: '拒绝', danger: true }] as OaRowAct[])  : []),
      ...(r.status === OFFER_STATUSES.pending || r.status === OFFER_STATUSES.sent ? ([{ k: 'withdraw', t: '撤回', icon: 'undo' }] as OaRowAct[])  : []),
      { k: 'detail', t: '详情', icon: 'eye' },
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
} = useServerTableFilter<RecruitmentOfferRow>({
  cols: () => offerCols,
  total: () => REC_OFFERS.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  immediate: true,
  loadPage: async (q) => {
    await loadRecruitmentOffers({
      status: '',
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryOfferFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取 Offer 列表失败，请重试', 'err')
  },
})
seedLabels('status', OFFER_STATUS_OPTIONS.map((s) => [String(s.code), s.label] as const))

function clearFilters(): void {
  keyword.value = ''
  resetAll()
}

// 签发/编辑弹窗
const modalOpen = shallowRef(false)
const editOffer = ref<RecruitmentOfferRow | null>(null)
function openCreate(): void {
  editOffer.value = null
  modalOpen.value = true
}
/** 面板动作把手 (筛选卡业务钮退役): 「签发 Offer」钮住 recruitment 页 #tab-actions, 直调本面板 openCreate */
interface OfferHandle { openCreate(): void }
defineExpose<OfferHandle>({ openCreate })
function openEdit(row: RecruitmentOfferRow): void {
  editOffer.value = row
  modalOpen.value = true
}

// 回执弹窗 (accept / decline 共用)
const replyOpen = shallowRef(false)
const replyOffer = ref<RecruitmentOfferRow | null>(null)
const replyAccept = ref(true)
function openReply(row: RecruitmentOfferRow, accept: boolean): void {
  replyOffer.value = row
  replyAccept.value = accept
  replyOpen.value = true
}

// 发送 (无参数动作, 行内即时反馈走 submitWithToast)
const sendBusy = shallowRef(false)
async function sendOffer(row: RecruitmentOfferRow): Promise<void> {
  if (sendBusy.value) return
  sendBusy.value = true
  await submitWithToast(() => sendRecruitmentOffer(row.id), `Offer 已发给 ${row.candidateName}`)
  sendBusy.value = false
}

// 撤回确认 (终局态/过期行被拒 REC-1076: 确认框留在原地供读拒因原句)
const withdrawTarget = ref<RecruitmentOfferRow | null>(null)
const withdrawBusy = shallowRef(false)
async function confirmWithdraw(): Promise<void> {
  const row = withdrawTarget.value
  if (!row || withdrawBusy.value) return
  withdrawBusy.value = true
  if (await submitWithToast(() => withdrawRecruitmentOffer(row.id), 'Offer 已撤回')) {
    withdrawTarget.value = null
  }
  withdrawBusy.value = false
}

// 候选人详情抽屉 (Offer 历史反查; 从 offer 行拼一枚窄候选行, 抽屉按 id 现拉全量详情)
const detailOpen = shallowRef(false)
const detailCandidate = ref<RecruitmentCandidateRow | null>(null)
function openDetail(row: RecruitmentOfferRow): void {
  detailCandidate.value = {
    id: row.candidateId,
    name: row.candidateName,
    mobile: '',
    intentPosition: '',
    positionId: '',
    positionName: '',
    channelId: '',
    channelName: '',
    status: 0,
    statusText: '',
    remark: '',
    applyDate: '',
    createdAt: '',
  }
  detailOpen.value = true
}

// ──── Offer 列表 (OaTable 统一壳, 列表控件统一刀2批3: 服务端分页区内滚;
// 动作按状态机许可动态出, 待发/已发行最多 4 钮超三收更多, 终局定格只剩详情) ────

function offerIdOf(r: RecruitmentOfferRow): string {
  return r.id
}

function onOfferAct(row: RecruitmentOfferRow, key: string): void {
  if (key === 'send') void sendOffer(row)
  else if (key === 'edit') openEdit(row)
  else if (key === 'accept') openReply(row, true)
  else if (key === 'decline') openReply(row, false)
  else if (key === 'withdraw') withdrawTarget.value = row
  else if (key === 'detail') openDetail(row)
}
</script>

<template>
  <div class="flex min-h-0 flex-col gap-4">
    <!-- 列表签 (ListPane 一卡两段): 筛选条 + 表格同卡; 查询/清空内建, 「签发 Offer」上提页头签槽 -->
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
      :rows="REC_OFFERS.rows"
      :total="REC_OFFERS.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="offerIdOf"
      empty-text="该筛选下暂无 Offer"
      @reset="clearFilters"
      @act="onOfferAct"
    >
      <template #cell-candidateName="{ row }">
        {{ row.candidateName || '—' }}
        <span
          v-if="row.positionName"
          class="ml-1 font-normal text-ink-3"
        >· {{ row.positionName }}</span>
      </template>
      <template #cell-salary="{ row }">
        {{ row.salaryText }}
        <span
          v-if="row.salaryAmount"
          class="text-ink-3"
        >（{{ row.salaryAmount }}）</span>
      </template>
    </ListPane>

    <!-- 弹窗 / 抽屉 / 确认 -->
    <RecruitmentOfferModal
      v-model:open="modalOpen"
      :edit-row="editOffer"
    />
    <RecruitmentOfferReplyModal
      v-model:open="replyOpen"
      :offer="replyOffer"
      :accept="replyAccept"
    />
    <RecruitmentCandidateDrawer
      v-model:open="detailOpen"
      :candidate="detailCandidate"
    />
    <ConfirmBox
      v-if="withdrawTarget"
      title="撤回 Offer"
      :consequence="`将撤回 ${withdrawTarget.candidateName} 的 Offer（${withdrawTarget.salaryText}）。撤回后该 Offer 定格不可恢复。`"
      ok-text="确认撤回"
      :busy="withdrawBusy"
      @close="withdrawTarget = null"
      @ok="confirmWithdraw"
    />
  </div>
</template>
