<script setup lang="ts">
// 组件工作台 · 弹层节 — 预设 1 · 清透白卡居中弹窗 (ADR 0025):
//   - 有输入 (需填写) 一律居中弹窗 Drawer: sm(560) / md(880) / lg(1120) / xl(min(1600px, 96vw))。
//   - 短表单: 无头细灰框白卡 (<OaModalCard> 不传 title)；
//   - 长表单: 按业务语义拆为多张可折叠分组卡 (<OaModalCard title="...">)，自动按所属模块色轮转 6 色低饱和色盘；
//   - ConfirmBox = 纯确认唯一壳 (居中 440, 无任何输入控件)；SignaturePad = 手写签名板。
import { reactive, shallowRef } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaSearch from '@/components/OaSearch.vue'
import SignaturePad from '@/components/SignaturePad.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'

// ── 短表单 sm 样张（无头细灰框白卡） ──
const drawerOpen = shallowRef(false)
const drawerForm = reactive({ title: '', kind: '住宿', note: '' })
const drawerErr = shallowRef('')
const { isDirty } = useFormDirty(drawerForm, drawerOpen)
const KIND_OPTS = ['交通', '住宿', '餐饮', '办公用品']

function openDrawer(): void {
  Object.assign(drawerForm, { title: '', kind: '住宿', note: '' })
  drawerErr.value = ''
  drawerOpen.value = true
}

function saveDrawer(): void {
  if (!drawerForm.title.trim()) {
    drawerErr.value = '请填写费用名称'
    return
  }
  drawerErr.value = ''
  drawerOpen.value = false
  toast('演示短表单已保存')
}

// ── 长表单 md 样张（多分组可折叠卡 + 6 色有序低饱和色盘 + 焦点态联动） ──
const longOpen = shallowRef(false)
const longForm = reactive({ projName: '', owner: '', budget: '', note: '' })
const longErrs = reactive({ projName: '', budget: '' })
const { isDirty: longDirty } = useFormDirty(longForm, longOpen)

function openLong(): void {
  Object.assign(longForm, { projName: '', owner: '', budget: '', note: '' })
  Object.assign(longErrs, { projName: '', budget: '' })
  longOpen.value = true
}

function saveLong(): void {
  longErrs.projName = longForm.projName.trim() ? '' : '请填写项目名称'
  longErrs.budget = longForm.budget.trim() ? '' : '请填写预算金额'
  if (longErrs.projName || longErrs.budget) return
  longOpen.value = false
  toast('演示长表单已保存')
}

// ── ConfirmBox: 纯确认 ──
const confirmOpen = shallowRef(false)
function doRemove(): void {
  confirmOpen.value = false
  toast('演示数据已删除')
}

// ── SignaturePad ──
const sign = shallowRef('')
const agreeSearch = shallowRef('')
</script>

<template>
  <section id="overlays">
    <h3 class="text-[15px] font-bold text-ink">
      弹层
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      预设 1 · 清透白卡（ADR 0025）：40px 浅灰顶栏 + 28×28 无框关闭钮 + 纯白主体细灰框白卡 + ≥44px 弹性双行底栏（含 #footer-hint）。短表单包无头白卡，长表单按模块色起步轮取 6 色低饱和色盘。
    </p>

    <div class="mt-4 flex flex-wrap gap-2">
      <button
        class="btn primary"
        type="button"
        @click="openDrawer"
      >
        短表单（sm 无头白卡）
      </button>
      <button
        class="btn"
        type="button"
        @click="openLong"
      >
        长表单（md 分组色盘）
      </button>
      <button
        class="btn danger"
        type="button"
        @click="confirmOpen = true"
      >
        危险确认
      </button>
    </div>

    <div class="card card-pad mt-4">
      <div class="mb-2 text-[12px] font-bold text-ink-3">
        手写签名板
      </div>
      <SignaturePad v-model="sign" />
      <div class="mt-3 text-[12px] text-ink-3">
        {{ sign ? `已签名（${sign.length} 字符 dataURL）` : '尚未签名' }}
      </div>
    </div>

    <Drawer
      v-model:open="drawerOpen"
      size="sm"
      title="报销登记（sm）"
      module="finance"
      :dirty="isDirty"
    >
      <OaModalCard>
        <div class="space-y-3">
          <OaFormField
            label="费用名称"
            required
            :error="drawerErr"
          >
            <input
              v-model="drawerForm.title"
              class="inp"
              placeholder="如 项目出差住宿"
            >
          </OaFormField>
          <OaFormField label="费用类型">
            <OaSelect
              v-model="drawerForm.kind"
              size="md"
              :options="KIND_OPTS"
            />
          </OaFormField>
          <OaFormField label="关联项目">
            <OaSearch
              v-model="agreeSearch"
              placeholder="搜索项目名…"
            />
          </OaFormField>
          <OaFormField label="备注">
            <OaTextarea v-model="drawerForm.note" />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn ghost"
            @click="drawerOpen = false"
          >
            取消
          </button>
          <button
            class="btn primary"
            @click="saveDrawer"
          >
            确定
          </button>
        </div>
      </template>
      <template
        v-if="drawerErr"
        #footer-hint
      >
        <span class="text-down">校验提示：{{ drawerErr }}</span>
      </template>
    </Drawer>

    <Drawer
      v-model:open="longOpen"
      size="md"
      title="新建项目演示（md）"
      module="business"
      :dirty="longDirty"
    >
      <OaModalCard
        title="基础信息"
        desc="立项核心字段，焦入亮组色"
        :error-count="longErrs.projName ? 1 : 0"
      >
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <OaFormField
            label="项目名称"
            required
            span="full"
            :error="longErrs.projName"
          >
            <input
              v-model="longForm.projName"
              class="inp"
              placeholder="如 华东数据标注一期"
            >
          </OaFormField>
          <OaFormField label="项目负责人">
            <input
              v-model="longForm.owner"
              class="inp"
              placeholder="输入负责人"
            >
          </OaFormField>
        </div>
      </OaModalCard>
      <OaModalCard
        title="预算与备注"
        desc="第二组自动顺取下一个低饱和色"
        :error-count="longErrs.budget ? 1 : 0"
      >
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <OaFormField
            label="预算金额"
            required
            :error="longErrs.budget"
          >
            <input
              v-model="longForm.budget"
              class="inp"
              placeholder="如 120000"
            >
          </OaFormField>
          <OaFormField
            label="补充说明"
            span="full"
          >
            <OaTextarea v-model="longForm.note" />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn ghost"
            @click="longOpen = false"
          >
            取消
          </button>
          <button
            class="btn primary"
            @click="saveLong"
          >
            保存
          </button>
        </div>
      </template>
      <template
        v-if="longErrs.projName || longErrs.budget"
        #footer-hint
      >
        <span class="text-down">首错：{{ longErrs.projName || longErrs.budget }}</span>
      </template>
    </Drawer>

    <ConfirmBox
      v-if="confirmOpen"
      title="删除演示数据？"
      consequence="删除后该演示数据不可恢复（lab 演示，无真实数据影响）。"
      ok-text="删除"
      @close="confirmOpen = false"
      @ok="doRemove"
    />
  </section>
</template>
