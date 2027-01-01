<script setup lang="ts">
import BasePortalRedirectView from '@/components/BasePortalRedirectView.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions } from '@/components/topbarActionsBridge'

useTopbarActions(() => [])
</script>

<template>
  <PageHeader title="基地经营" />
  <BasePortalRedirectView
    title="「基地经营」已整体迁入独立基地门户"
    description="依据 ADR-0031，基地花名册、极简排班、出勤时间月报、基地任务、统一审批台、完成量月报、月度计薪单、内部结算、基地支出与经营台账均已收口至基地门户，主站不再双维护。"
    target-path="/dashboard"
  />
</template>
