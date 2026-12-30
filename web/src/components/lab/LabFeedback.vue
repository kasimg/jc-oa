<script setup lang="ts">
// 组件工作台 · 反馈与提示节 — Banner 四档语义色 (图标随 tone) / OaInfoBar 中性单行条 / toast 四色 / v-oa-tip 悬浮。
// 数据一律组件内 mock (切片 0 口径: 不引 data 层、不发请求), 动作只 toast 不真写。
// KpiStrip 样张已归「指标」节 (三轮直修 e), 本节只留横幅 + toast。
import { Info } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import OaInfoBar from '@/components/OaInfoBar.vue'
import { toast } from '@/stores/toast'

const TOAST_DEMOS: { kind: 'ok' | 'err' | 'warn' | 'info', text: string, msg: string }[] = [
  { kind: 'ok', text: '成功', msg: '报销单已提交' },
  { kind: 'err', text: '失败', msg: '保存失败：金额超出了单笔上限' },
  { kind: 'warn', text: '警示', msg: '该合同 30 天内到期，请尽快跟进续签' },
  { kind: 'info', text: '提示', msg: '系统将于今晚 23:00 例行维护' },
]

function fireToast(m: { kind: 'ok' | 'err' | 'warn' | 'info', msg: string }): void {
  toast(m.msg, m.kind)
}
</script>

<template>
  <section id="feedback">
    <h3 class="text-[15px] font-bold text-ink">
      反馈与提示
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      横幅 = 常驻状态条（Banner 四档语义色，图标随 tone：⚠ 警示 / ⓘ 提示 / ✓ 正向 / ✕ 失败）；单行中性说明条 = OaInfoBar（默认槽 icon+文案+badge，#right 辅文案；状态语义走 Banner）；轻反馈走 toast 四色；悬浮扩展说明一律 v-oa-tip。
    </p>

    <div class="mt-4 grid gap-3">
      <Banner tone="warn">
        有 3 份合同 30 天内到期，需跟进续签
        <template #actions>
          <button
            class="btn xs"
            type="button"
            @click="toast('已跳转到到期清单（演示）')"
          >
            去处理
          </button>
        </template>
      </Banner>
      <Banner tone="info">
        月度考勤封账后当月数据不再接受修改
      </Banner>
      <Banner tone="up">
        上月成本环比下降 12%
      </Banner>
      <!-- 域加载失败形态 = DataLoadBanner 的展示层 (tone=down 红系 + 「数据加载失败：」词面 + 重试钮);
           lab 不引 data 层, 语义薄壳 (BOOT_ERRORS 读取) 不在此演示 -->
      <Banner tone="down">
        数据加载失败：演示数据源
        <template #actions>
          <button
            class="btn xs"
            type="button"
            @click="toast('已重试加载（演示）')"
          >
            重试
          </button>
        </template>
      </Banner>
    </div>

    <div class="mt-3 grid gap-3">
      <OaInfoBar>
        <Info class="h-4 w-4 text-accent" />
        <span class="text-[13px] text-ink-2">月度考勤周期</span>
        <span class="text-[13px] font-semibold text-ink">2026-11-01 至 2026-11-30</span>
        <span class="badge up ml-1">已封账</span>
      </OaInfoBar>
      <OaInfoBar>
        <span class="text-[12.5px] text-ink-3">中性说明条只陈述事实，不承载状态语义</span>
        <template #right>
          数据截至 18:00
        </template>
      </OaInfoBar>
    </div>

    <div class="mt-4 grid grid-cols-2 gap-2 md:grid-cols-4">
      <button
        v-for="d in TOAST_DEMOS"
        :key="d.kind"
        class="btn"
        type="button"
        @click="fireToast(d)"
      >
        {{ d.text }}
      </button>
    </div>
  </section>
</template>
