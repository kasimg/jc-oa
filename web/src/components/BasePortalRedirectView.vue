<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'

const props = defineProps<{
  title: string
  description: string
  targetPath?: string
}>()

const portalUrl = computed(() => {
  const base = (import.meta.env.VITE_BASE_PORTAL_URL as string | undefined) || '/base-portal/'
  const normalizedBase = base.endsWith('/') ? base.slice(0, -1) : base
  const suffix = props.targetPath ? (props.targetPath.startsWith('/') ? props.targetPath : `/${props.targetPath}`) : '/home'
  return `${normalizedBase}${suffix}`
})
</script>

<template>
  <section class="bp-cutover-wrap">
    <div class="bp-cutover-card">
      <div class="bp-cutover-badge">
        基地门户已独立上线
      </div>
      <h2 class="bp-cutover-title">
        {{ title }}
      </h2>
      <p class="bp-cutover-desc">
        {{ description }}
      </p>
      <ul class="bp-cutover-notes">
        <li>基地考勤、排班、任务领取、统一录入、双同构审批、月报、计薪、内部结算与双线支出均已统一收口至独立「基地门户」。</li>
        <li>主站保留「基地管理」启停开关，以及项目侧内部基地成本与财务侧基地支出付款待办联动。</li>
        <li>历史已封账月份的旧量结、考勤与薪酬快照保持只读留存，不迁移重算。</li>
      </ul>
      <div class="bp-cutover-actions">
        <a
          class="bp-cutover-btn bp-cutover-btn--primary"
          :href="portalUrl"
          rel="noopener noreferrer"
        >
          前往基地门户
        </a>
        <RouterLink
          class="bp-cutover-btn bp-cutover-btn--ghost"
          to="/base"
        >
          返回主站「基地管理」
        </RouterLink>
      </div>
    </div>
  </section>
</template>

<style scoped>
.bp-cutover-wrap {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: calc(100vh - 180px);
  padding: 24px;
}

.bp-cutover-card {
  width: 100%;
  max-width: 600px;
  padding: 28px 32px;
  background: var(--color-panel);
  border: 1px solid var(--color-line-2);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-md);
}

.bp-cutover-badge {
  display: inline-block;
  margin-bottom: 12px;
  padding: 3px 10px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-accent);
  background: var(--color-accent-soft);
  border-radius: 999px;
}

.bp-cutover-title {
  margin: 0 0 8px;
  font-size: 20px;
  font-weight: 600;
  color: var(--color-ink);
}

.bp-cutover-desc {
  margin: 0 0 16px;
  font-size: 14px;
  line-height: 1.6;
  color: var(--color-ink-2);
}

.bp-cutover-notes {
  margin: 0 0 22px;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--color-ink-3);
}

.bp-cutover-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.bp-cutover-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 8px 16px;
  font-size: 13px;
  font-weight: 500;
  text-decoration: none;
  border-radius: var(--radius-sm);
  transition: opacity 0.15s ease;
}

.bp-cutover-btn--primary {
  color: var(--color-on-accent);
  background: var(--color-accent);
}

.bp-cutover-btn--primary:hover {
  opacity: 0.92;
}

.bp-cutover-btn--ghost {
  color: var(--color-ink);
  background: var(--color-panel-2);
  border: 1px solid var(--color-line-2);
}
</style>
