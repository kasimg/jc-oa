<script setup lang="ts">
// 结算域项目详情跳转链接单源: 仅主站持 page:project 权限、目标项目在可见集且非当前项目详情页时渲染链接;
// 门户形态不触 auth store / router, 其余不可跳转情形一律降级为纯文本。
import { computed, inject } from 'vue'
import { RouterLink, routeLocationKey, routerKey } from 'vue-router'
import { PROJECTS } from '@/data/projects'
import { useAuthStore } from '@/stores/auth'

const props = withDefaults(defineProps<{
  projId: string
  label: string
  portal?: boolean
}>(), { portal: false })

const auth = props.portal ? undefined : useAuthStore()
const router = props.portal ? null : inject(routerKey, null)
const route = props.portal ? null : inject(routeLocationKey, null)

const canLink = computed(() => {
  if (props.portal || !props.projId || !router || !auth) return false
  if (!auth.hasMenu('project')) return false
  if (route?.name === 'project-detail') {
    const rawId = route.params.id
    if (typeof rawId === 'string' && rawId === props.projId) return false
  }
  return PROJECTS.some((p) => p.id === props.projId)
})
</script>

<template>
  <RouterLink
    v-if="canLink"
    :to="`/project/${encodeURIComponent(projId)}`"
    class="text-accent hover:underline"
    @click.stop
  >
    {{ label }}
  </RouterLink>
  <span v-else>{{ label }}</span>
</template>
