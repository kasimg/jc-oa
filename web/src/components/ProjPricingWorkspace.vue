<script setup lang="ts">
// 项目宽屏双表计价工作区 (ProjNewModal / ProjEditDrawer 共用):
// 上表 = 客户计价行；中间 = 可收起的「快捷拆分」按行补齐缺失预设；下表 = 执行计价明细 + 常驻手动添加工具栏。
// 可选拆分语义: 新建行默认零明细, 支持只保存客户报价; 行号仅用于显示, 归属由 _uid / src.id 锁定。
import { computed, reactive, shallowRef, watch } from 'vue'
import { Check, ChevronDown, ChevronRight, Plus, Trash2, Zap } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import {
  addManualStage,
  buildBlankDetail,
  ensureRowUid,
  executionStageOptions,
  quickFillMissingStages,
  removeDetailFromStage,
  rowDisplayLabel,
  type BlockDraft,
  type DetailDraft,
  type RowDraft,
  type StageDraft,
} from '@/biz/projPricingDraft'

const props = defineProps<{
  blocks: BlockDraft[]
  mode: 'create' | 'edit'
  nameOf: (id: string) => string
  stagesOf: (id: string) => string[]
  typeOpts: Array<{ v: string; t: string }>
  unitOpts: Array<{ v: string; t: string }>
  acceptStageOpts: string[]
}>()

const emit = defineEmits<{
  addRow: [block: BlockDraft]
  delRow: [block: BlockDraft, index: number]
}>()

interface FlatSourceRow {
  uid: string
  block: BlockDraft
  row: RowDraft
  rowNo: number
  stageName: string
  presetStages: string[]
  label: string
}

interface FlatExecRow {
  key: string
  source: FlatSourceRow
  stageObj: StageDraft
  stage: string
  isPreset: boolean
  detail: DetailDraft
  detailIndex: number
}

const quickOpen = shallowRef(true)
const selectedSourceUid = shallowRef('')
const selectedStage = shallowRef('')
const manualError = shallowRef('')
const expandedCustomerMore = reactive<Record<string, boolean>>({})
const expandedExecMore = reactive<Record<string, boolean>>({})

const flatSources = computed<FlatSourceRow[]>(() => {
  const out: FlatSourceRow[] = []
  let seq = 1
  for (const block of props.blocks) {
    const stageName = props.nameOf(block.stageId)
    const presetStages = props.stagesOf(block.stageId)
    for (const row of block.rows) {
      const uid = ensureRowUid(row)
      out.push({
        uid,
        block,
        row,
        rowNo: seq,
        stageName,
        presetStages,
        label: rowDisplayLabel(row, seq, stageName),
      })
      seq++
    }
  }
  return out
})

// 单一来源行自动选中; 从 1 条扩至多条或原选中失效时重置为空, 强制用户明确选择来源
watch(() => flatSources.value.map((x) => x.uid), (uids, prevUids = []) => {
  if (uids.length === 1) {
    selectedSourceUid.value = uids[0]!
  } else if (uids.length > 1 && prevUids.length <= 1) {
    selectedSourceUid.value = ''
  } else if (selectedSourceUid.value && !uids.includes(selectedSourceUid.value)) {
    selectedSourceUid.value = ''
  }
}, { immediate: true })

const selectedSource = computed(() =>
  flatSources.value.find((x) => x.uid === selectedSourceUid.value) ?? null,
)

const sourceOptions = computed(() => [
  { v: '', t: flatSources.value.length > 1 ? '请选择来源客户计价行' : '暂无来源行' },
  ...flatSources.value.map((s) => ({ v: s.uid, t: s.label })),
])

const execStageSelectOpts = computed(() => {
  const preset = selectedSource.value?.presetStages ?? []
  return [
    { v: '', t: '请选择执行环节' },
    ...executionStageOptions(preset, props.acceptStageOpts),
  ]
})

const flatExecRows = computed<FlatExecRow[]>(() => {
  const out: FlatExecRow[] = []
  for (const source of flatSources.value) {
    const presetSet = new Set(source.presetStages)
    for (const stageObj of source.row.stages) {
      stageObj.details.forEach((detail, detailIndex) => {
        const dKey = detail._uid ?? `${source.uid}:${stageObj.stage}:${detailIndex}`
        out.push({
          key: `${source.uid}:${stageObj.stage}:${dKey}`,
          source,
          stageObj,
          stage: stageObj.stage,
          isPreset: presetSet.has(stageObj.stage),
          detail,
          detailIndex,
        })
      })
    }
  }
  return out
})

function hasStage(row: RowDraft, stage: string): boolean {
  return row.stages.some((s) => s.stage === stage && s.details.length > 0)
}

function missingPresetCount(source: FlatSourceRow): number {
  return source.presetStages.filter((st) => !hasStage(source.row, st)).length
}

function onQuickFill(source: FlatSourceRow): void {
  manualError.value = ''
  quickFillMissingStages(source.row, source.presetStages)
}

function onManualAdd(): void {
  manualError.value = ''
  if (!selectedSource.value) {
    manualError.value = '请先选择来源客户计价行'
    return
  }
  if (!selectedStage.value) {
    manualError.value = '请选择要添加的执行环节'
    return
  }
  const res = addManualStage(selectedSource.value.row, selectedStage.value)
  if (!res.ok) {
    manualError.value = res.message ?? '添加失败'
    return
  }
  selectedStage.value = ''
}

function onAddDetail(stageObj: StageDraft): void {
  manualError.value = ''
  stageObj.details.push(buildBlankDetail())
}

function onDelDetail(source: FlatSourceRow, stageObj: StageDraft, index: number): void {
  manualError.value = ''
  removeDetailFromStage(source.row, stageObj, index)
}

function toggleCustomerMore(uid: string): void {
  expandedCustomerMore[uid] = !expandedCustomerMore[uid]
}

function toggleExecMore(key: string): void {
  expandedExecMore[key] = !expandedExecMore[key]
}

const rowIndexInBlock = (b: BlockDraft, r: RowDraft): number => b.rows.indexOf(r)
const rowKeyLocked = (r: RowDraft): boolean => props.mode === 'edit' && r.keyLocked === true
const rowDeleteLocked = (r: RowDraft): boolean => props.mode === 'edit' && r.deleteLocked === true
const rootEl = shallowRef<HTMLElement | null>(null)

/** 聚焦计价表内首个待完善控件 (客户行或执行明细的数据类型/单位空值框) */
function focusFirstError(): void {
  const root = rootEl.value
  if (!root) return
  for (const el of root.querySelectorAll<HTMLElement>('.oas')) {
    const cur = (el.querySelector('.oas-cur')?.textContent ?? '').trim()
    if (!cur) {
      el.querySelector<HTMLInputElement>('.oas-inp')?.focus()
      return
    }
  }
}

defineExpose({ focusFirstError })
</script>

<template>
  <div
    ref="rootEl"
    class="space-y-3"
  >
    <!-- 上表: 客户计价行 -->
    <div
      v-if="!blocks.length"
      class="rounded-[8px] border border-dashed border-line-2 px-3 py-5 text-center text-[12.5px] text-ink-3"
    >
      尚未选择客户环节
    </div>

    <div
      v-for="(b, bi) in blocks"
      :key="b.stageId"
      class="rounded-[10px] border border-line-2 bg-page/40 p-3"
    >
      <div class="mb-2 flex flex-wrap items-center justify-between gap-2">
        <div class="flex flex-wrap items-center gap-1.5">
          <span class="text-[12.5px] font-semibold text-ink">
            客户环节 {{ bi + 1 }} · {{ nameOf(b.stageId) }}
          </span>
          <span
            v-for="s in stagesOf(b.stageId)"
            :key="s"
            class="badge plain"
          >预设：{{ s }}</span>
        </div>
        <div class="flex items-center gap-2">
          <span class="text-[12px] text-ink-3">{{ b.rows.length }} 条报价行</span>
          <button
            type="button"
            class="btn sm"
            @click="emit('addRow', b)"
          >
            <Plus class="h-[13px] w-[13px]" /> 增加计价行
          </button>
        </div>
      </div>

      <div
        data-testid="proj-pricing-table"
        class="overflow-x-auto rounded-[8px] border border-line-2 bg-bg"
      >
        <div class="min-w-[820px] text-[12px]">
          <div class="grid grid-cols-[56px_150px_120px_130px_110px_96px_64px_1fr] items-center border-b border-line bg-page/70 px-1 py-2 font-semibold text-ink-2">
            <span class="text-center">行号</span>
            <span class="px-1.5">数据类型 <span class="text-down">*</span></span>
            <span class="px-1.5">计价单位 <span class="text-down">*</span></span>
            <span class="px-1.5">承接单价（AR）</span>
            <span class="px-1.5">客户预估量</span>
            <span class="px-1.5">供应商人数</span>
            <span class="text-center">更多</span>
            <span class="px-2 text-right">操作</span>
          </div>

          <div
            v-for="r in b.rows"
            :key="ensureRowUid(r)"
            class="border-b border-line last:border-b-0"
            :class="r.disabled ? 'bg-page/40' : ''"
          >
            <div class="grid grid-cols-[56px_150px_120px_130px_110px_96px_64px_1fr] items-center px-1 py-2">
              <span class="text-center font-mono text-ink-2">
                #{{ flatSources.find((x) => x.uid === r._uid)?.rowNo ?? 1 }}
              </span>
              <div class="px-1">
                <input
                  v-if="rowKeyLocked(r)"
                  class="inp h-8 w-full bg-panel-2 text-[12px] text-ink-3"
                  :value="r.type"
                  :title="(r.keyLockReasons ?? []).join('、') || '已被客户结算引用'"
                  readonly
                >
                <OaSelect
                  v-else
                  v-model="r.type"
                  class="w-full"
                  size="md"
                  :options="typeOpts"
                />
              </div>
              <div class="px-1">
                <input
                  v-if="rowKeyLocked(r)"
                  class="inp h-8 w-full bg-panel-2 text-[12px] text-ink-3"
                  :value="r.unit"
                  :title="(r.keyLockReasons ?? []).join('、') || '已被客户结算引用'"
                  readonly
                >
                <OaSelect
                  v-else
                  v-model="r.unit"
                  class="w-full"
                  size="md"
                  :options="unitOpts"
                />
              </div>
              <div class="px-1">
                <input
                  v-model="r.ar"
                  class="inp h-8 w-full text-[12px]"
                  placeholder="客户 → 我司"
                >
              </div>
              <div class="px-1">
                <input
                  v-model="r.est"
                  class="inp h-8 w-full text-[12px]"
                >
              </div>
              <div class="px-1">
                <input
                  v-model="r.people"
                  class="inp h-8 w-full text-[12px]"
                >
              </div>
              <div class="text-center">
                <button
                  type="button"
                  class="text-[11.5px] font-medium text-accent hover:underline"
                  @click="toggleCustomerMore(ensureRowUid(r))"
                >
                  {{ expandedCustomerMore[ensureRowUid(r)] ? '收起' : '更多' }}
                </button>
              </div>
              <div class="flex flex-wrap items-center justify-end gap-2 px-2">
                <span
                  v-if="r.disabled"
                  class="badge plain"
                >已停用</span>
                <span
                  v-if="rowKeyLocked(r)"
                  class="text-[11px] text-ink-3"
                  :title="(r.keyLockReasons ?? []).join('、')"
                >{{ (r.keyLockReasons ?? [])[0] || '已锁定' }}</span>
                <button
                  v-if="mode === 'edit'"
                  type="button"
                  class="text-[11.5px] font-semibold text-accent hover:underline"
                  @click="r.disabled = !r.disabled"
                >
                  {{ r.disabled ? '恢复' : '停用' }}
                </button>
                <button
                  v-if="b.rows.length > 1 && !rowDeleteLocked(r)"
                  v-oa-tip="'删除本条计价行'"
                  type="button"
                  class="rounded-md border border-line bg-panel p-1 text-down"
                  @click="emit('delRow', b, rowIndexInBlock(b, r))"
                >
                  <Trash2 class="h-[13px] w-[13px]" />
                </button>
                <span
                  v-else-if="b.rows.length > 1 && rowDeleteLocked(r)"
                  class="text-[11px] text-ink-3"
                  :title="(r.deleteLockReasons ?? []).join('、')"
                >{{ (r.deleteLockReasons ?? [])[0] || '不可删' }}</span>
              </div>
            </div>

            <div
              v-show="expandedCustomerMore[ensureRowUid(r)]"
              class="grid grid-cols-1 gap-3 border-t border-line/70 bg-page/45 px-3 py-2 sm:grid-cols-2"
            >
              <label class="space-y-1">
                <span class="text-[11.5px] font-medium text-ink-2">队列</span>
                <input
                  v-model="r.queue"
                  class="inp h-8 w-full text-[12px]"
                  maxlength="100"
                  placeholder="选填，最多 100 字"
                >
              </label>
              <label class="space-y-1">
                <span class="text-[11.5px] font-medium text-ink-2">备注</span>
                <OaTextarea
                  v-model="r.remark"
                  :rows="1"
                  maxlength="500"
                  placeholder="选填，最多 500 字"
                />
              </label>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 中间: 可收起的快捷拆分 -->
    <div
      v-if="flatSources.length"
      data-testid="quick-split-section"
      class="rounded-[10px] border border-line bg-page/55"
    >
      <button
        type="button"
        data-testid="quick-split-toggle"
        class="flex w-full items-center justify-between px-3 py-2 text-left text-[12.5px] font-semibold text-ink hover:bg-page"
        @click="quickOpen = !quickOpen"
      >
        <span class="flex items-center gap-1.5">
          <component
            :is="quickOpen ? ChevronDown : ChevronRight"
            class="h-[14px] w-[14px] text-ink-3"
          />
          <Zap class="h-[13px] w-[13px] text-accent" />
          快捷拆分（按客户计价行补齐预设工序）
        </span>
        <span class="text-[11.5px] font-normal text-ink-3">
          {{ quickOpen ? '收起' : '展开' }} · 不影响已填明细与手动添加
        </span>
      </button>

      <div
        v-show="quickOpen"
        class="space-y-2 border-t border-line px-3 py-2.5"
      >
        <div
          v-for="src in flatSources"
          :key="src.uid"
          class="flex flex-wrap items-center justify-between gap-2 rounded-[8px] border border-line bg-bg px-3 py-2 text-[12px]"
        >
          <div class="flex flex-wrap items-center gap-1.5">
            <span class="font-semibold text-ink">{{ src.label }}</span>
            <span
              v-for="st in src.presetStages"
              :key="st"
              class="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[11px]"
              :class="hasStage(src.row, st) ? 'bg-accent/10 font-medium text-accent' : 'bg-page text-ink-3'"
            >
              <Check
                v-if="hasStage(src.row, st)"
                class="h-[11px] w-[11px]"
              />
              {{ st }}{{ hasStage(src.row, st) ? '（已添加）' : '' }}
            </span>
            <span
              v-if="!src.presetStages.length"
              class="text-[11.5px] text-ink-3"
            >无预设执行环节</span>
          </div>
          <button
            type="button"
            class="btn sm"
            :disabled="!src.presetStages.length || missingPresetCount(src) === 0"
            @click="onQuickFill(src)"
          >
            {{ missingPresetCount(src) === 0 ? '预设已齐备' : `补齐缺失环节（${missingPresetCount(src)}）` }}
          </button>
        </div>
      </div>
    </div>

    <!-- 下表: 执行计价明细 + 常驻手动添加栏 -->
    <div
      v-if="flatSources.length"
      class="space-y-2 rounded-[10px] border border-line-2 bg-bg p-3"
    >
      <div class="flex flex-wrap items-end justify-between gap-2">
        <div class="text-[12.5px] font-semibold text-ink">
          执行计价明细
          <span class="ml-1 text-[11.5px] font-normal text-ink-3">{{ flatExecRows.length }} 项</span>
        </div>
        <div
          data-testid="exec-manual-toolbar"
          class="flex flex-wrap items-end gap-2"
        >
          <div class="w-[240px] max-w-full">
            <label class="mb-1 block text-[11px] font-medium text-ink-2">来源客户计价行</label>
            <OaSelect
              v-model="selectedSourceUid"
              data-testid="exec-source-select"
              class="w-full"
              size="md"
              :options="sourceOptions"
              placeholder="请选择来源客户计价行"
            />
          </div>
          <div class="w-[180px] max-w-full">
            <label class="mb-1 block text-[11px] font-medium text-ink-2">执行环节</label>
            <OaSelect
              v-model="selectedStage"
              data-testid="exec-stage-select"
              class="w-full"
              size="md"
              :options="execStageSelectOpts"
              placeholder="请选择执行环节"
            />
          </div>
          <button
            type="button"
            data-testid="exec-manual-add-btn"
            class="btn sm primary"
            @click="onManualAdd"
          >
            <Plus class="h-[13px] w-[13px]" /> 手动添加执行环节
          </button>
        </div>
      </div>

      <p
        v-if="manualError"
        class="text-[12px] font-medium text-down"
        role="alert"
      >
        {{ manualError }}
      </p>

      <div
        data-testid="proj-exec-table"
        class="overflow-x-auto rounded-[8px] border border-line-2 bg-bg"
      >
        <div class="min-w-[920px] text-[12px]">
          <div class="grid grid-cols-[120px_200px_130px_100px_125px_100px_54px_1fr] items-center border-b border-line bg-page/70 px-1 py-2 font-semibold text-ink-2">
            <span class="px-1.5">执行环节</span>
            <span class="px-1.5">来源客户计价行</span>
            <span class="px-1.5">数据类型 <span class="text-down">*</span></span>
            <span class="px-1.5">计价单位 <span class="text-down">*</span></span>
            <span class="px-1.5">项目执行参考价（AP）</span>
            <span class="px-1.5">手填完成量</span>
            <span class="text-center">更多</span>
            <span class="px-2 text-right">操作</span>
          </div>

          <div
            v-if="!flatExecRows.length"
            class="px-3 py-5 text-center text-[12.5px] text-ink-3"
          >
            暂无执行计价明细，可直接保存客户报价，或通过上方手动添加／快捷拆分补齐工序
          </div>

          <div
            v-for="item in flatExecRows"
            :key="item.key"
            class="border-b border-line last:border-b-0"
            :class="item.detail.disabled || item.source.row.disabled ? 'bg-page/40' : ''"
          >
            <div class="grid grid-cols-[120px_200px_130px_100px_125px_100px_54px_1fr] items-center px-1 py-2">
              <div class="flex flex-wrap items-center gap-1 px-1.5">
                <span class="font-semibold text-ink">{{ item.stage }}</span>
                <span
                  v-if="!item.isPreset"
                  class="badge plain"
                >预设外</span>
              </div>
              <div
                class="truncate px-1.5 text-ink-2"
                :title="item.source.label"
              >
                {{ item.source.label }}
              </div>
              <div class="px-1">
                <input
                  v-if="mode === 'edit' && item.detail.keyLocked === true"
                  class="inp h-8 w-full bg-panel-2 text-[12px] text-ink-3"
                  :value="item.detail.type"
                  :title="(item.detail.keyLockReasons ?? []).join('、')"
                  readonly
                >
                <OaSelect
                  v-else
                  v-model="item.detail.type"
                  class="w-full"
                  size="md"
                  :options="typeOpts"
                />
              </div>
              <div class="px-1">
                <input
                  v-if="mode === 'edit' && item.detail.keyLocked === true"
                  class="inp h-8 w-full bg-panel-2 text-[12px] text-ink-3"
                  :value="item.detail.unit"
                  :title="(item.detail.keyLockReasons ?? []).join('、')"
                  readonly
                >
                <OaSelect
                  v-else
                  v-model="item.detail.unit"
                  class="w-full"
                  size="md"
                  :options="unitOpts"
                />
              </div>
              <div class="px-1">
                <input
                  v-model="item.detail.ap"
                  class="inp h-8 w-full text-[12px]"
                  placeholder="项目 → 供应商"
                >
              </div>
              <div class="px-1">
                <input
                  v-model="item.detail.doneManual"
                  class="inp h-8 w-full text-[12px]"
                >
              </div>
              <div class="text-center">
                <button
                  type="button"
                  class="text-[11.5px] font-medium text-accent hover:underline"
                  @click="toggleExecMore(item.key)"
                >
                  {{ expandedExecMore[item.key] ? '收起' : '更多' }}
                </button>
              </div>
              <div class="flex flex-wrap items-center justify-end gap-1.5 px-2">
                <span
                  v-if="item.detail.disabled"
                  class="badge plain"
                >已停用</span>
                <span
                  v-else-if="item.source.row.disabled"
                  class="text-[11px] text-ink-3"
                >父行已停用</span>
                <span
                  v-if="mode === 'edit' && item.detail.keyLocked === true"
                  class="text-[11px] text-ink-3"
                  :title="(item.detail.keyLockReasons ?? []).join('、')"
                >{{ (item.detail.keyLockReasons ?? [])[0] || '关键字段已锁定' }}</span>
                <button
                  type="button"
                  class="btn btn-xs"
                  @click="onAddDetail(item.stageObj)"
                >
                  <Plus class="h-[11px] w-[11px]" />明细
                </button>
                <button
                  v-if="mode === 'edit'"
                  type="button"
                  class="text-[11.5px] font-semibold text-accent hover:underline"
                  @click="item.detail.disabled = !item.detail.disabled"
                >
                  {{ item.detail.disabled ? '恢复' : '停用' }}
                </button>
                <button
                  v-if="!(mode === 'edit' && item.detail.deleteLocked === true)"
                  v-oa-tip="'移除本条执行明细'"
                  type="button"
                  class="rounded-md border border-line bg-panel p-1 text-down"
                  @click="onDelDetail(item.source, item.stageObj, item.detailIndex)"
                >
                  <Trash2 class="h-[12px] w-[12px]" />
                </button>
                <span
                  v-else
                  class="text-[11px] text-ink-3"
                  :title="(item.detail.deleteLockReasons ?? []).join('、')"
                >{{ (item.detail.deleteLockReasons ?? [])[0] || '不可移除' }}</span>
              </div>
            </div>

            <div
              v-show="expandedExecMore[item.key]"
              class="grid grid-cols-1 gap-3 border-t border-line/70 bg-page/45 px-3 py-2 sm:grid-cols-2"
            >
              <label class="space-y-1">
                <span class="text-[11.5px] font-medium text-ink-2">队列</span>
                <input
                  v-model="item.detail.queue"
                  class="inp h-8 w-full text-[12px]"
                  maxlength="100"
                  placeholder="选填，最多 100 字"
                >
              </label>
              <label class="space-y-1">
                <span class="text-[11.5px] font-medium text-ink-2">计价备注</span>
                <input
                  v-model="item.detail.remark"
                  class="inp h-8 w-full text-[12px]"
                  maxlength="500"
                  placeholder="选填，最多 500 字"
                >
              </label>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
