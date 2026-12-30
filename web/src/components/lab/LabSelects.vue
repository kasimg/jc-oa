<script setup lang="ts">
// 组件工作台 · 选择节 — OaSelect (单选, 打字筛选常驻) / MultiSelect (chips 多选) / ActionMenu (更多 ▾ 菜单)。
// 2026-11-16 三轮定案: 单选退格 = 清空 (无输入时), × 有值常驻; 壳宽不随值跳。
// mock 全部组件内自持 (lab 铁律: 不引 data 层、不发请求)。
import { shallowRef } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import ActionMenu from '@/components/ActionMenu.vue'
import { toast } from '@/stores/toast'

const SHIFTS = [{ v: '早班', t: '早班' }, { v: '中班', t: '中班' }, { v: '晚班', t: '晚班' }, { v: '夜班', t: '夜班' }]
const shift = shallowRef('')
const shiftWidth = shallowRef('晚班')

// MultiSelect = 通用多选壳 (chips 多选, 打字筛选; options 任意注入)。
// 默认单行 (2026-11-16 翻默认): chips 多了收「…」, 悬停看全量; 初始给 5 人让溢出形态一眼可见
const PEOPLE = ['陈嘉禾', '林知远', '苏晚晴', '周慕云', '赵青崖', '沈砚秋']
const picked = shallowRef<string[]>(['陈嘉禾', '林知远', '苏晚晴', '周慕云', '赵青崖'])

// disabled 候选 + quickAdd (样式统一 刀5): 灰显不可选; 打「新行业」点底部新增, act 本地 push 进 options
const INDUSTRIES = shallowRef<{ v: string, t: string, disabled?: boolean }[]>([
  { v: '制造', t: '制造业' },
  { v: '教育', t: '教育' },
  { v: '金融', t: '金融业（已停用）', disabled: true },
])
const industries = shallowRef<string[]>([])
async function addIndustry(q: string): Promise<void> {
  INDUSTRIES.value = [...INDUSTRIES.value, { v: q, t: q }]
  industries.value = [...industries.value, q]
}

const menuItems = [
  { key: 'edit', label: '编辑' },
  { key: 'copy', label: '复制' },
  { key: 'remove', label: '删除', danger: true },
]
function onMenu(key: string): void {
  const hit = menuItems.find((m) => m.key === key)
  toast(hit ? `已${hit.label}（演示数据）` : `已选择 ${key}`, 'info')
}
</script>

<template>
  <section>
    <h3 class="text-[15px] font-bold text-ink">
      选择
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      单选 OaSelect（打字筛选 + × 清空 + 退格清空）/ 多选 MultiSelect（chips 默认单行，多了收「…」悬停看全量 + × 逐个摘除 + 退格删末项）/ 行内更多操作 ActionMenu。
    </p>
    <div class="card card-pad mt-3 flex flex-col gap-4">
      <div class="grid gap-4 md:grid-cols-2">
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">单选 · OaSelect（聚焦后按退格 = 清空）</span>
          <OaSelect
            v-model="shift"
            size="md"
            placeholder="班次：全部"
            :options="SHIFTS"
          />
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">单选 · 清空前后壳宽一致</span>
          <div class="flex items-center gap-2">
            <OaSelect
              v-model="shiftWidth"
              class="iw-l"
              size="md"
              :options="SHIFTS"
            />
            <span class="text-[11.5px] text-ink-3">有值 / 清空后宽度都不变</span>
          </div>
        </label>
        <div>
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">行内菜单 · ActionMenu</span>
          <div class="flex h-9 items-center gap-2">
            台账行示例
            <ActionMenu
              :items="menuItems"
              @select="onMenu"
            />
          </div>
        </div>
      </div>
      <label class="block">
        <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">多选 · MultiSelect（默认单行，溢出收「…」悬停看全量；退格删末项）</span>
        <MultiSelect
          v-model="picked"
          :options="PEOPLE"
          placeholder="打字搜索，可多选"
        />
      </label>
      <label class="block">
        <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">多选 · disabled 候选 + quickAdd（打「新行业」点底部新增）</span>
        <MultiSelect
          v-model="industries"
          :options="INDUSTRIES"
          :quick-add="{ text: '+ 新增行业', act: addIndustry }"
          placeholder="打字搜索行业"
        />
      </label>
      <div class="text-[12px] text-ink-3">
        回显: 班次「{{ shift || '—' }}」 · 已选人员「{{ picked.length ? picked.join('、') : '—' }}」 · 行业「{{ industries.join('、') || '—' }}」
      </div>
    </div>
  </section>
</template>
