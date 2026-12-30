<script setup lang="ts">
// 结算申请明细抽屉·批次壳 (2026-12-21 批次抽屉刀): 一次结算申请 = 一条记录, 明细都收在本抽屉 ——
// 共用信息 (项目/发起人/备注/附件) → 商务侧结算聚合 (仅 biz, 按结算周期去重每周期一块) → 按供应商分块
// (SettleApplyBlock, 块内无动作) → 底部唯一审批节点卡 (整批一条时间轴 + 一份回退意见) → 页脚整批动作
// (随节点换文案, 分叉批只留关闭)。门户形态行为不变 (时间轴与回退意见仍在块内)。
// 按钮显隐 = 后端 resolved 权限集的纯映射: 同一份 applyRowActs / applyPassLabels (readonly 不渲染动作钮)。
import { computed, watch } from 'vue'
import { AlertTriangle, Ban, FileText, X } from 'lucide-vue-next'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import Banner from '@/components/Banner.vue'
import Drawer from '@/components/Drawer.vue'
import KvSection from '@/components/KvSection.vue'
import type { KvItem } from '@/components/KvSection.vue'
import SettleApplyBlock from '@/components/SettleApplyBlock.vue'
import SettleProjectLink from '@/components/SettleProjectLink.vue'
import SettleSummaryPanel from '@/components/SettleSummaryPanel.vue'
import { SETTLE_LAYER_BASE_Z, canSettleCustomer } from '@/biz/settleCustomer'
import { PROJECTS, projBizOwners } from '@/data/projects'
import { applyPassLabels, applyRowActs, applyTotal, canApplyPass } from '@/biz/settle'
import { canDeleteApplyBatch } from '@/biz/settleDelete'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { confirmProgress, batchApplyFlow, groupApplyBatches } from '@/biz/settleBatch'
import { PORTAL_APPLY_STATES, applyPortalStatus } from '@/biz/settlePortal'
import { approverPersons, supplierPersons } from '@/biz/people'
import { SETTLE_BILLS, projName } from '@/data/settles'
import type { SettleApply } from '@/data/settles'
import { loadApprovalUsers } from '@/data/approval'
import { money, sizeText } from '@/utils/format'
import { downloadLink, previewLink } from '@/biz/preview'
import type { AttachFile } from '@/biz/attach'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const props = withDefaults(defineProps<{
  apply?: SettleApply | null
  /** 整批行 (列表一批一行传进来); 缺省 = [apply] */
  rows?: SettleApply[]
  readonly?: boolean
  /** 门户复用: 门户 main.ts 未装 pinia, 不触 auth store; 动作由调用方按归属轨给 */
  portal?: boolean
  canPass?: boolean
  canReject?: boolean
  /** 叠层 z-index (客户对账审批入口 z-[70]); 缺省由 Drawer 壳给同一档位 */
  zIndex?: string
}>(), { apply: null, rows: undefined, canPass: undefined, canReject: undefined, zIndex: SETTLE_LAYER_BASE_Z })

const emit = defineEmits<{
  close: []
  forceReturn: []
  pass: []
  reject: []
  submit: []
  edit: []
  editDraft: []
  del: []
  withdraw: []
}>()

const auth = props.portal ? undefined : useAuthStore()
const hasPoint = (point: string): boolean => (auth ? auth.hasPoint(point) : false)

const list = computed<SettleApply[]>(() => (props.rows?.length ? props.rows : (props.apply ? [props.apply] : [])))
const a = computed<SettleApply | null>(() => props.apply ?? list.value[0] ?? null)
// 审批人/供应商确认候选 = APPROVAL_USERS：主站每次打开抽屉重拉（sysadmin 新账号即时可见）；门户不拉
watch(() => (props.portal ? null : a.value), (v) => {
  if (v) void loadApprovalUsers().catch(() => {})
}, { immediate: true })
const portalStatus = computed(() => (a.value ? applyPortalStatus(a.value) : ''))
/** 五态词面取 settlePortal 单源（A8 禁状态比较散字面量） */
const PORTAL_PENDING = PORTAL_APPLY_STATES[1]
const group = computed(() => groupApplyBatches(list.value)[0] ?? null)
const first = computed<SettleApply | null>(() => group.value?.rows[0] ?? a.value)
/** 主站按节点×权限点现算（供应商格只认管理员）; 门户由调用方按「待供应商确认」归属轨直接给 */
const adminUser = computed(() => auth?.isAdminSession() ?? false)
const canPass = computed(() => props.canPass ?? canApplyPass(a.value?.state ?? '', hasPoint, adminUser.value))
const canReject = computed(() => props.canReject ?? hasPoint(PT['settle.reject']))
const proj = computed(() => PROJECTS.find((p) => p.id === first.value?.proj) ?? null)
const meName = computed(() => auth?.account?.name ?? '')
const bizViewer = computed(() => canSettleCustomer(proj.value, meName.value, adminUser.value))

/** 共用信息 (整次发起共用: 项目 / 发起人 / 备注; 附件块单列) */
const firstProjLabel = computed(() => (first.value ? projName(first.value.proj) || first.value.proj : ''))
const commonItems = computed<KvItem[]>(() => {
  const x = first.value
  if (!x) return []
  return [
    { k: '项目', v: firstProjLabel.value, slot: 'proj' },
    { k: '发起人', v: x.pm || '—' },
    { k: '备注', v: x.note || '—' },
  ]
})
/** 整批共用附件 (缺省/历史行由 normalizeApply 兜底; 无附件不渲染块);
 *  门户 (供应商会话) 不展示结算申请附件 (2026-12-21 禁看刀) */
const attachments = computed<AttachFile[]>(() => (props.portal ? [] : (first.value?.attachments ?? [])))

/** 整批唯一时间轴（代表行 = 单号最小行；供应商确认节点挂逐家确认标记） */
const batchFlow = computed(() => batchApplyFlow(group.value?.rows ?? [], SETTLE_BILLS, {
  bizOwners: projBizOwners(proj.value),
  finance: approverPersons('finance'),
  gm: approverPersons('gm'),
  supplier: supplierPersons(first.value?.sup ?? ''),
}))

/** 页脚左小字: 待供应商确认给确认进度 (无此态不占位) */
const progress = computed(() => confirmProgress(group.value?.rows ?? []))
/** 页脚整批动作: 权限判据全走 applyRowActs (holds/本人/管理员注入); 分叉批与 readonly 无动作 */
const footerActs = computed(() => {
  if (props.readonly || !group.value || !group.value.uniform) return []
  const row = group.value.rows[0]
  if (!row) return []
  const acts: { k: string, t: string, primary: boolean, danger?: boolean }[] = applyRowActs(row, hasPoint, meName.value, adminUser.value)
    .map((x) => ({ k: x.k as string, t: x.t, primary: x.primary }))
  if (row.state === APPLY_STATES.draft) {
    acts.push({ k: 'editDraft', t: '编辑', primary: false })
  }
  if (canDeleteApplyBatch(group.value, hasPoint, SETTLE_BILLS)) {
    acts.push({ k: 'del', t: '删除', primary: false, danger: true })
  }
  const order = ['withdraw', 'editDraft', 'del', 'reject', 'submit', 'edit', 'pass']
  acts.sort((x, y) => order.indexOf(x.k) - order.indexOf(y.k))
  const doneRow = row.state === APPLY_STATES.done
  return acts.map((x) => ({ ...x, danger: x.danger || (doneRow && x.k === 'reject') }))
})

function onAct(k: string): void {
  if (k === 'pass') emit('pass')
  else if (k === 'reject') {
    if (first.value?.state === APPLY_STATES.done) emit('forceReturn')
    else emit('reject')
  } else if (k === 'withdraw') emit('withdraw')
  else if (k === 'submit') emit('submit')
  else if (k === 'edit') emit('edit')
  else if (k === 'editDraft') emit('editDraft')
  else if (k === 'del') emit('del')
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2c): 宽 880 / z-50 缺省 / 内容区自滚 (max-h-full 内滚, header·footer 定住) -->
  <Drawer
    v-if="a"
    :open="true"
    :title="portal ? `结算申请 ${a.id}` : `结算申请 ${group?.key ?? a.id}`"
    size="md"
    :z-index="zIndex"
    @close="emit('close')"
  >
    <template #subtitle>
      <template v-if="portal">
        {{ projName(a.proj) || a.proj }} · {{ a.supplierName || a.sup }} · {{ a.month }} · {{ portalStatus }}
      </template>
      <template v-else-if="group && first">
        <span>{{ group.rows.length > 1 ? `${group.rows.length} 家 · ` : '' }}{{ group.state || '批内状态不一致' }}</span>
        <div class="mt-0.5">
          {{ projName(first.proj) || first.proj }} · {{ group.pm }} 发起{{ first.at ? ` · ${first.at}` : '' }}
        </div>
      </template>
    </template>

    <!-- 门户形态: 单家详情原序 (kv 三节 / 明细 / 附件 / 审批节点), 不含批次块头 -->
    <div
      v-if="portal"
      class="max-h-full space-y-4 overflow-y-auto"
    >
      <SettleApplyBlock
        :apply="a"
        :show-head="false"
        portal
      >
        <div v-if="attachments.length">
          <div class="mb-2 text-[13.5px] font-bold text-ink">
            附件（{{ attachments.length }}）
          </div>
          <div class="space-y-2">
            <div
              v-for="f in attachments"
              :key="f.id"
              class="flex items-center justify-between gap-2 rounded-[10px] bg-panel-2 px-4 py-3"
            >
              <span class="flex min-w-0 items-center gap-2 text-[13px] text-ink">
                <FileText class="h-[15px] w-[15px] shrink-0 text-ink-3" />
                <span class="truncate">{{ f.name }}</span>
                <span class="shrink-0 text-[12px] text-ink-3">{{ sizeText(f.size) }}</span>
              </span>
              <span class="flex shrink-0 items-center gap-1">
                <a
                  v-if="previewLink(f)"
                  :href="previewLink(f)"
                  target="_blank"
                  rel="noopener"
                  class="btn sm"
                >预览</a>
                <a
                  v-if="downloadLink(f)"
                  :href="downloadLink(f)"
                  target="_blank"
                  rel="noopener"
                  class="btn sm"
                >下载</a>
              </span>
            </div>
          </div>
        </div>
      </SettleApplyBlock>
    </div>

    <!-- 主站批次壳 -->
    <div
      v-else-if="group && first"
      class="max-h-full space-y-4 overflow-y-auto"
    >
      <div>
        <div class="mb-2 text-[13.5px] font-bold text-ink">
          共用信息
        </div>
        <KvSection :items="commonItems">
          <template #proj>
            <SettleProjectLink
              :proj-id="first.proj"
              :label="firstProjLabel"
              :portal="portal"
            />
          </template>
        </KvSection>
        <div
          v-if="attachments.length"
          class="mt-3"
        >
          <div class="mb-2 text-[13.5px] font-bold text-ink">
            附件（{{ attachments.length }}）
          </div>
          <div class="space-y-2">
            <div
              v-for="f in attachments"
              :key="f.id"
              class="flex items-center justify-between gap-2 rounded-[10px] bg-panel-2 px-4 py-3"
            >
              <span class="flex min-w-0 items-center gap-2 text-[13px] text-ink">
                <FileText class="h-[15px] w-[15px] shrink-0 text-ink-3" />
                <span class="truncate">{{ f.name }}</span>
                <span class="shrink-0 text-[12px] text-ink-3">{{ sizeText(f.size) }}</span>
              </span>
              <!-- 双钮 (2026-12-22 预览单源): 可预览「预览」+「下载」(预览排前), 不可预览仅「下载」; 无实体件不渲染 -->
              <span class="flex shrink-0 items-center gap-1">
                <a
                  v-if="previewLink(f)"
                  :href="previewLink(f)"
                  target="_blank"
                  rel="noopener"
                  class="btn sm"
                >预览</a>
                <a
                  v-if="downloadLink(f)"
                  :href="downloadLink(f)"
                  target="_blank"
                  rel="noopener"
                  class="btn sm"
                >下载</a>
              </span>
            </div>
          </div>
        </div>
      </div>

      <Banner
        v-if="!group.uniform"
        tone="warn"
      >
        批内状态不一致，不可整批操作
      </Banner>

      <!-- 商务侧结算信息·结算聚合: 仅商务负责人/管理员可见, 批内多个结算周期按周期去重各一块 (周期降序) -->
      <template v-if="bizViewer">
        <div
          v-for="m in group.months"
          :key="m"
        >
          <div class="mb-1 text-[12px] font-semibold text-ink-3">
            {{ m }}
          </div>
          <SettleSummaryPanel
            :project="first.proj"
            :month="m"
            :biz="true"
          />
        </div>
      </template>

      <div>
        <div class="mb-2 text-[13.5px] font-bold text-ink">
          结算申请（按供应商拆开）
        </div>
        <div class="space-y-4">
          <SettleApplyBlock
            v-for="r in group.rows"
            :key="r.id"
            :apply="r"
            :show-flow="false"
          />
        </div>
      </div>

      <!-- 整批唯一审批节点卡: 各供应商块内不再带时间轴与回退意见, 只在这里一份 -->
      <div class="card p-[18px]">
        <div class="mb-2 text-[13.5px] font-bold text-ink">
          审批节点
        </div>
        <ApprovalFlow :flow="batchFlow" />
        <div
          v-if="first.state === APPLY_STATES.returned"
          class="mt-3 flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-ink"
        >
          <AlertTriangle class="mt-[3px] h-[16px] w-[16px] shrink-0 text-warn" />
          <div>已回退到发起人。意见：{{ first.note || '—' }}</div>
        </div>
      </div>
    </div>

    <template #footer>
      <!-- 门户形态: 左总额常驻, 右动作钮 (动作由调用方按归属轨给) -->
      <div
        v-if="portal"
        class="flex flex-wrap items-center justify-end gap-2"
      >
        <span class="mr-auto tabular-nums text-[13.5px] font-bold text-ink">
          结算申请总额：{{ money(applyTotal(a)) }}
        </span>
        <template v-if="!readonly && portalStatus === PORTAL_PENDING">
          <button
            v-if="canPass"
            class="btn primary"
            @click="emit('pass')"
          >
            {{ applyPassLabels(APPLY_STATES.sup).row }}
          </button>
          <button
            v-if="canReject"
            class="btn"
            @click="emit('reject')"
          >
            <Ban class="h-3.5 w-3.5" /> 驳回
          </button>
        </template>
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>

      <!-- 主站页脚: 左常驻总额 + 状态/确认进度, 右整批动作 -->
      <div
        v-else
        class="flex flex-wrap items-center gap-2"
      >
        <div
          v-if="group"
          class="flex flex-wrap items-baseline gap-x-3 gap-y-1"
        >
          <span class="tabular-nums text-[13.5px] font-bold text-ink">
            {{ group.rows.length > 1 ? `本批合计（${group.rows.length} 家）：` : '结算申请总额：' }}{{ money(group.total) }}
          </span>
          <span class="flex flex-wrap items-center gap-2 text-[12px] text-ink-3">
            <span class="font-semibold text-ink-2">{{ group.uniform ? group.state : '批内状态不一致' }}</span>
            <span v-if="group.uniform && group.state === APPLY_STATES.sup">已确认 {{ progress.confirmed }}/{{ progress.total }}</span>
          </span>
        </div>
        <div class="ml-auto flex items-center gap-2">
          <button
            class="btn"
            @click="emit('close')"
          >
            <X class="h-3.5 w-3.5" /> 关闭
          </button>
          <button
            v-for="act in footerActs"
            :key="act.k"
            class="btn"
            :class="{ primary: act.primary, danger: act.danger }"
            @click="onAct(act.k)"
          >
            <Ban
              v-if="act.k === 'reject'"
              class="h-3.5 w-3.5"
            /> {{ act.t }}
          </button>
        </div>
      </div>
    </template>
  </Drawer>
</template>
