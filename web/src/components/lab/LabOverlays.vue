<script setup lang="ts">
// 组件工作台 · 弹层节 — 三壳 (2026-11-16 三轮定案 17): Drawer / ConfirmBox / SignaturePad。
//   有输入 (需填写) 一律右侧 Drawer: 单字段/≤3 字段 sm(560) · 多字段 md(880) · 含表格 lg(1120)。
//   ConfirmBox = 纯确认唯一壳 (居中 440, 无任何输入控件)。
//   居中表单 Modal 已废弃 —— 本节只保留一个 Drawer sm 表单样张, 不再并排演三档 (那会暗示「随便挑」)。
// 数据一律组件内 mock; 写动作只 toast + 关层, 不引 data 层。遮罩不挂关闭 (F1): 关闭只走 ×/取消/确认。
import { reactive, shallowRef } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaSearch from '@/components/OaSearch.vue'
import SignaturePad from '@/components/SignaturePad.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'

// ── Drawer: 表单唯一壳, 单字段 sm 样张 (字段多才升 md / 含表格才 lg) ──
const drawerOpen = shallowRef(false)
const drawerForm = reactive({ title: '', kind: '住宿', note: '' })
const { isDirty } = useFormDirty(drawerForm, drawerOpen)
const KIND_OPTS = ['交通', '住宿', '餐饮', '办公用品']

function openDrawer(): void {
  Object.assign(drawerForm, { title: '', kind: '住宿', note: '' })
  drawerOpen.value = true
}

function saveDrawer(): void {
  if (!drawerForm.title.trim()) {
    toast('请填写：费用名称', 'err')
    return
  }
  drawerOpen.value = false
  toast('演示表单已在抽屉中保存')
}

// ── ConfirmBox: 纯确认 (consequence 说清后果; 取消文案刻意是「再想想」), 不塞任何输入控件 ──
const confirmOpen = shallowRef(false)
function doRemove(): void {
  confirmOpen.value = false
  toast('演示数据已删除')
}

// ── SignaturePad: 画板独立可用, 抬笔即经 v-model 导出 PNG dataURL ──
const sign = shallowRef('')
const agreeSearch = shallowRef('')
</script>

<template>
  <section id="overlays">
    <h3 class="text-[15px] font-bold text-ink">
      弹层
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      三壳：有输入 → 右侧 Drawer（单字段 sm 560 / 多字段 md 880 / 含表格 lg 1120）；纯确认 → ConfirmBox（居中 440，禁任何输入控件）；签名 → SignaturePad。居中表单 Modal 已废弃。
    </p>

    <div class="mt-4 flex flex-wrap gap-2">
      <button
        class="btn primary"
        type="button"
        @click="openDrawer"
      >
        表单抽屉（sm）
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
      :dirty="isDirty"
    >
      <div class="mt-2">
        <label class="text-[12.5px] font-semibold text-ink-2">费用名称 <span class="text-down">*</span></label>
        <input
          v-model="drawerForm.title"
          class="inp mt-1.5"
          placeholder="如 项目出差住宿"
        >
      </div>
      <div class="mt-4">
        <label class="text-[12.5px] font-semibold text-ink-2">费用类型</label>
        <OaSelect
          v-model="drawerForm.kind"
          class="mt-1.5"
          size="md"
          :options="KIND_OPTS"
        />
      </div>
      <div class="mt-4">
        <label class="text-[12.5px] font-semibold text-ink-2">关联项目</label>
        <OaSearch
          v-model="agreeSearch"
          class="mt-1.5"
          placeholder="搜索项目名…"
        />
      </div>
      <div class="mt-4">
        <label class="text-[12.5px] font-semibold text-ink-2">备注</label>
        <OaTextarea
          v-model="drawerForm.note"
          class="mt-1.5"
        />
      </div>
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
