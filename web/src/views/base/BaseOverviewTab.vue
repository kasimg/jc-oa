<script setup lang="ts">
// 基地详情 · 概览签 (页面模板统一线刀3 抽子件, 照 ProjOverviewTab/SupplierOverviewTab 先例):
// 概览 = 看板编排 —— 左栏 KvGrid 基础信息卡 + KpiStrip 任务概况, 右栏最近任务 (点击 emit 跳任务
// 详情) 与档案状态。抽出后父页不再 KpiStrip 与表格壳共现 (page.kanban-tab 误咬消)。
// 样式漏网清剿刀A: 「维护基础信息」钮上提宿主页 base/detail.vue 的 PageHeader 默认槽,
// 本件退回纯展示 (canEdit/edit 通道随钮退役)。数据全由父页现算下传。
import KvGrid from '@/components/KvGrid.vue'
import type { KvRow } from '@/components/KvGrid.vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import { baseStatusBadge, baseTaskStatusBadge, type BaseRow, type BaseTaskRow } from '@/data/base'

defineProps<{
  /** 主档行 (档案状态卡徽标用; null = 行未就绪) */
  rec: BaseRow | null
  /** 基础信息键值行 (键序/fallback 文案单源在父页) */
  kv: KvRow[]
  /** 任务概况指标 (任务总数/进行中/在册成员/已点结月数, 父页现算) */
  kpis: KpiStripItem[]
  /** 右栏最近任务 (进行中优先前 5, 父页排好序) */
  recentTasks: BaseTaskRow[]
}>()

const emit = defineEmits<{ openTask: [id: string] }>()
</script>

<template>
  <div class="grid grid-cols-1 items-start gap-4 lg:grid-cols-3">
    <div class="space-y-4 lg:col-span-2">
      <div class="card p-[18px]">
        <div class="mb-3 text-[13.5px] font-bold text-ink">
          基础信息
        </div>
        <KvGrid :rows="kv" />
      </div>

      <div class="card p-[18px]">
        <div class="mb-3 text-[13.5px] font-bold text-ink">
          任务概况
        </div>
        <KpiStrip
          plain
          :items="kpis"
        />
      </div>
    </div>

    <div class="space-y-4">
      <div class="card p-[18px]">
        <div class="mb-3 text-[13.5px] font-bold text-ink">
          最近任务
        </div>
        <div
          v-if="recentTasks.length"
          class="space-y-2.5"
        >
          <button
            v-for="t in recentTasks"
            :key="t.id"
            class="flex w-full items-center justify-between gap-3 text-left"
            @click="emit('openTask', t.id)"
          >
            <div class="min-w-0">
              <div class="truncate text-[13px] font-semibold text-ink hover:text-accent">
                {{ t.title }}
              </div>
              <div class="mt-0.5 text-[12px] text-ink-3">
                {{ t.projectName }} · {{ t.leaderName || '未派负责人' }}
              </div>
            </div>
            <span
              class="badge shrink-0"
              :class="baseTaskStatusBadge(t.status)"
            >{{ t.statusText }}</span>
          </button>
        </div>
        <div
          v-else
          class="py-4 text-center text-[12.5px] text-ink-3"
        >
          该基地还没有任务
        </div>
      </div>

      <div class="card p-[18px]">
        <div class="mb-3 text-[13.5px] font-bold text-ink">
          档案状态
        </div>
        <div class="flex items-center justify-between text-[13px]">
          <span class="text-ink-3">启用状态</span>
          <span
            class="badge"
            :class="baseStatusBadge(rec?.status ?? 0)"
          >{{ rec?.statusText || '—' }}</span>
        </div>
      </div>
    </div>
  </div>
</template>
