<script setup lang="ts">
// 项目详情页附属维护抽屉/弹窗集合（由 project/index.vue 拆出以严守 800 行红线）
import ProjAddSupplierModal from '@/components/ProjAddSupplierModal.vue'
import ProjDailyModal from '@/components/ProjDailyModal.vue'
import ProjEditDrawer from '@/components/ProjEditDrawer.vue'
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'
import ProjSupplierPricingWideModal from '@/components/ProjSupplierPricingWideModal.vue'
import ProjUrgeModal from '@/components/ProjUrgeModal.vue'
import type { Project } from '@/data/projects'
import type { SettleApply } from '@/data/settles'

defineProps<{
  project: Project
  drawerOpen: boolean
  drawerFocus?: 'basic' | 'pricing'
  addSupOpen: boolean
  supplierPricingOpen: boolean
  supplierPricingFocusSup: string
  dailyOpen: boolean
  dailyDate: string
  urgeSup: string
  settleFormOpen: boolean
  settleSup: string | null
  settleEdit: SettleApply | null
  settleEditBatch: SettleApply[] | null
}>()

const emit = defineEmits<{
  closeDrawer: []
  savedDrawer: []
  closeAddSup: []
  savedAddSup: []
  closePricing: []
  savedPricing: []
  closeDaily: []
  savedDaily: []
  closeUrge: []
  savedUrge: [count: number]
  closeSettle: []
  savedSettle: []
}>()
</script>

<template>
  <ProjEditDrawer
    :open="drawerOpen"
    :project="project"
    :focus="drawerFocus"
    @close="emit('closeDrawer')"
    @saved="emit('savedDrawer')"
  />
  <ProjAddSupplierModal
    :open="addSupOpen"
    :project="project"
    @close="emit('closeAddSup')"
    @saved="emit('savedAddSup')"
  />
  <ProjSupplierPricingWideModal
    :open="supplierPricingOpen"
    :project="project"
    :focus-sup-id="supplierPricingFocusSup"
    @close="emit('closePricing')"
    @saved="emit('savedPricing')"
  />
  <ProjDailyModal
    :open="dailyOpen"
    :project="project"
    :date="dailyDate"
    @close="emit('closeDaily')"
    @saved="emit('savedDaily')"
  />
  <ProjUrgeModal
    :open="urgeSup !== ''"
    :project="project"
    :sup="urgeSup"
    @close="emit('closeUrge')"
    @saved="emit('savedUrge', $event)"
  />
  <ProjSettleInitModal
    :open="settleFormOpen"
    :project="project"
    :sup-id="settleSup ?? ''"
    :exist="settleEdit"
    :batch="settleEditBatch"
    @close="emit('closeSettle')"
    @saved="emit('savedSettle')"
  />
</template>
