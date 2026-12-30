<script setup lang="ts">
// 项目详情 · 概览「全期预估与经营核算」区 (operating-accounts ticket 07):
// 读 GET /api/projectForecast?project=<code>; 服务端字段脱敏 (hiddenColumns.projectForecast) 裁掉的收入侧键整项不渲染,
// 支出侧按结算台账口径对 PM/执行侧可见. 写入口只给持有 projectForecast.edit 点者.
// shortcut: 历史调整按时间倒序全量平铺 (项目级数据量小, 暂不分页); 超过 50 条时补分页/折叠.
import { computed, ref, watch } from 'vue'
import { Pencil } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import KvSection from '@/components/KvSection.vue'
import type { KvItem } from '@/components/KvSection.vue'
import ProjForecastDrawer from '@/components/ProjForecastDrawer.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { accountingStateTone, buildForecastKv, forecastMoney, resultStateTone } from '@/biz/projectForecast'
import {
  FORECAST_API_ON, FORECAST_HIDDEN, FORECAST_ROWS, forecastTag, loadProjectForecast,
} from '@/data/projectForecast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { moneyText } from '@/utils/format'

const props = defineProps<{ projectCode: string }>()
const auth = useAuthStore()

const row = computed(() => FORECAST_ROWS[props.projectCode] ?? null)
const hidden = computed(() => new Set(FORECAST_HIDDEN[props.projectCode] ?? []))
const kv = computed<KvItem[]>(() => (row.value ? buildForecastKv(row.value, hidden.value) : []))
const canEdit = computed(() => FORECAST_API_ON && auth.hasPoint(PT['projectForecast.edit']))
const stateText = computed(() => row.value?.accountingStateText || row.value?.accountingState || '')
const showRevenueHistory = computed(() => !hidden.value.has('revenueAdjustments'))
const showResult = computed(() => !hidden.value.has('resultState'))

const drawerOpen = ref(false)

async function refresh(): Promise<void> {
  await loadProjectForecast(props.projectCode)
}

watch(() => props.projectCode, () => void refresh(), { immediate: true })
useKeepAliveRefresh(() => void refresh())
</script>

<template>
  <div class="card card-pad grid gap-3.5">
    <DataLoadBanner
      :tag="forecastTag(projectCode)"
      :retry="() => void refresh()"
    />
    <div class="flex items-start justify-between gap-3">
      <div class="flex items-center gap-2">
        <div class="text-[13px] font-bold text-ink">
          全期预估与经营核算
        </div>
        <span
          v-if="row"
          class="rounded-full px-2 py-0.5 text-[11.5px] font-semibold"
          :class="{
            'bg-up/10 text-up': accountingStateTone(row.accountingState) === 'up',
            'bg-warn/10 text-warn': accountingStateTone(row.accountingState) === 'warn',
            'bg-info/10 text-info': accountingStateTone(row.accountingState) === 'info',
          }"
        >{{ stateText }}</span>
        <span
          v-if="row && showResult"
          class="rounded-full px-2 py-0.5 text-[11.5px]"
          :class="{
            'bg-up/10 text-up': resultStateTone(row.resultState) === 'up',
            'bg-down/10 text-down': resultStateTone(row.resultState) === 'down',
            'bg-warn/10 text-warn': resultStateTone(row.resultState) === 'warn',
            'bg-panel-2 text-ink-3': resultStateTone(row.resultState) === 'mute',
          }"
        >{{ row.resultStateText || '待确认' }}</span>
      </div>
      <button
        v-if="canEdit && row"
        type="button"
        class="btn xs"
        @click="drawerOpen = true"
      >
        <Pencil class="h-3.5 w-3.5" /> 维护预估
      </button>
    </div>

    <div
      v-if="!row"
      class="text-[12.5px] text-ink-3"
    >
      暂无经营核算数据（项目开始执行或录入预估后自动核算）。
    </div>
    <template v-else>
      <KvSection
        title="核算口径"
        :items="kv"
      />

      <div
        v-if="showRevenueHistory && row.revenueAdjustments.length"
        class="text-[12.5px]"
      >
        <div class="mb-1.5 font-bold text-ink-3">
          收入剩余预估调整记录
        </div>
        <ul class="space-y-1">
          <li
            v-for="a in row.revenueAdjustments"
            :key="a.id"
            class="flex flex-wrap gap-x-3 text-ink-2"
          >
            <span class="font-mono">{{ a.createdAt || '—' }}</span>
            <span class="font-semibold">{{ forecastMoney(a.amount, !a.unknown) }}</span>
            <span class="text-ink-3">{{ a.operatorName || '系统' }}</span>
            <span class="w-full text-ink-3">{{ a.basis || '—' }}</span>
          </li>
        </ul>
      </div>
      <div
        v-if="row.expenseAdjustments.length"
        class="text-[12.5px]"
      >
        <div class="mb-1.5 font-bold text-ink-3">
          支出剩余预估调整记录
        </div>
        <ul class="space-y-1">
          <li
            v-for="a in row.expenseAdjustments"
            :key="a.id"
            class="flex flex-wrap gap-x-3 text-ink-2"
          >
            <span class="font-mono">{{ a.createdAt || '—' }}</span>
            <span class="font-semibold">{{ forecastMoney(a.amount, !a.unknown) }}</span>
            <span class="text-ink-3">{{ a.operatorName || '系统' }}</span>
            <span class="w-full text-ink-3">{{ a.basis || '—' }}</span>
          </li>
        </ul>
      </div>
      <div
        v-if="row.confirmations.length"
        class="text-[12.5px]"
      >
        <div class="mb-1.5 font-bold text-ink-3">
          人工确认记录
        </div>
        <ul class="space-y-1">
          <li
            v-for="c in row.confirmations"
            :key="`${c.item}-${c.createdAt}`"
            class="flex flex-wrap gap-x-3 text-ink-2"
          >
            <span class="font-semibold">{{ c.itemText || c.item }}</span>
            <span class="font-mono">{{ c.createdAt || '—' }}</span>
            <span class="text-ink-3">{{ c.operatorName || '系统' }}</span>
            <span class="w-full text-ink-3">{{ c.basis || '—' }}</span>
          </li>
        </ul>
      </div>
      <div
        v-if="row.settlementMissing && row.missingSettlementMonths.length"
        class="text-[12px] text-warn"
      >
        缺口月份：{{ row.missingSettlementMonths.join('、') }}（已知成本合计
        {{ moneyText(row.expenseConfirmedAmount) }}，缺月不按零元判亏）。
      </div>
    </template>

    <ProjForecastDrawer
      v-if="row"
      v-model:open="drawerOpen"
      :project-code="projectCode"
      :row="row"
      @saved="() => void refresh()"
    />
  </div>
</template>
