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
// 多选显示统一刀: 下拉面板顶部可逐框切「单行显示 / 多行显示」; 单行按实际宽度尽量多显 + 「+N」,
// 人员标签只显姓名、悬停看本人详情, 悬停「+N」可滚动看全部已选; 初始给 5 人让折叠/展开形态一眼可见
const PEOPLE = [
  { v: '陈嘉禾', t: '陈嘉禾 #1', name: '陈嘉禾', detail: '陈嘉禾 · 研发部 · 账号 chenjh' },
  { v: '林知远', t: '林知远 #2', name: '林知远', detail: '林知远 · 研发部 · 账号 linzy' },
  { v: '苏晚晴', t: '苏晚晴 #3', name: '苏晚晴', detail: '苏晚晴 · 产品部 · 账号 suwq' },
  { v: '周慕云', t: '周慕云 #4', name: '周慕云', detail: '周慕云 · 设计部 · 账号 zhoumy' },
  { v: '赵青崖', t: '赵青崖 #5', name: '赵青崖', detail: '赵青崖 · 市场部 · 账号 zhaoqy' },
  { v: '沈砚秋', t: '沈砚秋 #6', name: '沈砚秋', detail: '沈砚秋 · 财务部 · 账号 shenyq' },
  { v: '顾澜', t: '顾澜 #7', name: '顾澜', detail: '顾澜 · 运营部 · 账号 gulan' },
  { v: '宋亦然', t: '宋亦然 #8', name: '宋亦然', detail: '宋亦然 · 研发部 · 账号 songyr' },
  { v: '许知微', t: '许知微 #9', name: '许知微', detail: '许知微 · 产品部 · 账号 xuzw' },
  { v: '唐砚书', t: '唐砚书 #10', name: '唐砚书', detail: '唐砚书 · 设计部 · 账号 tangys' },
  { v: '温以宁', t: '温以宁 #11', name: '温以宁', detail: '温以宁 · 人事部 · 账号 wenyining' },
  { v: '陆星河', t: '陆星河 #12', name: '陆星河', detail: '陆星河 · 行政部 · 账号 luxh' },
  { v: '欧阳长名字测试', t: '欧阳长名字测试 #13', name: '欧阳长名字测试', detail: '欧阳长名字测试 · 研发部 · 账号 ouyangceshi' },
]
const picked = shallowRef<string[]>(['陈嘉禾', '林知远', '苏晚晴', '周慕云', '赵青崖'])

// disabled 候选 + quickAdd (样式统一 刀5): 灰显不可选; 打「新行业」点底部新增, act 本地 push 进 options
const INDUSTRIES = shallowRef<{ v: string, t: string, disabled?: boolean }[]>([
  { v: '制造', t: '制造业' },
  { v: '教育', t: '教育' },
  { v: '医疗', t: '医疗健康（医疗器械与生物医药研发生产）' },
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
      单选 OaSelect（打字筛选 + × 清空 + 退格清空）/ 多选 MultiSelect（单行按框宽尽量多显、余数收「+N」，多行换行全显；面板顶部逐框切换显示方式；人员标签只显姓名，悬停姓名看本人详情、悬停「+N」可滚动看全部已选；× 逐个摘除 / 退格删末项）/ 行内更多操作 ActionMenu。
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
      <div class="block">
        <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">多选 · MultiSelect（人员：标签只显姓名、悬停看详情；面板顶部切单行/多行；「+N」悬停看全部；退格删末项）</span>
        <MultiSelect
          v-model="picked"
          class="w-full"
          :options="PEOPLE"
          placeholder="打字搜索，可多选"
        />
      </div>
      <div class="block">
        <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">多选 · disabled 候选 + quickAdd（打「新行业」点底部新增）</span>
        <MultiSelect
          v-model="industries"
          :options="INDUSTRIES"
          :quick-add="{ text: '+ 新增行业', act: addIndustry }"
          placeholder="打字搜索行业"
        />
      </div>
      <div class="text-[12px] text-ink-3">
        回显: 班次「{{ shift || '—' }}」 · 已选人员「{{ picked.length ? picked.join('、') : '—' }}」 · 行业「{{ industries.join('、') || '—' }}」
      </div>
    </div>
  </section>
</template>
