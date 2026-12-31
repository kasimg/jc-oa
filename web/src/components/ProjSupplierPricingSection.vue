<script setup lang="ts">
// 单家已挂载供应商的计价明细与价格区间分组卡片（供 ProjSupplierPricingWideModal 纵向分组复用）
import { computed, shallowRef } from 'vue'
import { ChevronDown, ChevronRight, History, Plus, RotateCcw, Trash2 } from 'lucide-vue-next'
import OaDateField from '@/components/OaDateField.vue'
import PriceChangeReasonField from '@/components/PriceChangeReasonField.vue'
import { comboApText, dayAfter } from '@/biz/pricing'
import { effectiveText } from '@/biz/money'
import { decFieldError } from '@/biz/validators'
import {
  comboTextOf,
  createNewStagedRange,
  effectiveDraftAp,
  isSupplierGroupDirty,
  rowUsesRanges,
  type StagedRange,
  type SupplierGroupDraft,
  type SupplierItemDraft,
} from '@/biz/supplierPricingDraft'
import { getPaletteByOffset, getPaletteToken, useModalPalette } from '@/composables/useModalForm'
import type { PricingLog } from '@/data/projects'
import { toast } from '@/stores/toast'

const props = defineProps<{
  group: SupplierGroupDraft
  needsReason: boolean
  pricingLogs: PricingLog[]
  saving: boolean
  focused?: boolean
  paletteIndex?: number
  hideAr?: boolean
  hideAp?: boolean
}>()

const modalPalette = useModalPalette()
const groupToken = computed(() => {
  const start = modalPalette?.startKey() ?? 'business'
  return getPaletteToken(getPaletteByOffset(start, props.paletteIndex ?? 0))
})

const emit = defineEmits<{
  openHistory: [payload: { detailId: string; label: string }]
  updateReason: [reason: string]
}>()

const logsOpen = shallowRef(false)

const checkedCount = computed(() => props.group.rows.filter((r) => r.checked).length)
const dirty = computed(() => isSupplierGroupDirty(props.group))

const blocks = computed(() => {
  const out: { key: string; name: string; rows: SupplierItemDraft[] }[] = []
  for (const r of props.group.rows) {
    if (r.legacy) continue
    const hit = out.find((g) => g.key === r.csId)
    if (hit) hit.rows.push(r)
    else out.push({ key: r.csId, name: r.csName || r.csId || '—', rows: [r] })
  }
  const legacy = props.group.rows.filter((r) => r.legacy)
  if (legacy.length) out.push({ key: '__legacy', name: '历史条目', rows: legacy })
  return out
})

function toggleRow(row: SupplierItemDraft): void {
  if (row.checked && row.mounted && row.unmountLocked) {
    toast(row.unmountLockReasons.join('、') || '存在未完结结算申请，暂不可取消挂载', 'err')
    return
  }
  row.checked = !row.checked
}

function addRange(row: SupplierItemDraft): void {
  if (!row.checked) row.checked = true
  row.ranges.push(createNewStagedRange(row))
}

function removeRange(row: SupplierItemDraft, rg: StagedRange): void {
  if (rg.origIdx === null) {
    const idx = row.ranges.indexOf(rg)
    if (idx >= 0) row.ranges.splice(idx, 1)
    return
  }
  rg.deleted = true
  rg.editing = false
}

function restoreRange(rg: StagedRange): void {
  rg.deleted = false
}

function priceErr(raw: string): string {
  return decFieldError(raw, '需为非负数字', '不能为负数')
}

function effectivePriceLabel(row: SupplierItemDraft): string {
  const ap = effectiveDraftAp(row)
  return ap == null ? '当前无生效价' : `当前生效 ¥${effectiveText(ap)}`
}

function alignHint(rg: StagedRange): string {
  if (!rg.from || rg.from.slice(8, 10) === '01') return ''
  return `起始日 ${rg.from} 非自然月 1 日（不拦截保存）`
}
</script>

<template>
  <section
    data-test="sup-pricing-group"
    :data-sup-id="group.supId"
    class="relative rounded-[10px] border bg-bg transition-colors"
    :class="focused ? 'border-accent/60' : 'border-line-2'"
    :style="{ borderLeftWidth: '3.5px', borderLeftColor: focused ? groupToken.color : groupToken.barSoft }"
  >
    <!-- 供应商分组头 -->
    <div
      class="flex flex-wrap items-center justify-between gap-2 rounded-tr-[9px] border-b border-line px-4 py-2 transition-colors"
      :class="focused ? '' : 'bg-page/55'"
      :style="focused ? { backgroundColor: groupToken.soft } : undefined"
    >
      <div class="flex min-w-0 items-center gap-2">
        <span
          class="h-[7px] w-[7px] shrink-0 rounded-full"
          :style="{ backgroundColor: groupToken.color }"
        />
        <span class="truncate text-[13px] font-bold text-ink">{{ group.supName }}</span>
        <span class="badge plain">已挂 {{ checkedCount }} 项</span>
        <span
          v-if="dirty"
          data-test="sup-dirty-badge"
          class="badge warn"
        >未保存修改</span>
      </div>
      <button
        type="button"
        data-test="sup-logs-toggle"
        class="oa-act inline-flex items-center gap-1 text-[12px] text-ink-2 hover:text-accent"
        @click="logsOpen = !logsOpen"
      >
        <component
          :is="logsOpen ? ChevronDown : ChevronRight"
          class="h-3.5 w-3.5"
        />
        <History class="h-3.5 w-3.5" />
        <span>调价留痕（{{ pricingLogs.length }}）</span>
      </button>
    </div>

    <!-- 该供应商的项目内调价留痕折叠区 -->
    <div
      v-if="logsOpen"
      data-test="sup-pricing-logs"
      class="border-b border-line bg-page/40 px-4 py-2.5 text-[12px]"
    >
      <div
        v-if="!pricingLogs.length"
        class="text-ink-3"
      >
        暂无该供应商的调价留痕
      </div>
      <div
        v-else
        class="flex max-h-[140px] flex-col gap-1 overflow-y-auto"
      >
        <div
          v-for="(log, idx) in pricingLogs"
          :key="idx"
          class="flex flex-wrap items-baseline justify-between gap-2 border-b border-line/60 pb-1 last:border-b-0 last:pb-0"
        >
          <span class="text-ink-2">
            <b class="text-ink">{{ log.act }}</b>
            <template v-if="log.to"> · {{ log.to }}</template>
          </span>
          <span class="shrink-0 text-[11.5px] text-ink-3">
            {{ log.who }} · {{ log.at }}
          </span>
        </div>
      </div>
    </div>

    <!-- 执行计价明细表 -->
    <div class="px-4 py-3">
      <div
        v-if="!blocks.length"
        class="rounded-[8px] border border-line px-4 py-4 text-center text-[12.5px] text-ink-3"
      >
        当前项目尚未配置执行计价明细
      </div>
      <template v-else>
        <div class="grid grid-cols-[28px_76px_80px_44px_120px_1fr_86px_170px_70px_112px] gap-2 border-b border-line pb-1.5 text-[12px] font-semibold text-ink-2">
          <span>挂载</span>
          <span>执行环节</span>
          <span>数据类型</span>
          <span>单位</span>
          <span>队列</span>
          <span>备注</span>
          <span class="text-right">项目执行价</span>
          <span>供应商执行参考价</span>
          <span class="text-right">已完成量</span>
          <span class="text-right">区间与记录</span>
        </div>

        <div
          v-for="block in blocks"
          :key="block.key"
          class="mt-3"
        >
          <div class="mb-1.5 text-[12px] font-semibold text-ink-3">
            {{ block.name }}
          </div>
          <div
            v-for="row in block.rows"
            :key="row.key"
            data-test="sup-pricing-item"
            :data-item-key="row.key"
            class="border-b border-line/70 py-2 last:border-b-0"
          >
            <div class="grid grid-cols-[28px_76px_80px_44px_120px_1fr_86px_170px_70px_112px] items-center gap-2 text-[13px]">
              <input
                type="checkbox"
                data-test="sup-item-check"
                class="h-4 w-4 accent-accent disabled:cursor-not-allowed disabled:opacity-50"
                :checked="row.checked"
                :disabled="saving || (row.mounted && row.unmountLocked && row.checked)"
                @change="toggleRow(row)"
              >
              <span class="min-w-0 break-words text-ink">
                {{ row.stage || '—' }}
                <span
                  v-if="row.mounted && row.unmountLocked"
                  class="block text-[11.5px] font-normal text-warn"
                >{{ row.unmountLockReasons[0] || '存在未完结结算申请，暂不可取消挂载' }}</span>
              </span>
              <span class="min-w-0 break-words text-ink">{{ row.type || '—' }}</span>
              <span class="text-ink">{{ row.unit || '—' }}</span>
              <span class="min-w-0 break-words text-ink-2">{{ row.queue || '—' }}</span>
              <span class="min-w-0 truncate text-ink-2">{{ row.remark || '—' }}</span>
              <span class="text-right font-semibold tabular-nums text-ink">{{ hideAp ? '—' : (row.legacy ? '—' : comboApText(row.projectAp)) }}</span>

              <!-- 已有价格区间时显示当前生效价（调价走区间维护）；无区间时可直接编辑执行参考价 -->
              <div>
                <div
                  v-if="hideAp"
                  class="px-2 py-1 text-right text-[12px] text-ink-3"
                >
                  —
                </div>
                <div
                  v-else-if="rowUsesRanges(row)"
                  data-test="sup-item-effective-price"
                  class="flex items-center justify-between gap-1 rounded-[6px] border border-line bg-page/70 px-2 py-1 text-[12px] font-semibold tabular-nums text-ink"
                >
                  <span class="truncate">{{ effectivePriceLabel(row) }}</span>
                </div>
                <input
                  v-else
                  v-model="row.ap"
                  data-test="sup-item-flat-ap"
                  class="inp h-8 w-full text-right text-[12.5px] tabular-nums"
                  :class="{ 'border-down': row.checked && !!priceErr(row.ap) }"
                  placeholder="留空=价未定"
                  :disabled="saving || !row.checked"
                >
              </div>

              <span class="text-right tabular-nums text-ink-2">{{ row.checked ? row.done : '—' }}</span>

              <div class="flex items-center justify-end gap-2">
                <button
                  v-if="row.checked"
                  type="button"
                  data-test="sup-item-add-range"
                  class="oa-act text-[12px] font-medium text-accent hover:underline"
                  :disabled="saving"
                  @click="addRange(row)"
                >
                  <Plus class="inline h-3 w-3" />区间
                </button>
                <button
                  v-if="row.comboId"
                  type="button"
                  data-test="sup-item-history"
                  class="oa-act text-[12px] text-ink-2 hover:text-accent"
                  @click="emit('openHistory', { detailId: row.comboId, label: `${group.supName} · ${comboTextOf(row.type, row.unit, row.stage)}` })"
                >
                  记录
                </button>
              </div>
            </div>

            <!-- 该条目的价格区间列表（行内查看 / 编辑 / 新增 / 删除，保留其他区间） -->
            <div
              v-if="row.checked && row.ranges.length"
              data-test="sup-item-ranges"
              class="mt-2 ml-[28px] space-y-1.5 rounded-[8px] border border-line bg-page/55 p-2.5"
            >
              <template
                v-for="(rg, rIdx) in row.ranges"
                :key="rg.key"
              >
                <!-- 已标记删除的原区间（保存前可撤销） -->
                <div
                  v-if="rg.deleted"
                  data-test="sup-range-deleted"
                  class="flex items-center justify-between gap-2 rounded bg-down-soft/40 px-2.5 py-1 text-[12px] text-ink-3 line-through"
                >
                  <span>待删除：{{ rg.from }} ~ {{ rg.to }}（AP {{ rg.ap || '待定' }}）</span>
                  <button
                    type="button"
                    class="oa-act inline-flex items-center gap-1 text-[12px] text-accent no-underline hover:underline"
                    :disabled="saving"
                    @click="restoreRange(rg)"
                  >
                    <RotateCcw class="h-3 w-3" />撤销删除
                  </button>
                </div>

                <!-- 行内编辑态 -->
                <div
                  v-else-if="rg.editing"
                  data-test="sup-range-editor"
                  class="rounded-[7px] border border-accent/40 bg-bg p-2.5"
                >
                  <div class="grid grid-cols-2 gap-2 md:grid-cols-6">
                    <div>
                      <div class="mb-0.5 text-[11.5px] font-medium text-ink-3">
                        起始日期 *
                      </div>
                      <OaDateField
                        v-model="rg.from"
                        data-test="range-from"
                        class="h-8 w-full text-[12.5px]"
                      />
                    </div>
                    <div>
                      <div class="mb-0.5 text-[11.5px] font-medium text-ink-3">
                        结束日期 *
                      </div>
                      <OaDateField
                        v-model="rg.to"
                        data-test="range-to"
                        class="h-8 w-full text-[12.5px]"
                      />
                    </div>
                    <div v-if="!hideAp">
                      <div class="mb-0.5 text-[11.5px] font-medium text-ink-3">
                        执行价 AP
                      </div>
                      <input
                        v-model="rg.ap"
                        data-test="range-ap"
                        class="inp h-8 w-full text-right text-[12.5px] tabular-nums"
                        :class="{ 'border-down': !!priceErr(rg.ap) }"
                        placeholder="留空=待定"
                      >
                    </div>
                    <div v-if="!hideAr">
                      <div class="mb-0.5 text-[11.5px] font-medium text-ink-3">
                        承接价 AR
                      </div>
                      <input
                        v-model="rg.ar"
                        data-test="range-ar"
                        class="inp h-8 w-full text-right text-[12.5px] tabular-nums"
                        :class="{ 'border-down': !!priceErr(rg.ar) }"
                        placeholder="选填"
                      >
                    </div>
                    <div>
                      <div class="mb-0.5 text-[11.5px] font-medium text-ink-3">
                        备注
                      </div>
                      <input
                        v-model="rg.note"
                        data-test="range-note"
                        class="inp h-8 w-full text-[12.5px]"
                        placeholder="可选说明"
                      >
                    </div>
                    <div class="flex items-end justify-end gap-2">
                      <button
                        type="button"
                        data-test="range-done-edit"
                        class="btn xs"
                        @click="rg.editing = false"
                      >
                        收起
                      </button>
                      <button
                        type="button"
                        data-test="range-delete-btn"
                        class="oa-act inline-flex items-center gap-0.5 text-[12px] text-down hover:underline"
                        :disabled="saving"
                        @click="removeRange(row, rg)"
                      >
                        <Trash2 class="h-3 w-3" />删除
                      </button>
                    </div>
                  </div>
                  <div
                    v-if="alignHint(rg)"
                    class="mt-1 text-[11.5px] text-warn"
                  >
                    {{ alignHint(rg) }}
                  </div>
                </div>

                <!-- 区间摘要行 -->
                <div
                  v-else
                  data-test="sup-range-row"
                  class="flex flex-wrap items-center justify-between gap-2 rounded bg-bg px-2.5 py-1.5 text-[12.5px]"
                >
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="font-mono tabular-nums text-ink">{{ rg.from }} ~ {{ rg.to }}</span>
                    <span class="font-semibold tabular-nums text-accent">
                      {{ rg.ap.trim() === '' ? '价未定' : `¥${effectiveText(Number(rg.ap))}` }}
                    </span>
                    <span
                      v-if="rIdx > 0 && !row.ranges[rIdx - 1]?.deleted && dayAfter(row.ranges[rIdx - 1]!.to) === rg.from"
                      class="badge up"
                    >接续</span>
                    <span
                      v-if="rg.origIdx === null"
                      class="badge info"
                    >新增</span>
                    <span
                      v-if="rg.note"
                      class="text-[12px] text-ink-3"
                    >{{ rg.note }}</span>
                  </div>
                  <div class="flex items-center gap-2.5">
                    <button
                      type="button"
                      data-test="range-edit-btn"
                      class="oa-act text-[12px] font-medium text-accent hover:underline"
                      :disabled="saving"
                      @click="rg.editing = true"
                    >
                      编辑
                    </button>
                    <button
                      type="button"
                      data-test="range-delete-btn"
                      class="oa-act text-[12px] font-medium text-down hover:underline"
                      :disabled="saving"
                      @click="removeRange(row, rg)"
                    >
                      删除
                    </button>
                  </div>
                </div>
              </template>
            </div>
          </div>
        </div>
      </template>

      <!-- 该供应商的调价原因输入与错误反馈 -->
      <div class="mt-3 border-t border-line/70 pt-3">
        <PriceChangeReasonField
          :model-value="group.reason"
          :required="needsReason"
          :placeholder="needsReason ? '本次修改了已有执行参考价/区间，必须填写调价原因' : '选填调价原因（仅修改已有价格/区间时必填）'"
          @update:model-value="emit('updateReason', $event)"
        />
        <div
          v-if="group.error"
          data-test="sup-pricing-error"
          class="mt-2 text-[12.5px] font-semibold text-down"
        >
          {{ group.error }}
        </div>
      </div>
    </div>
  </section>
</template>
