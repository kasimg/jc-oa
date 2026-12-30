<script setup lang="ts">
// 组件工作台 · 徽标节 — .badge 六语义色 / .tag-chip 自定义与派生 / 勾选与单选 (OaChoiceField) / NotifyBadge 三态。
// 红线: 勾选/单选 16px + accent-accent 由 OaChoiceField 单源出 (ctrl.checkbox-16); 数字气泡只用 NotifyBadge。
import { shallowRef } from 'vue'
import NotifyBadge from '@/components/NotifyBadge.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'

const features = shallowRef<string[]>(['自动导出'])
const featureOpts = ['自动导出', '变更提醒', '周末汇总']
const digest = shallowRef('daily')
const digestOpts: { v: string, t: string }[] = [
  { v: 'daily', t: '每日汇总' },
  { v: 'weekly', t: '每周汇总' },
  { v: 'off', t: '关闭' },
]
</script>

<template>
  <section>
    <h3 class="text-[15px] font-bold text-ink">
      徽标与标记
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      .badge 六语义色 (带状态点); .tag-chip 自定义与 derived; 勾选/单选统一走 OaChoiceField (16px + accent-accent, 布局五档); 红点/数字气泡唯一写法 = NotifyBadge。
    </p>
    <div class="card card-pad mt-3 flex flex-col gap-4">
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          badge · 六语义色
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-2.5">
          <span class="badge">草拟</span>
          <span class="badge teal">进行中</span>
          <span class="badge up">已通过</span>
          <span class="badge down">已驳回</span>
          <span class="badge warn">待确认</span>
          <span class="badge info">同步中</span>
          <span class="badge mute">已停用</span>
          <span class="badge plain">无点 plain</span>
        </div>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          tag-chip · 自定义与派生
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-2.5">
          <span class="tag-chip">人工申请标签</span>
          <span class="tag-chip derived">系统派生标签</span>
        </div>
      </div>
      <div class="grid gap-4 md:grid-cols-2">
        <div>
          <div class="text-[11.5px] font-semibold text-ink-3">
            勾选 · OaChoiceField type="check"（16px）
          </div>
          <OaChoiceField
            v-model="features"
            class="mt-2"
            type="check"
            :options="featureOpts"
          />
        </div>
        <div>
          <div class="text-[11.5px] font-semibold text-ink-3">
            单选 · OaChoiceField（16px）
          </div>
          <OaChoiceField
            v-model="digest"
            class="mt-2"
            name="lab-digest"
            :options="digestOpts"
          />
        </div>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          NotifyBadge · 红点 / 数字 / 99+
        </div>
        <div class="mt-2 flex flex-wrap items-center gap-5">
          <span class="flex items-center gap-1.5 text-[12.5px] text-ink-2">
            <NotifyBadge /> 红点 (无 count)
          </span>
          <span class="flex items-center gap-1.5 text-[12.5px] text-ink-2">
            <NotifyBadge :count="3" /> 数字气泡
          </span>
          <span class="flex items-center gap-1.5 text-[12.5px] text-ink-2">
            <NotifyBadge>99+</NotifyBadge> 封顶文案 (默认槽)
          </span>
        </div>
      </div>
      <div class="text-[12px] text-ink-3">
        回显: 已勾「{{ features.length ? features.join('、') : '—' }}」 · 汇总档「{{ digestOpts.find((d) => d.v === digest)?.t ?? '—' }}」
      </div>
    </div>
  </section>
</template>
