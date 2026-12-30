<script setup lang="ts">
// 我的资料 — 复用主站供应商详情组件(门户形态 mode=supplier); 首填抽屉由 ?first=1 触发。
// 改密卡已摘 (2026-10-18 定案): 改密唯一入口 = 登录页强制卡, 平时改密找管理员重置 (与主门户同口径)。
import { useRoute } from 'vue-router'
import SupplierDetail from '@/views/supplier/index.vue'
import { loadSession } from '../../session'

const route = useRoute()
const session = loadSession()
</script>

<template>
  <div class="flex flex-col gap-3 p-3">
    <SupplierDetail
      :id="session?.sid"
      mode="supplier"
      :first="route.query.first === '1'"
    />
  </div>
</template>
