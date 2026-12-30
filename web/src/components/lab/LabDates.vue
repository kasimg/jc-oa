<script setup lang="ts">
// 组件工作台 · 日期节 — OaDateField 五 kind (date/datetime/time/month/year) + OaRangeField 起止段。
// 日期/时间输入一律走 Oa 控件族 (本节即控件族用法样张)。
// 2026-11-16 三轮定案 5: 面板收起后 200ms 内不再回弹 (blur 冷却); 宽度归入四档 (l 240 / fill)。
import { shallowRef } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import OaRangeField from '@/components/OaRangeField.vue'

const date = shallowRef('2026-11-16')
const datetime = shallowRef('2026-11-16 09:00')
const time = shallowRef('09:00')
const month = shallowRef('2026-11')
const year = shallowRef('2026')
const from = shallowRef('2026-11-01')
const to = shallowRef('2026-11-30')
</script>

<template>
  <section>
    <h3 class="text-[15px] font-bold text-ink">
      日期
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      OaDateField 一件五 kind（date / datetime / time / month / year），点框弹原生面板，外部点击收起后 200ms 内不再回弹；OaRangeField = 起止两格 + 「至」。宽度走四档。
    </p>
    <div class="card card-pad mt-3 flex flex-col gap-4">
      <div class="grid gap-4 md:grid-cols-2">
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">date · 日期（l 240）</span>
          <OaDateField
            v-model="date"
            class="iw-l"
          />
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">datetime · 日期时间</span>
          <OaDateField
            v-model="datetime"
            kind="datetime"
            class="iw-l"
          />
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">time · 时间</span>
          <OaDateField
            v-model="time"
            kind="time"
            class="iw-s"
          />
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">month · 月份</span>
          <OaDateField
            v-model="month"
            kind="month"
            class="iw-s"
          />
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">year · 年份（'2026'）</span>
          <OaDateField
            v-model="year"
            kind="year"
            class="iw-s"
          />
        </label>
      </div>
      <label class="block">
        <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">OaRangeField · 起止段（fill）</span>
        <OaRangeField
          v-model:start="from"
          v-model:end="to"
        />
      </label>
      <div class="text-[12px] text-ink-3">
        回显: 日期「{{ date || '—' }}」 · 日期时间「{{ datetime || '—' }}」 · 时间「{{ time || '—' }}」 · 月份「{{ month || '—' }}」 · 年份「{{ year || '—' }}」 · 起止「{{ from || '—' }} 至 {{ to || '—' }}」
      </div>
      <div class="text-[12px] text-ink-3">
        kind="year" 走原生 number（min 1970 / max 2100 / step 1），值仍是字符串。
      </div>
    </div>
  </section>
</template>
