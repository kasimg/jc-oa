<script setup lang="ts">
/**
 * 页签容器 (hros 并入重组, 2026-10-26): 「人力资源管理中心」五个模块项的组织形态,
 * 参照薪酬管理的页签形态 —— 侧栏一项进来, 页内页签切子页。
 * 与薪酬管理 (v-if 面板自管) 的差别: 这里的子页是路由级子路由 (router/index.ts
 * CENTER_CHILDREN), URL 可深链、页签壳按子页逐页开签; 子页即原整页组件, 原样复用。
 * 标题上提 (2026-10-26 二次拷问定稿): 中心级 PageHeader 钉在本壳, 23 个子页各自的
 * 页头已摘除 —— 切签时标题与三级签行纹丝不动、只有内容区换, 「标题高度/正文起点/
 * 签行位置切签不一致」就此收口。
 * 动作按钮归宿 (五次拷问定稿): 页头只留标题副标题, 全仓动作按钮统一下沉到「签下方内容区
 * 第一排右侧」—— 有筛选排的并入筛选排 (ToolRow 双槽), 无筛选的成纯钮行; 页头 Teleport
 * 投递 (前 ChildActions) 已废。
 * 三级签行与内容区收口到 PageTabs (分段签, 视觉单源 Tabs.vue);
 * 无 '' 首子页的中心由 centerRoute 兜底 redirect 到第一签 (员工关系先例)。
 */
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import PageHeader from '@/components/PageHeader.vue'
import PageTabs from '@/components/PageTabs.vue'
import { CENTER_META } from '@/router/centers'
import { routeTabKey } from '@/utils/route-key'

const props = defineProps<{
  /** 子页清单 (name 与 router 子路由一致) */
  tabs: { name: string; label: string }[]
  /** 中心键 (CENTER_META/CENTER_TABS 登记键; router 注入, 不随失活期当前路由变化) */
  center?: string
}>()

const route = useRoute()
const router = useRouter()
const activeChild = computed(() => String(route.name ?? ''))
// 中心键吃 props.center: 失活期当前路由已是别页 (meta.menu 空), 若读 route 会翻转 selfDrawn 把内层子页销毁
const meta = computed(() => {
  const hit = CENTER_META[props.center ?? String(route.meta.menu ?? '')]
  return hit ?? { title: '人力资源管理中心' }
})
/** 该中心子页已自绘骨架 (PageHeader + CenterTabs): 壳只透传内容, 不再画标题与签条 */
const selfDrawn = computed(() => meta.value.selfDrawn === true)

function go(name: string): void {
  if (name !== activeChild.value) void router.push({ name })
}

/** PageTabs 签清单口径是 {key,label}, 中心注册表是 {name,label}, 在此折转 */
const tabItems = computed(() => props.tabs.map((t) => ({ key: t.name, label: t.label })))
</script>

<template>
  <!-- 逐中心退役 (页面模板统一刀2b): 已自绘的中心只透传 router-view —— 子页自己出 PageHeader + CenterTabs -->
  <!-- 内层子页缓存 (2026-12-18 列表筛选返回保留刀): 外层主布局缓存键按容器单例, 子页各自按叶子键缓存,
       离开容器(进详情)或切中心签回来不销毁子页实例 -->
  <router-view
    v-if="selfDrawn"
    v-slot="{ Component, route: childRoute }"
  >
    <KeepAlive>
      <component
        :is="Component"
        v-if="Component"
        :key="routeTabKey(childRoute)"
      />
    </KeepAlive>
  </router-view>
  <div
    v-else
    class="space-y-4"
  >
    <PageHeader :title="meta.title" />
    <PageTabs
      :tabs="tabItems"
      :active="activeChild"
      @select="go"
    >
      <router-view v-slot="{ Component, route: childRoute }">
        <KeepAlive>
          <component
            :is="Component"
            v-if="Component"
            :key="routeTabKey(childRoute)"
          />
        </KeepAlive>
      </router-view>
    </PageTabs>
  </div>
</template>
