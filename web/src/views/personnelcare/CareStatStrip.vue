<script setup lang="ts">
// 关怀通知 KPI 概览带 (样式漏网清剿刀A): 从 personnelcare/index.vue 抽出 —— 列表页的 KPI 概览
// 与名单表 (ListPane) 分文件, 消 page.kanban-tab「KpiStrip 与表格壳同文件共现」初筛。
// 每签一枚指标, 随 tab 切换; 数据/计数口径原样吃 data/personnelCare 与 personnelFlows 台账。
import { computed } from 'vue'
import { Cake, FileSignature, Sparkles } from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import { CARE_ANNIVERSARIES, CARE_BIRTHDAYS, CARE_CONTRACTS } from '@/data/personnelCare'
import { PROBATIONS } from '@/data/personnelFlows'

defineProps<{ tab: string }>()

const birthdayToday = computed(() => CARE_BIRTHDAYS.filter((r) => r.daysLeft === 0).length)
</script>

<template>
  <KpiStrip
    v-if="tab === 'birthday'"
    :items="[{
      label: '30 天内生日',
      value: CARE_BIRTHDAYS.length,
      icon: Cake,
      subs: birthdayToday ? [`今天 ${birthdayToday} 人`] : [],
    }]"
  />
  <KpiStrip
    v-else-if="tab === 'anniversary'"
    :items="[{
      label: '30 天内入职周年',
      value: CARE_ANNIVERSARIES.length,
      icon: Sparkles,
    }]"
  />
  <KpiStrip
    v-else-if="tab === 'probation'"
    :items="[{ label: '30 天内应转正', value: PROBATIONS.length }]"
  />
  <KpiStrip
    v-else
    :items="[{
      label: '30 天内合同到期',
      value: CARE_CONTRACTS.length,
      icon: FileSignature,
    }]"
  />
</template>