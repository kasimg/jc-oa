<script setup lang="ts">
// 组件工作台 · 指标节 — 唯一件 KpiStrip 两布局档 (2026-11-16 四轮定案 18/19):
//   strip 档: 21px 数字 + 格间竖分隔 + 一条带 (页面级指标带)。
//   chip 档: 15px 数字 + 每格独立细框小卡 + 自动流排 (抽屉/明细墙紧凑密度)。
// 图标强制: 未传 icon 时 KpiStrip 兜底 Activity 图标章; OaStatChip 已退役。
import { shallowRef } from 'vue'
import {
  CalendarCheck, CalendarMinus, Clock, Clock3, Coins, Fingerprint, Route, Split, Stethoscope, Timer,
  TrendingUp, UserCheck, UserX, Users,
} from 'lucide-vue-next'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'

/** KpiStrip strip 档 (页面级指标带; 在途单据未传 icon, 演示兜底 Activity) */
const iconItems: KpiStripItem[] = [
  { label: '在册人数', value: 186, unit: '人', icon: Users, tip: '试用 + 正式 + 待离职三档在册合计' },
  { label: '本月出勤率', value: '96.8', unit: '%', tone: 'up', icon: CalendarCheck },
  { label: '本月加班', value: 1260, unit: 'min', icon: Clock, tone: 'info' },
  { label: '逾期应收', value: '41.2', unit: '万元', tone: 'warn', icon: TrendingUp, tip: '逾期超 30 天的应收余额，其中催促中 3 笔' },
  { label: '在途单据', value: 37, unit: '单' },
  { label: '本月回款', value: '512.6', unit: '万元', tone: 'up', icon: Coins, tip: '含本月核销 24 笔与预收 3 笔' },
]

/** KpiStrip chip 档 (抽屉/明细墙 12 格; 事假/病假双值已拆两卡) */
const absentDays = 1
const chipItems: KpiStripItem[] = [
  { label: '应出勤', value: 22, unit: '天', icon: CalendarCheck },
  { label: '实出勤', value: 21, unit: '天', icon: UserCheck },
  { label: '旷工', value: absentDays, unit: '天', tone: 'down', icon: UserX },
  { label: '请假', value: 2, unit: '天', icon: CalendarMinus, tip: '年假 1 天 · 事假 0.5 天 · 病假 0.5 天' },
  { label: '缺卡', value: 1, unit: '次', tone: 'warn', icon: Fingerprint },
  { label: '加班', value: 4, unit: '单', icon: Clock },
  { label: '请假/min', value: 480, icon: Timer, tip: '请假分钟合计（跨天假按 8h/天折算）' },
  { label: '加班/min', value: 1260, icon: Clock3, tip: '入账加班分钟（1:1 转调休）' },
  { label: '公差/min', value: 240, icon: Route },
  { label: '加班补助/min', value: 120, icon: Coins, tip: '封账时调休余额折为加班补助的分钟（算薪 ÷60 × 加班时薪）' },
  { label: '事假', value: '0.5', unit: '天', icon: Split },
  { label: '病假', value: '0.5', unit: '天', icon: Stethoscope },
]

/** 同签本地筛选档 (页面模板统一 刀0): 带 key 的四格点击 emit localPick, 页面持 active 折转 (再点取消 = 空串) */
const localPickItems: KpiStripItem[] = [
  { label: '面试中', value: 18, unit: '人', key: 'interview', icon: Users },
  { label: '待入职', value: 6, unit: '人', key: 'pending', tone: 'info', icon: CalendarCheck },
  { label: '已入职', value: 24, unit: '人', key: 'onboard', tone: 'up', icon: UserCheck },
  { label: '已淘汰', value: 9, unit: '人', key: 'rejected', tone: 'mute', icon: UserX },
]

/** active 是原始值 (H1): '' = 未选, 亮了再点同格由组件 emit 空串回写 */
const active = shallowRef('')
</script>

<template>
  <section id="stats">
    <h3 class="text-[15px] font-bold text-ink">
      指标
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      指标唯一件 = KpiStrip 两布局档：strip = 21px 数字 + 格间竖分隔（页面级指标带）；chip = 15px 数字 + 独立细框小卡自动流排（抽屉/明细墙）。图标强制（未传兜底 Activity）；带 key 的格支持同签本地筛选（active 点亮 / localPick 回写）。OaStatChip 已退役。
    </p>

    <div class="mt-4">
      <div class="text-[11.5px] font-semibold text-ink-3">
        KpiStrip · 指标带（图标强制，未传则兜底 Activity）
      </div>
      <KpiStrip :items="iconItems" />
    </div>

    <div class="mt-5">
      <div class="text-[11.5px] font-semibold text-ink-3">
        KpiStrip · chip 布局档（抽屉/明细墙，15px 紧凑密度）
      </div>
      <div class="mt-2">
        <KpiStrip
          layout="chip"
          :items="chipItems"
        />
      </div>
    </div>

    <div class="mt-5">
      <div class="text-[11.5px] font-semibold text-ink-3">
        KpiStrip · 同签本地筛选（active + localPick，点亮格再点取消）
      </div>
      <p class="mt-1 text-[11.5px] text-ink-3">
        带 key 的格可点：点击 emit localPick(key)，命中 active 的格点亮；再点同一格由组件 emit 空串 = 取消。当前选中：{{ active || '未选（全部）' }}
      </p>
      <div class="mt-2">
        <KpiStrip
          :items="localPickItems"
          :active="active"
          @local-pick="active = $event"
        />
      </div>
      <div class="mt-3">
        <KpiStrip
          layout="chip"
          :items="localPickItems"
          :active="active"
          @local-pick="active = $event"
        />
      </div>
    </div>
  </section>
</template>
