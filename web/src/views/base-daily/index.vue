<script setup lang="ts">
import BasePortalRedirectView from '@/components/BasePortalRedirectView.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions } from '@/components/topbarActionsBridge'

useTopbarActions(() => [])
</script>

<template>
  <PageHeader title="任务量填报" />
  <BasePortalRedirectView
    title="「任务量填报」已整体迁入独立基地门户"
    description="依据 ADR-0031，基地员工的任务领取、Web 上下班打卡、三合一统一录入弹窗、考勤看板与个人主页均已收口至独立基地门户，主站不再双维护。"
    target-path="/attendance"
  />
</template>
