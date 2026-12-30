<script setup lang="ts">
// 需求详情 /demand/:id — 头部全量信息 + 处理时间线 + 留言列表/输入 + 按状态×角色的操作区。
// 读面 = GET /api/demand/detail 单行 (服务端当事人闸: 无关人折「不存在」); 写后页面重拉详情,
// 列表由 data 写函数自拉 (D4①)。操作按钮清单 = biz/demand demandActionsOf 纯函数, 真闸在服务端。
// 留言 append-only, 终态禁; 验收评价只由提交人在待验收期写一次 (强制完成/无评价结单显示未评价)。
import { computed, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import { useDetailHeader, useDetailRail, type DetailHeaderBadge } from '@/components/detailRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import Banner from '@/components/Banner.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvRow } from '@/components/KvGrid.vue'
import AttachBox from '@/components/AttachBox.vue'
import OaInfoBar from '@/components/OaInfoBar.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import DemandFormModal from './DemandFormModal.vue'
import DemandActionModal from './DemandActionModal.vue'
import DemandRateModal from './DemandRateModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useDemandActHost } from './useDemandActHost'
import {
  DEMAND_STATUS, canCommentDemand, demandActionsOf, demandPriorityTone,
  demandStatusTone, isDemandClosed, type DemandActionKey, type DemandActor,
} from '@/biz/demand'
import {
  acceptDemand, commentDemand, fetchDemandDetail, DEMAND_TEXT_MAX, type DemandDetail,
} from '@/data/demand'
import { fileUrl } from '@/utils/file'
import { shortTimeText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const route = useRoute()
const auth = useAuthStore()
const demandId = String(route.params.id ?? '')

const detail = shallowRef<DemandDetail | null>(null)
const loading = shallowRef(false)
const error = shallowRef('')

/** 单行详情重拉 (KeepAlive 露面 + 写后; 失败显式警示条不回落假数据) */
async function reload(): Promise<void> {
  if (loading.value) return
  loading.value = true
  error.value = ''
  try {
    detail.value = await fetchDemandDetail(demandId)
  } catch (e) {
    detail.value = null
    error.value = e instanceof Error ? e.message : String(e)
  }
  loading.value = false
}
useKeepAliveRefresh(() => void reload())

// ──── 操作面 (状态 × 当事人 × 点位 → 按钮清单) ────
const actor = computed<DemandActor>(() => ({
  name: auth.account?.name ?? '',
  canUse: auth.hasPoint(PT['demand.use']),
  canHandle: auth.hasPoint(PT['demand.handle']),
  canManage: auth.hasPoint(PT['demand.manage']),
}))

const ACTION_BUTTONS: Record<DemandActionKey, { t: string, cls: string }> = {
  edit: { t: '编辑', cls: '' },
  cancel: { t: '撤回', cls: 'danger' },
  accept: { t: '受理', cls: 'primary' },
  reject: { t: '驳回', cls: 'danger' },
  finish: { t: '完成', cls: 'primary' },
  verify: { t: '验收评价', cls: 'primary' },
  return: { t: '退回', cls: '' },
  forceFinish: { t: '强制完成', cls: 'danger' },
  reassign: { t: '改派', cls: '' },
}

const actionButtons = computed(() => (detail.value
  ? demandActionsOf(detail.value, actor.value)
  : []).map((k) => ({ k, ...ACTION_BUTTONS[k] })))

const canComment = computed(() => !!detail.value && canCommentDemand(detail.value, actor.value))
const terminal = computed(() => !!detail.value && isDemandClosed(detail.value.status))

const {
  formOpen, formMode, formRow, actionOpen, actionKind, actionRow, rateOpen, rateRow,
  openEdit, openAction, openRate,
} = useDemandActHost()

function onHeaderAct(k: DemandActionKey): void {
  const d = detail.value
  if (!d) return
  if (k === 'accept') {
    void acceptCurrent()
  } else if (k === 'edit') {
    openEdit(d)
  } else if (k === 'verify') {
    openRate(d)
  } else {
    // 余下六键 (cancel/reject/return/finish/forceFinish/reassign) 与 DemandActionModalKind 同集, 全走动作弹窗
    openAction(k, d)
  }
}

async function acceptCurrent(): Promise<void> {
  const d = detail.value
  if (!d) return
  if (await submitWithToast(() => acceptDemand(d.id), '需求已受理')) await reload()
}

// ──── 留言 ────
const commentDraft = shallowRef('')
const commentBusy = shallowRef(false)

async function sendComment(): Promise<void> {
  const d = detail.value
  if (!d || commentBusy.value) return
  commentBusy.value = true
  const ok = await submitWithToast(() => commentDemand(d.id, commentDraft.value), '留言已发表')
  commentBusy.value = false
  if (ok) {
    commentDraft.value = ''
    await reload()
  }
}

// ──── 展示派生 ────
const subtitle = computed(() => {
  const d = detail.value
  return d ? `${d.code} · 提交人 ${d.submitterName || '—'} · ${shortTimeText(d.submittedAt)} 提交` : ''
})

const infoRows = computed<KvRow[]>(() => {
  const d = detail.value
  if (!d) return []
  return [
    { k: '分类', v: d.category || '—' },
    { k: '优先级', v: d.priorityText || '—' },
    { k: '状态', v: d.statusText || '—' },
    { k: '提交人', v: d.submitterName || '—' },
    { k: '受理人', v: d.handlerName || '—' },
    { k: '期望完成日期', v: d.dueDate || '未设置' },
    { k: '提交时间', v: d.submittedAt || '—' },
    { k: '受理时间', v: d.acceptedAt || '—' },
    { k: '完成时间', v: d.finishedAt || '—' },
    { k: '验收时间', v: d.verifiedAt || '—' },
    { k: '关闭时间', v: d.closedAt || '—' },
    { k: '工作量', v: d.workloadText || '—' },
    { k: '代录', v: d.proxy ? '是（管理员代录）' : '否' },
    { k: '逾期未验收', v: d.overdueVerify ? '是' : '否' },
  ]
})

const attachFiles = computed(() => (detail.value?.attachments ?? []).map((a) => ({
  name: a.name || '附件',
  size: a.size,
  url: fileUrl(a.path),
})))

function starText(v: number | null): string {
  return v === null ? '—' : `${v} / 5 星`
}

const hasRating = computed(() => {
  const d = detail.value
  return !!d && [d.ratingSpeed, d.ratingProfessional, d.ratingCommunication, d.ratingOverall]
    .some((v) => v !== null)
})
const ratingRows = computed<KvRow[]>(() => {
  const d = detail.value
  if (!d) return []
  return [
    { k: '响应速度', v: starText(d.ratingSpeed) },
    { k: '专业质量', v: starText(d.ratingProfessional) },
    { k: '沟通配合', v: starText(d.ratingCommunication) },
    { k: '整体满意度', v: starText(d.ratingOverall) },
    { k: '综合分', v: d.ratingAvg === null ? '—' : d.ratingAvg.toFixed(1) },
  ]
})
const activeSection = shallowRef<'overview' | 'timeline' | 'comments'>('overview')

const hasDetailHeader = useDetailHeader(computed(() => {
  const d = detail.value
  if (!d) return { title: '需求详情', backTo: '/demand' }
  const badges: DetailHeaderBadge[] = [
    { label: d.statusText, tone: demandStatusTone(d.status) },
    { label: `优先级 ${d.priorityText}`, tone: demandPriorityTone(d.priority) },
  ]
  if (d.overdueVerify) badges.push({ label: '逾期未验收', tone: 'warn' })
  if (d.proxy) badges.push({ label: '代录', tone: 'plain' })
  return { title: d.title, backTo: '/demand', badges }
}))

useDetailRail(computed(() => ({
  items: [
    { name: 'overview', title: '基础信息与描述', shortLabel: '概览' },
    { name: 'timeline', title: '处理时间线', shortLabel: '时间线' },
    { name: 'comments', title: '附件与留言', shortLabel: '留言' },
  ],
  activeKey: activeSection.value,
  onSelect: (k: string) => {
    activeSection.value = (k === 'timeline' || k === 'comments') ? k : 'overview'
  },
})))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = actionButtons.value.map((a) => ({
    id: `demand-act-${a.k}`,
    label: a.t,
    primary: a.cls === 'primary',
    secondary: a.cls === 'danger' || a.k === 'reassign' || a.k === 'return',
    onClick: () => onHeaderAct(a.k),
  }))
  items.push({
    id: 'demand-detail-refresh',
    label: '刷新',
    icon: RefreshCw,
    disabled: loading.value,
    onClick: () => { void reload() },
  })
  return items
}))
</script>

<template>
  <div class="flex flex-col gap-4">
    <PageHeader
      v-if="!hasDetailHeader"
      :title="detail?.title || '需求详情'"
      back="/demand"
      back-text="返回需求列表"
      :subtitle="subtitle"
      detail
    >
      <template #title-side>
        <span
          v-if="detail"
          class="badge"
          :class="demandStatusTone(detail.status)"
        >{{ detail.statusText }}</span>
        <span
          v-if="detail?.overdueVerify"
          class="badge warn"
        >逾期未验收</span>
        <span
          v-if="detail?.proxy"
          class="badge plain"
        >代录</span>
        <span
          v-if="detail"
          class="badge"
          :class="demandPriorityTone(detail.priority)"
        >优先级 {{ detail.priorityText }}</span>
      </template>
      <button
        v-for="a in actionButtons"
        :key="a.k"
        class="btn"
        :class="a.cls"
        @click="onHeaderAct(a.k)"
      >
        {{ a.t }}
      </button>
      <button
        v-oa-tip="'刷新'"
        type="button"
        class="icon-btn"
        aria-label="刷新"
        :disabled="loading"
        @click="reload"
      >
        <RefreshCw class="h-4 w-4" />
      </button>
    </PageHeader>

    <Banner
      v-if="error"
      tone="down"
    >
      数据加载失败：{{ error }}
      <template #actions>
        <button
          class="btn xs"
          type="button"
          @click="reload"
        >
          重试
        </button>
      </template>
    </Banner>

    <div
      v-else-if="!detail"
      class="card card-pad text-center text-[13px] text-ink-3"
    >
      加载中…
    </div>

    <div
      v-else
      class="grid grid-cols-1 items-start gap-4 lg:grid-cols-3"
    >
      <div
        v-show="!hasDetailHeader || activeSection === 'overview' || activeSection === 'timeline'"
        class="flex flex-col gap-4"
        :class="hasDetailHeader ? 'lg:col-span-3' : 'lg:col-span-2'"
      >
        <div
          v-show="!hasDetailHeader || activeSection === 'overview'"
          class="card card-pad"
        >
          <div class="mb-3 text-[13.5px] font-bold text-ink">
            基础信息
          </div>
          <KvGrid :rows="infoRows" />
        </div>

        <div
          v-show="!hasDetailHeader || activeSection === 'overview'"
          class="card card-pad"
        >
          <div class="mb-3 text-[13.5px] font-bold text-ink">
            描述
          </div>
          <p class="whitespace-pre-wrap break-all text-[13px] leading-[1.8] text-ink">
            {{ detail.description || '—' }}
          </p>
        </div>

        <div
          v-if="detail.handleNote"
          v-show="!hasDetailHeader || activeSection === 'overview'"
          class="card card-pad"
        >
          <div class="mb-2 text-[13.5px] font-bold text-ink">
            处理说明
          </div>
          <p class="whitespace-pre-wrap break-all text-[13px] leading-[1.8] text-ink-2">
            {{ detail.handleNote }}
          </p>
        </div>

        <div
          v-if="detail.acceptNote"
          v-show="!hasDetailHeader || activeSection === 'overview'"
          class="card card-pad"
        >
          <div class="mb-2 text-[13.5px] font-bold text-ink">
            验收意见
          </div>
          <p class="whitespace-pre-wrap break-all text-[13px] leading-[1.8] text-ink-2">
            {{ detail.acceptNote }}
          </p>
        </div>

        <div
          v-if="detail.closeReason"
          v-show="!hasDetailHeader || activeSection === 'overview'"
          class="card card-pad"
        >
          <div class="mb-2 text-[13.5px] font-bold text-ink">
            关闭理由
          </div>
          <p class="whitespace-pre-wrap break-all text-[13px] leading-[1.8] text-ink-2">
            {{ detail.closeReason }}
          </p>
        </div>

        <div
          v-show="!hasDetailHeader || activeSection === 'timeline'"
          class="card card-pad"
        >
          <div class="text-[13.5px] font-bold text-ink">
            处理时间线
          </div>
          <div class="mt-3 divide-y divide-line">
            <div
              v-for="l in detail.logs"
              :key="l.id"
              class="py-[11px]"
            >
              <div class="flex flex-wrap items-center gap-x-2 gap-y-1 text-[13px]">
                <span class="badge plain">{{ l.actionText || l.action || '—' }}</span>
                <span class="font-semibold text-ink">{{ l.operatorName || '—' }}</span>
                <span
                  v-if="l.adminOverride"
                  class="badge warn"
                >代操作</span>
                <span class="text-[12px] text-ink-3">{{ shortTimeText(l.at) }}</span>
              </div>
              <div
                v-if="l.note"
                class="mt-1 whitespace-pre-wrap break-all text-[12.5px] text-ink-2"
              >
                {{ l.note }}
              </div>
            </div>
            <div
              v-if="!detail.logs.length"
              class="py-6 text-center text-[12.5px] text-ink-3"
            >
              还没有处理记录
            </div>
          </div>
        </div>
      </div>

      <div
        v-show="!hasDetailHeader || activeSection === 'comments'"
        class="flex flex-col gap-4"
        :class="hasDetailHeader ? 'lg:col-span-3' : ''"
      >
        <div class="card card-pad">
          <div class="mb-3 text-[13.5px] font-bold text-ink">
            附件
          </div>
          <AttachBox :model-value="attachFiles" />
        </div>

        <div
          v-if="detail.status === DEMAND_STATUS.done"
          class="card card-pad"
        >
          <div class="mb-3 text-[13.5px] font-bold text-ink">
            验收评价
          </div>
          <KvGrid
            v-if="hasRating"
            :rows="ratingRows"
          />
          <div
            v-else
            class="text-[12.5px] text-ink-3"
          >
            未评价（强制完成或无评价结单）
          </div>
        </div>

        <div class="card card-pad">
          <div class="mb-3 flex items-center justify-between">
            <div class="text-[13.5px] font-bold text-ink">
              留言
            </div>
            <span class="text-[12px] text-ink-3">{{ detail.comments.length }} 条</span>
          </div>
          <div class="space-y-3">
            <div
              v-for="c in detail.comments"
              :key="c.id"
              class="rounded-[8px] bg-panel-2 px-3.5 py-2.5"
            >
              <div class="flex flex-wrap items-center gap-x-2 text-[12px] text-ink-3">
                <span class="font-semibold text-ink-2">{{ c.userName || '—' }}</span>
                <span>{{ shortTimeText(c.at) }}</span>
              </div>
              <p class="mt-1 whitespace-pre-wrap break-all text-[13px] text-ink">
                {{ c.content }}
              </p>
            </div>
            <div
              v-if="!detail.comments.length"
              class="py-4 text-center text-[12.5px] text-ink-3"
            >
              还没有留言
            </div>
          </div>
          <div
            v-if="canComment"
            class="mt-3 border-t border-line pt-3"
          >
            <OaTextarea
              v-model="commentDraft"
              :maxlength="DEMAND_TEXT_MAX"
              placeholder="针对这条需求留言…"
            />
            <div class="mt-2 flex justify-end">
              <button
                class="btn primary"
                :disabled="commentBusy || !commentDraft.trim()"
                @click="sendComment"
              >
                {{ commentBusy ? '发表中…' : '发表留言' }}
              </button>
            </div>
          </div>
          <OaInfoBar
            v-else-if="terminal"
            class="mt-3"
          >
            需求已结束，留言已停止
          </OaInfoBar>
        </div>
      </div>
    </div>

    <DemandFormModal
      v-model:open="formOpen"
      :mode="formMode"
      :row="formRow"
      @saved="reload"
    />
    <DemandActionModal
      v-model:open="actionOpen"
      :kind="actionKind"
      :row="actionRow"
      @done="reload"
    />
    <DemandRateModal
      v-model:open="rateOpen"
      :row="rateRow"
      @done="reload"
    />
  </div>
</template>