<script setup lang="ts">
// 招聘管理 /recruitment — 六页签壳 (契约照 server com.jc.oa.hros.recruitment V116 深化后实装)
// 「候选人」段拆在 CandidateTab.vue (漏斗计数卡 + 分页 + 流转/建档/详情 + V116 快捷入口);
// 「招聘职位」吃 GET /recruitment/jobs 分页 (appliedCount 聚合 + 在招 toggle + 删除守卫 REC-1054);
// 「面试安排」吃 GET /recruitment/interviews?scope=today|upcoming|all (待面唯一可变窗口 REC-1065);
// 「Offer」段拆在 OfferTab.vue (V116: /offers 分页 + 状态机动作 + 签发弹窗, REC-1070~1077 原句上屏);
// 「人才库」段拆在 TalentpoolTab.vue (V116: /talentpools 分页 + 标签整新 + 出池, REC-1080~1083 原句上屏);
// 「渠道」吃 GET /recruitment/channels 全量(含挂档数) + save/delete。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast, REC-1xxx 后端原句上屏
// (data 层只抛异常, 视图不手写 try/catch toast); 按钮不做前端权限显隐 (红线 G 划界, 照 org/personnel/approval/attendance)。
import { computed, onMounted, ref, shallowRef, watch, type Component } from 'vue'
import {
  Briefcase,
  CalendarClock,
  FileBadge2,
  FolderHeart,
  Megaphone,
  Plus,
  Users,
} from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import RecruitmentChannelModal from '@/components/RecruitmentChannelModal.vue'
import RecruitmentJobModal from '@/components/RecruitmentJobModal.vue'
import RecruitmentInterviewModal from '@/components/RecruitmentInterviewModal.vue'
import RecruitmentInterviewResultModal from '@/components/RecruitmentInterviewResultModal.vue'
import CandidateTab from './CandidateTab.vue'
import OfferTab from './OfferTab.vue'
import TalentpoolTab from './TalentpoolTab.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  INTERVIEW_SCOPES, INTERVIEW_STATUSES, INTERVIEW_WAY_OPTIONS, REC_CHANNELS, REC_INTERVIEWS, REC_JOBS,
  deleteRecruitmentChannel, deleteRecruitmentJob, ensureRecruitmentBoot, interviewStatusBadge,
  loadRecruitmentChannels, loadRecruitmentInterviews, loadRecruitmentJobs,
  queryInterviewFacets, queryJobFacets, toggleRecruitmentJob,
  type RecruitmentChannelRow, type RecruitmentInterviewRow, type RecruitmentJobRow,
} from '@/data/recruitment'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { toggleBadge } from '@/data/leave'
import { submitWithToast, toast } from '@/stores/toast'

const TABS = [
  { key: 'candidate', label: '候选人' },
  { key: 'job', label: '招聘职位' },
  { key: 'interview', label: '面试安排' },
  { key: 'offer', label: 'Offer' },
  { key: 'pool', label: '人才库' },
  { key: 'channel', label: '渠道' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = shallowRef<TabKey>('candidate')

onMounted(() => {
  void ensureRecruitmentBoot()
})

/** 子页签组件 (候选人/Offer/人才库) 重挂键: 露面刷新时翻一位, 面板随 :key 重挂 → 自拉最新 (考勤月报 epoch 同款) */
const panelEpoch = ref(0)

/** 人才库面板把手 (筛选行右槽退役): 「候选人入池」钮住页头 #tab-actions (tab=pool 时渲染), 直调面板 openCreate */
interface TalentpoolHandle { openCreate(): void }
const poolTab = shallowRef<TalentpoolHandle | null>(null)

/** 候选人面板把手 (样式漏网清剿刀A): 「候选人建档」钮住页头 #tab-actions (tab=candidate 时渲染), 直调面板 openCreate */
interface CandidateHandle { openCreate(): void }
const candidateTab = shallowRef<CandidateHandle | null>(null)

/** Offer 面板把手 (样式漏网清剿刀A): 「签发 Offer」钮住页头 #tab-actions (tab=offer 时渲染), 直调面板 openCreate */
interface OfferHandle { openCreate(): void }
const offerTab = shallowRef<OfferHandle | null>(null)

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 渠道+漏斗+候选人首屏一把灌), 这里跳过首挂; 再露面按当前页签最小化重拉 —— 职位/面试按现筛选
// 重查, 渠道台账现拉, 候选人/Offer/人才库翻 epoch 重挂自拉 (切签惰性首拉口径不变)
let recruitSeen = false
useKeepAliveRefresh(() => {
  if (!recruitSeen) {
    recruitSeen = true
    return
  }
  void ensureRecruitmentBoot()
  if (tab.value === 'job') void runJobQuery()
  else if (tab.value === 'interview') void runInterviewQuery()
  else if (tab.value === 'channel') void loadRecruitmentChannels()
  else panelEpoch.value++
})

// ──── 页签 2: 招聘职位 (分页含 appliedCount 聚合; toggle 启停; delete 守卫 REC-1054) ────

const jobKeyword = ref('')
const jobsLoaded = shallowRef(false)
const jobToggleBusy = shallowRef(false)

const jobCols: OaCol<RecruitmentJobRow>[] = [
  { key: 'title', title: '对外职位', strong: true, text: (r) => r.title || r.positionName, filterType: 'text' },
  { key: 'positionName', title: '岗位', filterType: 'enum' },
  { key: 'recruiting', title: '招聘状态', type: 'badge', text: (r) => (r.recruiting ? '招聘中' : '停止招聘'), tone: (r) => toggleBadge(r.recruiting), filterType: 'enum' },
  { key: 'headcount', title: '招聘人数', filterType: 'num' },
  { key: 'appliedCount', title: '已投递', filterType: 'num' },
  { key: 'channels', title: '投放渠道', text: (r) => jobChannelNames(r.channelIds), filterable: false, sortable: false },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-44',
    acts: (r) => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'toggle', t: r.recruiting ? '停招' : '开始招聘', icon: r.recruiting ? 'lock' : 'play', disabled: jobToggleBusy.value },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const {
  page: jobPage,
  pageSize: jobSize,
  colFilters: jobColFilters,
  sort: jobSort,
  filterEpoch: jobFilterEpoch,
  visibleCols: jobVisibleCols,
  conflictCols: jobConflictCols,
  facetLoader: jobFacetLoader,
  reload: runJobQuery,
  resetAll: resetJobFilters,
  seedLabels: seedJobLabels,
} = useServerTableFilter<RecruitmentJobRow>({
  cols: () => jobCols,
  total: () => REC_JOBS.total,
  topFilterKey: () => jobKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await loadRecruitmentJobs({
      recruiting: '',
      keyword: jobKeyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    jobsLoaded.value = true
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryJobFacets({ keyword: jobKeyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取招聘职位失败，请重试', 'err')
  },
})
seedJobLabels('recruiting', [['true', '招聘中'], ['false', '停止招聘']])

function clearJobFilters(): void {
  jobKeyword.value = ''
  resetJobFilters()
}

/** 渠道 id 快照 → 名称串 (职位行 channelIds 是本域渠道 JSONB 快照, 名字吃 REC_CHANNELS 现份) */
function jobChannelNames(channelIds: string[]): string {
  const names = channelIds
    .map((id) => REC_CHANNELS.find((c) => c.id === id)?.name)
    .filter((n): n is string => Boolean(n))
  return names.length ? names.join('、') : '—'
}

const jobModalOpen = shallowRef(false)
const editJob = ref<RecruitmentJobRow | null>(null)
function openCreateJob(): void {
  editJob.value = null
  jobModalOpen.value = true
}
function openEditJob(row: RecruitmentJobRow): void {
  editJob.value = row
  jobModalOpen.value = true
}

/** 在招开关翻转: 行内徽标即时回显 (toggle 后 data 层重拉分页), 刻意静默不弹回执 (红线 F2 空串豁免) */
async function toggleJob(row: RecruitmentJobRow): Promise<void> {
  if (jobToggleBusy.value) return
  jobToggleBusy.value = true
  await submitWithToast(() => toggleRecruitmentJob(row.id), '')
  jobToggleBusy.value = false
}

const delJobTarget = ref<RecruitmentJobRow | null>(null)
const delJobBusy = shallowRef(false)
async function confirmDeleteJob(): Promise<void> {
  const row = delJobTarget.value
  if (!row || delJobBusy.value) return
  delJobBusy.value = true
  // 仍有候选人投递记录被拒 REC-1054: submitWithToast 回 false, 确认框留在原地供读拒因原句
  if (await submitWithToast(() => deleteRecruitmentJob(row.id), '招聘职位已删除')) {
    delJobTarget.value = null
  }
  delJobBusy.value = false
}

// ──── 页签 3: 面试安排 (scope 三档 + 分页; 待面行出「登记结果/改档期」钮) ────

const interviewScope = ref('upcoming')
const interviewKeyword = ref('')
const interviewsLoaded = shallowRef(false)

const interviewCols: OaCol<RecruitmentInterviewRow>[] = [
  { key: 'candidateName', title: '候选人', strong: true, filterType: 'text' },
  { key: 'interviewAt', title: '面试时间', filterType: 'date' },
  { key: 'way', title: '形式', text: (r) => r.wayText || '—', filterType: 'enum' },
  { key: 'place', title: '地点/链接', text: (r) => r.place || '—', filterType: 'text' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.statusText, tone: (r) => interviewStatusBadge(r.status), tip: (r) => r.opinion || r.remark, filterType: 'enum' },
  { key: 'op', title: '操作', type: 'actions', width: 'w-44' },
]

const {
  page: interviewPage,
  pageSize: interviewSize,
  colFilters: interviewColFilters,
  sort: interviewSort,
  filterEpoch: interviewFilterEpoch,
  visibleCols: interviewVisibleCols,
  conflictCols: interviewConflictCols,
  facetLoader: interviewFacetLoader,
  reload: runInterviewQuery,
  resetAll: resetInterviewFilters,
  seedLabels: seedInterviewLabels,
} = useServerTableFilter<RecruitmentInterviewRow>({
  cols: () => interviewCols,
  total: () => REC_INTERVIEWS.total,
  topFilterKey: () => [interviewScope.value, interviewKeyword.value],
  initialPageSize: 20,
  loadPage: async (q) => {
    await loadRecruitmentInterviews({
      scope: interviewScope.value,
      status: '',
      keyword: interviewKeyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    interviewsLoaded.value = true
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryInterviewFacets({ scope: interviewScope.value, keyword: interviewKeyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取面试安排失败，请重试', 'err')
  },
})
seedInterviewLabels('way', INTERVIEW_WAY_OPTIONS.map((w) => [String(w.code), w.label] as const))
seedInterviewLabels('status', [
  ['1', '待面试'], ['2', '已完成'], ['3', '爽约'], ['4', '已取消'],
])

function clearInterviewFilters(): void {
  interviewScope.value = 'upcoming'
  interviewKeyword.value = ''
  resetInterviewFilters()
}

const interviewModalOpen = shallowRef(false)
const editInterview = ref<RecruitmentInterviewRow | null>(null)
function openCreateInterview(): void {
  editInterview.value = null
  interviewModalOpen.value = true
}
function openRescheduleInterview(row: RecruitmentInterviewRow): void {
  editInterview.value = row
  interviewModalOpen.value = true
}

const resultModalOpen = shallowRef(false)
const resultInterview = ref<RecruitmentInterviewRow | null>(null)
function openResult(row: RecruitmentInterviewRow): void {
  resultInterview.value = row
  resultModalOpen.value = true
}

// 切页签时惰性首拉 (职位/面试页签的数据不在 boot 里, 首次进入才要;
// Offer/人才库/候选人页签各自组件内 onMounted 首拉, 不在这层掺和)
watch(tab, (t) => {
  if (t === 'job' && !jobsLoaded.value) void runJobQuery()
  if (t === 'interview' && !interviewsLoaded.value) void runInterviewQuery()
})

// ──── 页签 6: 渠道 (全量列表含挂档数, 非分页照后端 limit 口径) ────

const channelModalOpen = shallowRef(false)
const editChannel = ref<RecruitmentChannelRow | null>(null)
function openCreateChannel(): void {
  editChannel.value = null
  channelModalOpen.value = true
}
function openEditChannel(row: RecruitmentChannelRow): void {
  editChannel.value = row
  channelModalOpen.value = true
}

const delChanTarget = ref<RecruitmentChannelRow | null>(null)
const delChanBusy = shallowRef(false)
async function confirmDeleteChannel(): Promise<void> {
  const row = delChanTarget.value
  if (!row || delChanBusy.value) return
  delChanBusy.value = true
  // 仍有候选人挂档被拒 REC-1030: submitWithToast 回 false, 确认框留在原地供读拒因原句
  if (await submitWithToast(() => deleteRecruitmentChannel(row.id), '招聘渠道已删除')) {
    delChanTarget.value = null
  }
  delChanBusy.value = false
}

// ──── 三签列表 (OaTable 统一壳, 列表控件统一刀2批3): 职位/面试服务端分页区内滚,
// 渠道全量台账迁后统一带 [10,20,50] 前端切片分页 ────

const channelPage = shallowRef(1)
const channelSize = shallowRef(20)

function recIdOf(r: { id: string }): string {
  return r.id
}

function onJobAct(row: RecruitmentJobRow, key: string): void {
  if (key === 'edit') openEditJob(row)
  else if (key === 'toggle') void toggleJob(row)
  else if (key === 'del') delJobTarget.value = row
}

function onInterviewAct(row: RecruitmentInterviewRow, key: string): void {
  if (key === 'result') openResult(row)
  else if (key === 'reschedule') openRescheduleInterview(row)
}

const channelCols: OaCol<RecruitmentChannelRow>[] = [
  { key: 'name', title: '渠道名称', strong: true, filterType: 'text' },
  { key: 'enabled', title: '状态', type: 'badge', filterType: 'enum', text: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => toggleBadge(r.enabled) },
  { key: 'sortOrder', title: '排序', num: true, filterType: 'num' },
  { key: 'candidateCount', title: '挂档候选人数', num: true, filterType: 'num' },
  { key: 'createdAt', title: '创建时间', filterType: 'date', text: (r) => r.createdAt || '—' },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-28',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

function onChannelAct(row: RecruitmentChannelRow, key: string): void {
  if (key === 'edit') openEditChannel(row)
  else if (key === 'del') delChanTarget.value = row
}

const TAB_RAIL_META: Record<TabKey, { shortLabel: string; icon: Component }> = {
  candidate: { shortLabel: '候选', icon: Users },
  job: { shortLabel: '职位', icon: Briefcase },
  interview: { shortLabel: '面试', icon: CalendarClock },
  offer: { shortLabel: '录用', icon: FileBadge2 },
  pool: { shortLabel: '人才', icon: FolderHeart },
  channel: { shortLabel: '渠道', icon: Megaphone },
}

const subTabsWired = useSubTabs(computed(() => TABS.map((t) => ({
  name: `recruitment-${t.key}`,
  title: t.label,
  shortLabel: TAB_RAIL_META[t.key].shortLabel,
  icon: TAB_RAIL_META[t.key].icon,
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (tab.value === 'candidate') {
    return [{ id: 'create-candidate', label: '候选人建档', icon: Plus, primary: true, onClick: () => candidateTab.value?.openCreate() }]
  }
  if (tab.value === 'job') {
    return [{ id: 'create-job', label: '新增职位', icon: Plus, primary: true, onClick: openCreateJob }]
  }
  if (tab.value === 'interview') {
    return [{ id: 'create-interview', label: '新建面试', icon: Plus, primary: true, onClick: openCreateInterview }]
  }
  if (tab.value === 'offer') {
    return [{ id: 'create-offer', label: '签发 Offer', icon: Plus, primary: true, onClick: () => offerTab.value?.openCreate() }]
  }
  if (tab.value === 'pool') {
    return [{ id: 'create-pool', label: '候选人入池', icon: Plus, primary: true, onClick: () => poolTab.value?.openCreate() }]
  }
  return [{ id: 'create-channel', label: '新建渠道', icon: Plus, primary: true, onClick: openCreateChannel }]
}))

useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value === 'job') {
    return {
      searchEnabled: true,
      search: jobKeyword.value,
      searchPlaceholder: '搜索对外职位名称',
      onUpdateSearch: (v) => { jobKeyword.value = v },
      cols: jobVisibleCols.value,
      priorityCols: ['recruiting', 'positionName', 'title', 'headcount'],
      colFilters: jobColFilters.value,
      conflictCols: jobConflictCols.value,
      facetLoader: jobFacetLoader,
      onUpdateColFilters: (next) => { jobColFilters.value = next },
      onClearAll: clearJobFilters,
    }
  }
  if (tab.value === 'interview') {
    return {
      scopes: INTERVIEW_SCOPES.map((s) => ({ key: s.key, label: s.label })),
      activeScope: interviewScope.value,
      onSelectScope: (k) => { interviewScope.value = k },
      searchEnabled: true,
      search: interviewKeyword.value,
      searchPlaceholder: '搜索候选人 / 地点',
      onUpdateSearch: (v) => { interviewKeyword.value = v },
      cols: interviewVisibleCols.value,
      priorityCols: ['status', 'way', 'interviewAt', 'candidateName'],
      colFilters: interviewColFilters.value,
      conflictCols: interviewConflictCols.value,
      facetLoader: interviewFacetLoader,
      onUpdateColFilters: (next) => { interviewColFilters.value = next },
      onClearAll: clearInterviewFilters,
    }
  }
  return null
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="招聘管理" />

    <DataLoadBanner
      tag="recruitment"
      :retry="ensureRecruitmentBoot"
    />

    <!-- 页签 + 面板槽 (已接入第二竖栏时 OptionalPageTabs 不重复渲染横向签行; bounded = 视口帽收缩链穿透内容区) -->
    <OptionalPageTabs
      :enabled="!subTabsWired"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- ============ 页签 1: 候选人 (段本体在 CandidateTab.vue; epoch 露面重挂拉最新) ============ -->
      <CandidateTab
        v-if="tab === 'candidate'"
        ref="candidateTab"
        :key="panelEpoch"
      />

      <!-- ============ 页签 2: 招聘职位 ============ -->
      <template v-else-if="tab === 'job'">
        <div class="flex min-h-0 flex-col">
          <ListPane
            v-model:search="jobKeyword"
            v-model:col-filters="jobColFilters"
            v-model:sort="jobSort"
            v-model:page="jobPage"
            v-model:page-size="jobSize"
            header-filter
            hide-top-bar
            search-enabled
            search-placeholder="搜索对外职位名称"
            :cols="jobVisibleCols"
            :rows="REC_JOBS.rows"
            :total="REC_JOBS.total"
            :facet-loader="jobFacetLoader"
            :conflict-cols="jobConflictCols"
            :filter-epoch="jobFilterEpoch"
            :row-key="recIdOf"
            empty-text="该筛选下暂无招聘职位"
            @reset="clearJobFilters"
            @act="onJobAct"
          />
        </div>
      </template>

      <!-- ============ 页签 3: 面试安排 ============ -->
      <template v-else-if="tab === 'interview'">
        <ListPane
          v-model:search="interviewKeyword"
          v-model:col-filters="interviewColFilters"
          v-model:sort="interviewSort"
          v-model:page="interviewPage"
          v-model:page-size="interviewSize"
          header-filter
          hide-top-bar
          search-enabled
          search-placeholder="搜索候选人 / 地点"
          :cols="interviewVisibleCols"
          :rows="REC_INTERVIEWS.rows"
          :total="REC_INTERVIEWS.total"
          :facet-loader="interviewFacetLoader"
          :conflict-cols="interviewConflictCols"
          :filter-epoch="interviewFilterEpoch"
          :has-extra-active="interviewScope !== 'upcoming'"
          :row-key="recIdOf"
          empty-text="该视角下暂无面试"
          @reset="clearInterviewFilters"
          @act="onInterviewAct"
        >
          <template #cell-candidateName="{ row }">
            {{ row.candidateName }}
            <span
              v-if="row.positionName"
              class="ml-1 font-normal text-ink-3"
            >· {{ row.positionName }}</span>
          </template>
          <!-- 待面是唯一可变窗口: 定格态 (完成/爽约/取消) 不出变更钮 (REC-1065 同口径);
               「已定格」纯词面与钮混排是条件格, 走 cell 槽逃生舱 (钮样式对齐 OaTable 行钮) -->
          <template #cell-op="{ row }">
            <div
              v-if="row.status === INTERVIEW_STATUSES.pending"
              class="flex flex-wrap items-center justify-end gap-1.5"
            >
              <button
                class="btn blue sm"
                @click="openResult(row)"
              >
                登记结果
              </button>
              <button
                class="btn sm"
                @click="openRescheduleInterview(row)"
              >
                改档期
              </button>
            </div>
            <span
              v-else
              class="text-[12px] text-ink-3"
            >已定格</span>
          </template>
        </ListPane>
      </template>

      <!-- ============ 页签 4: Offer (段本体在 OfferTab.vue; epoch 露面重挂拉最新) ============ -->
      <OfferTab
        v-else-if="tab === 'offer'"
        ref="offerTab"
        :key="panelEpoch"
      />

      <!-- ============ 页签 5: 人才库 (段本体在 TalentpoolTab.vue; epoch 露面重挂拉最新) ============ -->
      <TalentpoolTab
        v-else-if="tab === 'pool'"
        ref="poolTab"
        :key="panelEpoch"
      />

      <!-- ============ 页签 6: 渠道 ============ -->
      <template v-else>
        <!-- 列表签 (ListPane 无筛选一卡): 渠道全量台账前端切片分页; 「新建渠道」上提顶栏动作 -->
        <ListPane
          v-model:page="channelPage"
          v-model:page-size="channelSize"
          header-filter
          hide-top-bar
          :cols="channelCols"
          :rows="REC_CHANNELS"
          :row-key="recIdOf"
          empty-text="还没有招聘渠道"
          @act="onChannelAct"
        />
      </template>
    </OptionalPageTabs>

    <!-- 弹窗 / 确认 (候选人段自带的弹窗在 CandidateTab.vue 内) -->
    <RecruitmentJobModal
      v-model:open="jobModalOpen"
      :edit-row="editJob"
    />
    <RecruitmentInterviewModal
      v-model:open="interviewModalOpen"
      :edit-row="editInterview"
    />
    <RecruitmentInterviewResultModal
      v-model:open="resultModalOpen"
      :interview="resultInterview"
    />
    <RecruitmentChannelModal
      v-model:open="channelModalOpen"
      :edit-row="editChannel"
    />

    <ConfirmBox
      v-if="delChanTarget"
      title="删除招聘渠道"
      :consequence="`将删除渠道「${delChanTarget.name}」。`"
      ok-text="确认删除"
      :busy="delChanBusy"
      @close="delChanTarget = null"
      @ok="confirmDeleteChannel"
    />

    <ConfirmBox
      v-if="delJobTarget"
      title="删除招聘职位"
      :consequence="`将删除职位「${delJobTarget.title || delJobTarget.positionName}」。`"
      ok-text="确认删除"
      :busy="delJobBusy"
      @close="delJobTarget = null"
      @ok="confirmDeleteJob"
    />
  </div>
</template>
