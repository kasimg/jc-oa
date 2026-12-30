<script setup lang="ts">
// 基地内部结算更正留痕抽屉 (V459 ticket 05):
// - 展示月单明细全部 CREATE_LINE / UPDATE_LINE / DELETE_LINE 留痕记录
// - 列出操作人、时间、必填原因、月单总额前后变动与明细前后快照
import { computed } from 'vue'
import { History, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { effectiveText, moneyFormat } from '@/biz/money'
import {
  internalSettleActionBadge,
  type InternalSettleLog,
} from '@/data/baseOperatingInternalSettle'

const props = defineProps<{
  titleSuffix: string
  logs: InternalSettleLog[]
}>()

const open = defineModel<boolean>('open', { default: false })

interface ParsedSnap {
  comboText?: string
  approvedQty?: string
  unitPrice?: string
  coef?: number
  bonus?: string
  lineAmount?: string
  remark?: string
}

function parseSnap(raw: string | null): ParsedSnap | null {
  if (!raw) return null
  try {
    return JSON.parse(raw) as ParsedSnap
  } catch {
    return null
  }
}

function formatSnap(raw: string | null): string {
  const s = parseSnap(raw)
  if (!s) return '—'
  const parts = [
    s.comboText ?? '',
    `量 ${s.approvedQty ?? '0'}`,
    `单价 ${effectiveText(s.unitPrice ?? '0', '0.00')}`,
    `系数 ${s.coef ?? 100}%`,
    `奖惩 ${moneyFormat(s.bonus ?? '0')}`,
    `入账 ${moneyFormat(s.lineAmount ?? '0')} 元`,
  ].filter(Boolean)
  return parts.join(' · ')
}

const rows = computed(() =>
  props.logs.map((l) => ({
    ...l,
    tone: internalSettleActionBadge(l.action),
    beforeText: formatSnap(l.beforeSnapshot),
    afterText: formatSnap(l.afterSnapshot),
  })),
)
</script>

<template>
  <Drawer
    :open="open"
    size="lg"
    :title="`内部结算更正留痕 · ${titleSuffix}`"
    @close="open = false"
  >
    <div
      v-if="!rows.length"
      class="mt-8 flex flex-col items-center text-center text-ink-3"
    >
      <History class="h-8 w-8 opacity-40" />
      <p class="mt-2 text-[13px]">
        暂无更正留痕记录
      </p>
    </div>

    <div
      v-else
      class="mt-4 space-y-3"
    >
      <div
        v-for="row in rows"
        :key="row.id"
        class="rounded-[9px] border border-line bg-surface p-3.5 text-[12.5px]"
      >
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div class="flex items-center gap-2">
            <span :class="['badge', row.tone]">{{ row.actionText }}</span>
            <span class="font-semibold text-ink">{{ row.operatorName || '系统' }}</span>
          </div>
          <span class="tabular-nums text-[12px] text-ink-3">{{ row.createdAt }}</span>
        </div>

        <div class="mt-2 text-ink-2">
          <span class="text-ink-3">原因：</span>{{ row.reason || '—' }}
        </div>

        <div class="mt-2 rounded-[7px] bg-surface-2 px-3 py-2 text-[12px] text-ink-2 space-y-1">
          <div class="tabular-nums">
            <span class="text-ink-3">月单总额：</span>
            {{ moneyFormat(row.headerTotalBefore) }} 元 → <b class="text-ink">{{ moneyFormat(row.headerTotalAfter) }} 元</b>
          </div>
          <div v-if="row.beforeSnapshot">
            <span class="text-ink-3">变更前：</span>{{ row.beforeText }}
          </div>
          <div v-if="row.afterSnapshot">
            <span class="text-ink-3">变更后：</span>{{ row.afterText }}
          </div>
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-4 w-4" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
