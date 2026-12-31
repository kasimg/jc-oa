<script setup lang="ts">
// 结算记录页签 (2026-10-14 自 views/settle/index.vue 抽出; 主站与项目详情共用):
// 筛选排序分页 + 一批一行聚批 (供应商「N 家」+ 名单、batchLabel、金额批内合计) + 状态驱动批量操作条
// (勾选列/批量提交/批量删除, 规则见 useSettleBatchOps/settleBatchOps); 行内与抽屉动作保留。
// 记录模式按发起人隔离 (我发起的/待我处理/我负责的商务/全部), 项目详情保持旧口径 (已回退默认隐藏, 筛选可查);
// 发起弹窗留在父页, 走 emit('edit') 交回。
import { computed, ref, shallowRef } from 'vue'
import { Ban, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import SettleBatchSubmitModal from '@/components/SettleBatchSubmitModal.vue'
import SettleNoAccountModal from '@/components/SettleNoAccountModal.vue'
import SettleWithdrawConfirm from '@/components/SettleWithdrawConfirm.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleProjectLink from '@/components/SettleProjectLink.vue'
import SettleApplyDeleteModal from '@/components/SettleApplyDeleteModal.vue'
import SettleRecordBanner from '@/components/SettleRecordBanner.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useSettleBatchOps } from '@/composables/useSettleBatchOps'
import { useSettleDetailNav } from '@/composables/useSettleDetailNav'
import { useSettleRecordScope } from '@/components/useSettleRecordScope'
import { SETTLE_CUSTOMER_DETAIL_Z } from '@/biz/settleCustomer'
import { useSettleRecordFilters } from '@/composables/useSettleRecordFilters'
import { money } from '@/utils/format'
import { moneySum } from '@/biz/money'
import { submitWithToast, toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PROJECTS, type Project } from '@/data/projects'
import {
  NODE_ROLE, SETTLE_FLOW, applyPassLabels, applyTone, applyTotal, checkSettleAction, rejectModalTitle, supHasAccountOf,
} from '@/biz/settle'
import { SETTLE_SEARCH_PLACEHOLDER } from '@/biz/settleSearch'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { isDraftApplyRows } from '@/biz/settleDelete'
import { applyBatchKey, batchLabel, groupApplyBatches, type ApplyBatchRow } from '@/biz/settleBatch'
import { batchSelectionSummary } from '@/biz/settleBatchOps'
import type { RecordTab } from '@/biz/settleTabs'
import { SYS_ACCOUNTS } from '@/data/sysadmin'
import {
  SETTLE_API_ON, SETTLE_BILLS, deleteSettleApplies, passApply, projName, rejectApply, submitDraft, submitDraftBatch, supName, withdrawApply,
} from '@/data/settles'
import { ensureMySettlesBoot } from '@/data/settleStore'
import type { SettleApply } from '@/data/settles'

const props = defineProps<{ /** 项目详情入口传该项目 (内置项目筛选, 隐项目列); 缺省 = 结算管理全量 */ project?: Project | null }>()

const emit = defineEmits<{ edit: [rows: SettleApply[]], editBatch: [rows: SettleApply[]] }>()

// P2 按钮闸 (刀5-F1): 行级按钮逐节点对号 —— 抽屉页脚按 applyRowActs 现算 (提交/重提/撤回=settle.apply、
// 通过=节点×点矩阵、驳回=settle.reject), 前端只做 can 纯映射
const auth = useAuthStore()
/** 会话人显示名: 撤回 (单张/整批) 收紧发起人本人 (V236 刀③), mock 轨留痕也吃它 */
const by = computed(() => auth.account?.name ?? '')

// —— 「结算记录」四标签数据口径、聚合、角标与写后闭环（抽出至 useSettleRecordScope 守 800 行红线） ——
const {
  recordTabs, recordTab, selectRecordTab, recordBadges,
  union, allBatches, actionRows, actionKeys, todo,
  hasMineRow, liveRowOf, liveRows, afterWrite,
} = useSettleRecordScope({
  project: () => props.project,
  by,
  hasPoint: auth.hasPoint,
  role: () => auth.account?.role,
})

// —— ① 表头合并排序筛选与交叉分面联动 (ADR 0018) ——
// 批量操作选中集: 键 = 批次键 (一批一行), 仅改排序保留; 改筛选或切记录标签自动清空
const selectedKeys = ref<string[]>([])
const page = shallowRef(1)
const pageSize = shallowRef(20)
const {
  keyword,
  onlyApplied,
  applyCols,
  colFilters,
  sort,
  filtered,
  conflictCols,
  facetLoader,
  filterEpoch,
  emptyText: applyEmpty,
  resetFilters,
} = useSettleRecordFilters({
  allBatches,
  projects: PROJECTS,
  projectId: () => props.project?.id,
  isProjectMode: () => !!props.project,
  recordTab,
  page,
  selectedKeys,
  projName,
  holds: auth.hasPoint,
  bills: SETTLE_BILLS,
})

const totalAmount = computed(() => moneySum(filtered.value.map((b) => b.total)))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  props.project
    ? null
    : {
      scopes: recordTabs.value.map((t, i) => {
        const count = recordBadges.value[i] ?? 0
        return {
          key: t.key,
          label: count > 0 ? `${t.label} (${count})` : t.label,
          shortLabel: t.label,
        }
      }),
      activeScope: recordTab.value,
      onSelectScope: (k) => selectRecordTab(k as RecordTab),
      searchEnabled: true,
      search: keyword.value,
      searchPlaceholder: SETTLE_SEARCH_PLACEHOLDER,
      onUpdateSearch: (v) => { keyword.value = v },
      cols: applyCols.value,
      colFilters: colFilters.value,
      conflictCols: conflictCols.value,
      facetLoader,
      priorityCols: ['payMonth', 'state', 'proj', 'sup', 'pm'],
      onUpdateColFilters: (next) => { colFilters.value = next },
      onClearAll: resetFilters,
    }
)))

/** 明细抽屉目标 = 整批行 (按批键定位, 写后原地重算各块状态) */
const detailKey = ref('')
const detailGroup = computed<ApplyBatchRow | null>(() => groupApplyBatches(union.value).find((b) => b.key === detailKey.value) ?? null)
const detailRows = computed<SettleApply[]>(() => detailGroup.value?.rows ?? [])
const detail = computed<SettleApply | null>(() => detailRows.value[0] ?? null)

/** 记录模式先等新读口 boot 再找行 (横幅/深链可能落在当前桶之外, detail 吃 union) */
async function openDetail(id: string): Promise<void> {
  if (!props.project && SETTLE_API_ON) await ensureMySettlesBoot(recordTab.value).catch(() => undefined)
  const rows = union.value
  const hit = rows.find((a) => a.id === id) ?? rows.find((a) => applyBatchKey(a) === id)
  detailKey.value = hit ? applyBatchKey(hit) : id
}
function openRow(id: string): void { void openDetail(id) }
function onApplyAct(row: ApplyBatchRow, k: string): void {
  if (k === 'del') askDelete(row.rows)
  else if (k === 'detail') openRow(row.rows[0]?.id ?? row.key)
}

// —— 动作弹窗 (写动作统一 saving 忙态防重 + 行内错误条, err 文案来自数据层 throw 双轨同源) ——
const saving = ref(false)
const listErr = ref('') // 页签①写动作错误条
const {
  selectedBatches, submitBlock, deleteBlock, submitBatchAsk, noAccount,
  askSubmitBatch, confirmSubmitBatch, askDeleteBatch,
} = useSettleBatchOps({
  selectedKeys, allBatches, saving, listErr, holds: auth.hasPoint, bills: SETTLE_BILLS,
  supHasAcct, liveRows, submitDraft: submitDraftBatch, afterWrite, askDelete,
})
const batchSummary = computed(() => batchSelectionSummary(selectedBatches.value))
const passId = ref('')
const passTarget = computed(() => union.value.find((a) => a.id === passId.value) ?? null)
/** 通过目标所属整批 (批内单号升序); 待供应商确认多家时管理员逐家代确认 */
const passBatch = computed<SettleApply[]>(() => {
  const t = passTarget.value
  return t ? (groupApplyBatches(union.value).find((b) => b.key === applyBatchKey(t))?.rows ?? [t]) : []
})
const passProxyBatch = computed(() => passTarget.value?.state === APPLY_STATES.sup && passBatch.value.length > 1)
const passConfirmNames = computed(() => passBatch.value.filter((r) => !r.supplierConfirmed)
  .map((r) => r.supplierName || supName(r.sup)).join('、'))
const passHead = computed(() => {
  const t = passTarget.value
  return !t ? '' : passBatch.value.length > 1 ? `${batchLabel(applyBatchKey(t))}（${passBatch.value.length} 家）` : t.id
})
const passErr = ref('')
const passNote = ref('')
const passGoNext = ref(false)
const rejectId = ref('')
const rejectNote = ref('')
const rejectMsg = ref('')
const forceReturnConfirmId = ref('')
const forceReturnErr = ref('')
const forceReturnTarget = computed(() => union.value.find((a) => a.id === forceReturnConfirmId.value) ?? null)
const rejectTarget = computed(() => union.value.find((a) => a.id === rejectId.value) ?? null)
/** 驳回确认框列受影响供应商 (整批) */
const rejectRows = computed<SettleApply[]>(() => {
  const t = rejectTarget.value
  if (!t) return []
  return groupApplyBatches(union.value).find((b) => b.key === applyBatchKey(t))?.rows ?? [t]
})
const { isDirty: rejectDirty } = useFormDirty(
  () => ({ rejectNote: rejectNote.value }),
  () => !!rejectTarget.value,
)

/** 上下翻单与连审队列（抽出至 useSettleDetailNav 守 800 行线） */
const { detailNav, nextApprovableKey, stepDetail, advanceAfterPass } = useSettleDetailNav({
  detailKey,
  filtered,
  hasPoint: auth.hasPoint,
  meName: () => auth.account?.name ?? '',
  isAdmin: () => auth.isAdminSession(),
})

/** 供应商有没有开号 —— 结算确认、上传盖章件与发票都要他本人操作(判据口径见 diff-R13 §1.7)。
 *  服务端下发的行值优先: SYS_ACCOUNTS 要 /sysadmin/users (user.manage 才可读), PM 拿到的是空表,
 *  拿它判会把有号的也判成没号 —— 那格只作 mock 轨/历史行的回落。 */
function supHasAcct(a: SettleApply): boolean {
  return a.supAccount ?? supHasAccountOf(SYS_ACCOUNTS, a.sup)
}

function nextLabel(a: SettleApply): string {
  const i = SETTLE_FLOW.indexOf(a.state)
  return (SETTLE_FLOW[i + 1] ?? '').replace(/^待/, '')
}
/** 通过后转入的下一节点经办角色(待商务审批→供应商), 末节点通过转已结算兜底取财务 */
function nextRole(a: SettleApply | null): string {
  if (!a) return ''
  return NODE_ROLE[SETTLE_FLOW[SETTLE_FLOW.indexOf(a.state) + 1] ?? '']?.[1] ?? '财务'
}

function startPass(rows: SettleApply[], note = '', goNext = false): void {
  const raw = rows[0]
  if (!raw) return
  const live = liveRowOf(raw.id) ?? raw
  passNote.value = note
  passGoNext.value = goNext
  // 高风险终审（财务通过 → 已结算）保留二次确认；其余节点直接内联通过
  if (live.state === APPLY_STATES.fin) {
    passId.value = live.id
    passErr.value = ''
    return
  }
  void executePass(rows, note, goNext)
}
function startReject(rows: SettleApply[], note = ''): void {
  const raw = rows[0]
  if (!raw) return
  const live = liveRowOf(raw.id) ?? raw
  if (live.state === APPLY_STATES.done) {
    if (note.trim()) {
      rejectNote.value = note.trim()
      forceReturnConfirmId.value = live.id
      forceReturnErr.value = ''
      return
    }
    rejectId.value = live.id
    rejectNote.value = ''
    rejectMsg.value = ''
    return
  }
  if (note.trim()) {
    void executeReject(live, note.trim())
    return
  }
  rejectId.value = live.id
  rejectNote.value = ''
  rejectMsg.value = ''
}
/** 抽屉页脚 emit 交回的整批行 (回源到数据层活行, 防浅拷贝脏写) */
function drawerRows(): SettleApply[] { return liveRows(detailRows.value) }

/** 草稿批提交: 硬前置先查整批任一未开号 (点名该供应商, 整批留草稿); 就地落 */
async function runSubmit(rows: SettleApply[]): Promise<void> {
  if (saving.value) return
  const raws = liveRows(rows)
  const raw = raws[0]
  if (!raw) return
  const noAcc = raws.filter((r) => !supHasAcct(r))
  if (noAcc.length) { noAccount.value = noAcc; return }
  const bad = checkSettleAction(raw, 'submit', { supHasAccount: supHasAcct(raw) })
  if (bad) { listErr.value = bad; toast(bad, 'err'); return }
  saving.value = true
  listErr.value = ''
  try {
    await submitDraft(raw)
    toast('已提交')
    await afterWrite()
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e)
    const stale = msg.includes('数据类型或计价单位已变更')
    listErr.value = stale ? `${msg}（请点击「编辑」重新核对最新单位与单价后再提交）` : msg
    toast(listErr.value, 'err')
  } finally {
    saving.value = false
  }
}

// —— 撤回确认 (行内单张 + 批量两入口收成抽屉页脚整批一枚): 落回草稿并解锁明细 ——
const withdrawAsk = ref<SettleApply[] | null>(null)
function askWithdraw(rows: SettleApply[]): void {
  if (saving.value) return
  const raws = liveRows(rows)
  if (!raws.length) return
  withdrawAsk.value = raws
}
async function doWithdraw(rows: SettleApply[]): Promise<boolean> {
  const raw = rows[0]
  if (!raw) return false
  const bad = checkSettleAction(raw, 'withdraw', { supHasAccount: supHasAcct(raw) })
  if (bad) { listErr.value = bad; toast(bad, 'err'); return false }
  saving.value = true
  listErr.value = ''
  try {
    await withdrawApply(raw)
    toast('已撤回')
    await afterWrite()
    return true
  } catch (e) {
    listErr.value = e instanceof Error ? e.message : String(e)
    toast(listErr.value, 'err')
    return false
  } finally {
    saving.value = false
  }
}
async function confirmWithdraw(): Promise<void> {
  if (saving.value) return
  const rows = withdrawAsk.value
  if (!rows) return
  const ok = await doWithdraw(rows)
  if (ok) withdrawAsk.value = null
}

// —— 结算申请删除 (整批物理删): 行级/抽屉入口共用确认弹窗与风险详情 ——
const delTarget = ref<SettleApply[] | null>(null)
function askDelete(rows: SettleApply[]): void {
  if (saving.value) return
  delTarget.value = liveRows(rows)
}
async function confirmDel(): Promise<void> {
  if (saving.value) return
  const rows = delTarget.value
  if (!rows?.length) return
  saving.value = true
  const ok = await submitWithToast(() => deleteSettleApplies(rows), isDraftApplyRows(rows) ? '已删除草稿' : '已删除结算申请')
  saving.value = false
  if (!ok) return
  delTarget.value = null
  selectedKeys.value = []
  await afterWrite()
}

async function executePass(rows: SettleApply[], note: string, goNext: boolean): Promise<void> {
  if (saving.value) return
  const raw = rows[0] ? (liveRowOf(rows[0].id) ?? rows[0]) : undefined
  if (!raw) return
  const bad = checkSettleAction(raw, 'pass')
  if (bad) { passErr.value = bad; toast(bad, 'err'); return }
  const nextKey = goNext ? nextApprovableKey.value : ''
  const batch = rows.map((r) => liveRowOf(r.id) ?? r).sort((a, b) => String(a.id).localeCompare(String(b.id)))
  const targets = raw.state === APPLY_STATES.sup ? batch.filter((r) => !r.supplierConfirmed) : [raw]
  saving.value = true; passErr.value = ''
  try {
    for (const r of targets) await passApply(r, '', note)
    passId.value = ''; passNote.value = ''; passGoNext.value = false
    await afterWrite()
    toast('已通过')
    if (goNext) {
      toast(advanceAfterPass(nextKey) ? '已通过，已切换至下一条待审' : '已通过，待审单据已处理完')
    }
  } catch (e) {
    passErr.value = e instanceof Error ? e.message : String(e)
    toast(passErr.value, 'err')
  } finally { saving.value = false }
}
const confirmPass = (): Promise<void> => (passTarget.value ? executePass(passBatch.value, passNote.value, passGoNext.value) : Promise.resolve())
async function executeReject(raw: SettleApply, note: string): Promise<boolean> {
  if (saving.value) return false
  const bad = checkSettleAction(raw, 'reject', { note })
  if (bad) { rejectMsg.value = bad; forceReturnErr.value = bad; toast(bad, 'err'); return false }
  saving.value = true; forceReturnErr.value = ''
  try {
    await rejectApply(raw, note)
    rejectId.value = ''; forceReturnConfirmId.value = ''
    toast('已驳回，退回发起人')
    await afterWrite()
    return true
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e)
    rejectMsg.value = msg
    forceReturnErr.value = msg
    toast(msg, 'err')
    return false
  } finally {
    saving.value = false
  }
}
async function confirmReject(): Promise<void> {
  const raw = liveRowOf(rejectId.value)
  if (!raw) return
  const bad = checkSettleAction(raw, 'reject', { note: rejectNote.value })
  if (bad) { rejectMsg.value = bad; toast(bad, 'err'); return }
  await executeReject(raw, rejectNote.value.trim())
}
const confirmForceReturn = (): Promise<boolean> => { const r = liveRowOf(forceReturnConfirmId.value); return r ? executeReject(r, rejectNote.value.trim()) : Promise.resolve(false) }
// ③④ 月报下钻跳明细由父页转交进来 (recordRef.openDetail)
defineExpose({ openDetail })
</script>

<template>
  <!-- 记录模式: 双/三标签 PageTabs (flush, 页内二级签); 项目详情入口复用 SettleRecordBanner (量词「条」)+ 裸列表。
       Banner 位置 = PageTabs 默认槽第一子 (banner-pos: 签行下、列表之上) -->
  <OptionalPageTabs
    :enabled="!project && !hasFilterRail"
    :wrapper-class="project ? 'contents' : 'flex min-h-0 flex-1 flex-col gap-3'"
    :tabs="recordTabs"
    :active="recordTab"
    :badges="recordBadges"
    flush
    @select="selectRecordTab"
  >
    <!-- 项目详情入口横幅 (全量 actionable, 按记录计; 复用 SettleRecordBanner 折叠压缩) -->
    <SettleRecordBanner
      v-if="project"
      :rows="todo"
      unit="条"
      @open="openRow"
    />

    <!-- 记录模式横幅: 只数有动作的记录 (批) -->
    <SettleRecordBanner
      v-if="!project"
      :rows="actionRows"
      @open="openRow"
    />

    <div
      v-if="listErr"
      class="rounded-[10px] border border-down/30 bg-down/5 px-4 py-3 text-[13px] font-semibold text-down"
    >
      {{ listErr }}
    </div>

    <!-- 一卡两段 (ListPane, ADR 0018): 记录模式筛选迁至左侧筛选栏 (hide-top-bar), 批量操作统一收编底部悬浮栏 -->
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:selected="selectedKeys"
      header-filter
      :search-enabled="!!project || !hasFilterRail"
      :hide-top-bar="!project && hasFilterRail"
      :search-placeholder="SETTLE_SEARCH_PLACEHOLDER"
      :cols="applyCols"
      :rows="filtered"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(b: ApplyBatchRow) => b.key"
      selectable
      :empty-text="applyEmpty"
      :row-click="(b: ApplyBatchRow) => openRow(b.rows[0]?.id ?? b.key)"
      @act="onApplyAct"
      @reset="resetFilters"
    >
      <template #batch-actions>
        <span class="whitespace-nowrap text-[12px] font-normal text-ink-2">
          {{ batchSummary.applyCount }} 张申请 · 合计 ¥{{ money(batchSummary.total) }}
        </span>
        <button
          type="button"
          class="btn primary xs"
          :disabled="saving || !!submitBlock"
          :title="submitBlock || undefined"
          @click="askSubmitBatch"
        >
          批量提交
        </button>
        <button
          type="button"
          class="btn danger xs"
          :disabled="saving || !!deleteBlock"
          :title="deleteBlock || undefined"
          @click="askDeleteBatch"
        >
          批量删除
        </button>
        <span
          v-if="submitBlock || deleteBlock"
          class="text-[11.5px] font-semibold text-down"
        >
          <span v-if="submitBlock">批量提交：{{ submitBlock }}</span>
          <span v-if="submitBlock && deleteBlock"> · </span>
          <span v-if="deleteBlock">批量删除：{{ deleteBlock }}</span>
        </span>
      </template>
      <template
        v-if="project"
        #top-left
      >
        <button
          type="button"
          class="btn h-9"
          :class="!onlyApplied ? 'blue' : ''"
          @click="onlyApplied = !onlyApplied"
        >
          {{ onlyApplied ? '显示草稿/已回退' : '仅看已申请' }}
        </button>
      </template>
      <template #cell-proj="{ row }">
        <SettleProjectLink
          class="font-semibold"
          :proj-id="row.rows[0]?.proj ?? ''"
          :label="projName(row.rows[0]?.proj ?? '') || (row.rows[0]?.proj ?? '')"
        />
        <div class="mt-0.5 text-[11.5px] text-ink-3">
          {{ batchLabel(row.key) }}
        </div>
      </template>
      <template #cell-state="{ row }">
        <div class="flex flex-wrap items-center gap-1">
          <span
            class="badge"
            :class="applyTone(row.state)"
          >
            {{ row.state || '批内状态不一致' }}
          </span>
          <span
            v-if="actionKeys.has(row.key)"
            class="badge warn plain"
          >
            待你处理
          </span>
          <span
            v-if="recordTab === 'pending' && hasMineRow(row)"
            class="badge plain"
          >
            你发起的
          </span>
        </div>
      </template>
      <template #cell-sup="{ row }">
        <template v-if="row.sups.length > 1">
          <span class="font-semibold">{{ row.sups.length }} 家</span>
          <div class="mt-0.5 text-[11.5px] text-ink-3">
            {{ row.sups.join('、') }}
          </div>
        </template>
        <span v-else>{{ row.sups[0] ?? '' }}</span>
        <div
          v-if="project"
          class="mt-0.5 text-[11.5px] text-ink-3"
        >
          {{ batchLabel(row.key) }}
        </div>
      </template>
      <template #cell-month="{ row }">
        <div
          v-for="(m, i) in row.months"
          :key="m"
          :class="i > 0 ? 'text-ink-3' : ''"
        >
          {{ m }}
        </div>
      </template>
      <template #cell-payMonth="{ row }">
        <div
          v-for="(m, i) in row.payMonths"
          :key="m"
          :class="i > 0 ? 'text-ink-3' : ''"
        >
          {{ m }}
        </div>
      </template>
      <template #foot>
        <tr class="border-t border-line font-semibold text-ink">
          <td />
          <td
            :colspan="project ? 3 : 4"
            class="text-[13px]"
          >
            合计
          </td>
          <td class="num">
            {{ money(totalAmount) }}
          </td>
          <td colspan="3" />
        </tr>
      </template>
    </ListPane>
  </OptionalPageTabs>

  <!-- 明细 (整批 rows 传入, 大居中宽弹窗; 内联意见 + 上下翻单 + 连审) -->
  <SettleDetailModal
    :apply="detail"
    :rows="detailRows"
    :crumb="project ? '项目详情 / 结算申请' : '结算管理'"
    :nav="detailNav"
    :has-next-approvable="!!nextApprovableKey"
    :busy="saving"
    @close="detailKey = ''"
    @prev="stepDetail(-1)"
    @next="stepDetail(1)"
    @pass="(note, goNext) => startPass(detailRows, note, goNext)"
    @reject="(note) => startReject(detailRows, note)"
    @force-return="(note) => startReject(detailRows, note)"
    @submit="runSubmit(drawerRows())"
    @edit="emit('edit', drawerRows())"
    @edit-draft="emit('editBatch', drawerRows())"
    @del="askDelete(drawerRows())"
    @withdraw="askWithdraw(drawerRows())"
  />

  <!-- 已结算后驳回二次确认 (盖在详情宽弹窗之上) -->
  <ConfirmBox
    v-if="forceReturnTarget"
    :z-index="SETTLE_CUSTOMER_DETAIL_Z"
    :title="rejectModalTitle(forceReturnTarget.state)"
    :consequence="`将「${forceReturnTarget.id}」从已结算退回给发起人，改完须重走全链。原因：${rejectNote}`"
    ok-text="确认驳回"
    cancel-text="取消"
    ok-variant="danger"
    :busy="saving"
    @close="forceReturnConfirmId = ''"
    @ok="confirmForceReturn"
  >
    <div
      v-if="forceReturnErr"
      class="mt-2 text-[12.5px] font-semibold text-down"
    >
      {{ forceReturnErr }}
    </div>
  </ConfirmBox>

  <!-- 通过确认 (仅财务终审触发, 盖在详情宽弹窗之上) -->
  <ConfirmBox
    v-if="passTarget"
    :z-index="SETTLE_CUSTOMER_DETAIL_Z"
    :title="applyPassLabels(passTarget.state).title"
    :ok-text="applyPassLabels(passTarget.state).ok"
    cancel-text="取消"
    ok-variant="primary"
    :busy="saving"
    @close="passId = ''"
    @ok="confirmPass"
  >
    <div class="mt-1 text-[12.5px] text-ink-3">
      {{ passHead }}
    </div>
    <div class="mt-4 rounded-[10px] bg-info-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2">
      <template v-if="passTarget.state === APPLY_STATES.fin">
        财务通过后 <b>{{ passTarget.id }}</b> 进入终态「已结算」，金额
        <b>{{ money(applyTotal(passTarget)) }}</b> 元由供应商并入结算单发起。
      </template>
      <template v-else-if="passProxyBatch">
        将代以下未确认供应商确认：<b>{{ passConfirmNames || '—' }}</b>。
      </template>
      <template v-else>
        通过后转到「{{ nextLabel(passTarget) }}」（{{ nextRole(passTarget) }}）。
      </template>
    </div>
    <div
      v-if="passErr"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ passErr }}
    </div>
  </ConfirmBox>

  <!-- 驳回(意见必填) (2026-11-16 表单弹窗 Drawer 化: 有输入一律侧边 sm; 副题·后果段·必填语义 1:1 K4;
       2026-12-21 批: 列受影响供应商名单, 意见共用) -->
  <Drawer
    v-if="rejectTarget"
    :open="true"
    size="sm"
    :title="rejectModalTitle(rejectTarget.state)"
    :dirty="rejectDirty"
    :busy="saving"
    @close="rejectId = ''"
  >
    <template #subtitle>
      {{ rejectTarget.id }} · {{ rejectTarget.supplierName || rejectTarget.sup }}
    </template>

    <div class="space-y-3">
      <OaModalCard
        tone="accent"
        body-class="px-3.5 py-2.5 text-[12.5px] leading-[1.7] text-ink-2"
      >
        受影响供应商：{{ rejectRows.map((r) => r.supplierName || supName(r.sup)).join('、') }}
      </OaModalCard>

      <div class="rounded-[8px] border border-warn/30 bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.7] text-ink-2">
        <template v-if="rejectTarget.state === APPLY_STATES.done">
          这张申请会从「已结算」退回给发起人，改完要<b class="text-ink">重新走一遍</b>全部审批节点。
        </template>
        <template v-else>
          <b class="text-ink">驳回一律回到发起人（PM）</b>，不退回上一节点。
        </template>
      </div>

      <OaModalCard>
        <OaFormField
          label="意见"
          required
          :error="rejectMsg"
        >
          <OaTextarea
            v-model="rejectNote"
            :placeholder="rejectTarget.state === APPLY_STATES.done ? '如：数量与客户口径不一致' : '如：付款方式改为月末全付'"
          />
        </OaFormField>
      </OaModalCard>
    </div>

    <template
      v-if="rejectMsg"
      #footer-hint
    >
      <span class="font-semibold text-down">{{ rejectMsg }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="rejectId = ''"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn danger"
          :disabled="saving"
          @click="confirmReject"
        >
          <Ban class="h-3.5 w-3.5" /> 驳回
        </button>
      </div>
    </template>
  </Drawer>
  <SettleBatchSubmitModal
    :batches="submitBatchAsk"
    :busy="saving"
    @close="submitBatchAsk = null"
    @ok="confirmSubmitBatch"
  />

  <SettleNoAccountModal
    :rows="noAccount"
    @close="noAccount = null"
  />

  <SettleApplyDeleteModal
    :rows="delTarget"
    :busy="saving"
    @close="delTarget = null"
    @ok="confirmDel"
  />

  <SettleWithdrawConfirm
    :rows="withdrawAsk"
    :busy="saving"
    @close="withdrawAsk = null"
    @ok="confirmWithdraw"
  />
</template>
