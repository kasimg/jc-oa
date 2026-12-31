<script setup lang="ts">
// 打印单据抽屉 (刀2): 通用打印壳 (入职薪资核定单/薪资调整确认单两型共用)。
// 打印实现 = Teleport 直挂 body + @media print 隐藏 #app (走 body.print-sheet-open 旗),
// 不引打印库不造 v-html; 打印开关由企业设置两闸控制 (调用方在打开前判)。
import { ref } from 'vue'
import { Printer, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'

export interface PayrollPrintColumn {
  label: string
  /** 取行内字段键 (rows 元素按 key 取值渲染, 避免插槽复杂化) */
  key: string
}

const props = defineProps<{
  title: string
  /** 抬头信息行 (公司名/员工/日期等, 键值对有序) */
  meta: { label: string; value: string }[]
  columns: PayrollPrintColumn[]
  rows: Record<string, string>[]
  /** 落款摘要 (合计等) */
  summary?: string
}>()
const open = defineModel<boolean>('open', { default: false })
const printing = ref(false)

function doPrint(): void {
  printing.value = true
  document.body.classList.add('print-sheet-open')
  window.print()
  document.body.classList.remove('print-sheet-open')
  printing.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="finance"
    :title="`打印预览 · ${props.title}`"
    @close="open = false"
  >
    <div class="mt-4 rounded-[10px] border border-line bg-white px-6 py-5 text-ink">
      <h2 class="text-center text-[15px] font-bold tracking-wide">
        {{ props.title }}
      </h2>
      <div class="mt-3 space-y-1 text-[12.5px]">
        <p
          v-for="m in props.meta"
          :key="m.label"
        >
          <span class="text-ink-3">{{ m.label }}：</span>{{ m.value || '—' }}
        </p>
      </div>
      <table class="mt-3 w-full border-collapse text-[12px]">
        <thead>
          <tr class="border border-line bg-panel-2 text-left">
            <th
              v-for="c in props.columns"
              :key="c.key"
              class="border border-line px-2 py-1.5 font-semibold"
            >
              {{ c.label }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(row, i) in props.rows"
            :key="i"
            class="border border-line"
          >
            <td
              v-for="c in props.columns"
              :key="c.key"
              class="border border-line px-2 py-1.5"
            >
              {{ row[c.key] ?? '—' }}
            </td>
          </tr>
        </tbody>
      </table>
      <p
        v-if="props.summary"
        class="mt-3 text-right text-[12.5px] font-semibold"
      >
        {{ props.summary }}
      </p>
      <div class="mt-8 flex justify-between text-[12px] text-ink-3">
        <span>员工签字：__________</span>
        <span>HR 签字：__________</span>
        <span>日期：__________</span>
      </div>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
        <button
          class="btn primary"
          :disabled="printing"
          @click="doPrint"
        >
          <Printer class="h-3.5 w-3.5" /> {{ printing ? '调起打印…' : '打印' }}
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 打印态单据 (Teleport 直挂 body; 与预览同形 —— 打印保真需要独立于应用树的节点) -->
  <Teleport to="body">
    <div class="print-sheet">
      <h2>{{ props.title }}</h2>
      <p
        v-for="m in props.meta"
        :key="m.label"
      >
        {{ m.label }}：{{ m.value || '—' }}
      </p>
      <table>
        <thead>
          <tr>
            <th
              v-for="c in props.columns"
              :key="c.key"
            >
              {{ c.label }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(row, i) in props.rows"
            :key="i"
          >
            <td
              v-for="c in props.columns"
              :key="c.key"
            >
              {{ row[c.key] ?? '—' }}
            </td>
          </tr>
        </tbody>
      </table>
      <p
        v-if="props.summary"
        style="text-align: right; font-weight: 600"
      >
        {{ props.summary }}
      </p>
      <p style="margin-top: 32px">
        员工签字：__________　　HR 签字：__________　　日期：__________
      </p>
    </div>
  </Teleport>
</template>

<style>
/* 打印态: 隐藏应用根, 只留 Teleport 到 body 的单据页 (非 scoped —— 需作用到 body 直挂节点) */
.print-sheet {
  display: none;
}
@media print {
  body.print-sheet-open > #app {
    display: none !important;
  }
  body.print-sheet-open > .print-sheet {
    display: block !important;
    padding: 24px;
    font-size: 12px;
  }
}
</style>

<style scoped>
/* 预览态单据页自身不重复显示 (打印形态只走上面的 body 直挂节点) */
</style>
