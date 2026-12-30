<script setup lang="ts">
// 组件工作台 · 输入节 — .inp 文本/数字/金额 + 宽度四档 s/m/l/fill + OaSearch + textarea 唯一档 + OaFieldGroup 字段分组 + AttachPicker 附件选择 + OaChoiceField 五档双型。
// 红线: 输入宽度只许四档 (iw-s/m/l/fill, 禁档外 px); textarea 禁 rows; 搜索框一律走 OaSearch。
import { shallowRef } from 'vue'
import OaSearch from '@/components/OaSearch.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import type { ChoiceLayout } from '@/components/OaChoiceField.vue'
import OaFieldGroup from '@/components/OaFieldGroup.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import type { AttachFile } from '@/biz/attach'

const text = shallowRef('')
const num = shallowRef('')
const amount = shallowRef('')
const keyword = shallowRef('')
const note = shallowRef('')
const wide = shallowRef('')
const attaches = shallowRef<AttachFile[]>([])

// OaChoiceField 布局五档演示 (radio / check 双型同一套; 同一值五组联动)
const LAYOUTS: ChoiceLayout[] = ['col', 'row', 'grid-2', 'grid-3', 'grid-4']
const radioVal = shallowRef('daily')
const checkVal = shallowRef(['auto'])
const DIGEST = [{ v: 'daily', t: '每日汇总' }, { v: 'weekly', t: '每周汇总' }, { v: 'off', t: '关闭' }]
const FEATURES = ['自动导出', '变更提醒', '周末汇总', '月度归档']
</script>

<template>
  <section>
    <h3 class="text-[15px] font-bold text-ink">
      输入
    </h3>
    <p class="mt-1 text-[12.5px] text-ink-3">
      .inp 唯一档 (34px); 宽度四档 = s 120 / m 170 / l 240 / fill 撑满（搜索框缺省 l 240，ListPane）; 搜索框 = OaSearch (两高度档 + 可选清除); textarea 唯一档 (min-h 72, 禁 rows); 单选/勾选宽度随词面 = 设计而非遗漏。
    </p>
    <div class="card card-pad mt-3 flex flex-col gap-4">
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          宽度四档（全部输入类控件同一套）
        </div>
        <div class="mt-2 flex flex-wrap items-end gap-3">
          <label class="block">
            <span class="mb-1.5 block text-[12px] text-ink-3">s · 120</span>
            <input
              class="inp iw-s"
              placeholder="短值"
            >
          </label>
          <label class="block">
            <span class="mb-1.5 block text-[12px] text-ink-3">m · 170</span>
            <input
              class="inp iw-m"
              placeholder="中值"
            >
          </label>
          <label class="block">
            <span class="mb-1.5 block text-[12px] text-ink-3">l · 240</span>
            <input
              class="inp iw-l"
              placeholder="长值 / 日期"
            >
          </label>
          <label
            class="block"
            style="flex:1; min-width:180px;"
          >
            <span class="mb-1.5 block text-[12px] text-ink-3">fill · 撑满</span>
            <input
              v-model="wide"
              class="inp w-full"
              placeholder="撑满容器"
            >
          </label>
        </div>
        <div class="mt-2 text-[11.5px] text-ink-3">
          档外 px 禁（含 lab）; 表格列宽不属输入宽度, 不受四档约束。
        </div>
      </div>
      <div class="grid gap-4 md:grid-cols-2">
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">文本</span>
          <input
            v-model="text"
            class="inp"
            placeholder="请输入名称"
          >
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">数字</span>
          <input
            v-model="num"
            type="number"
            class="inp"
            placeholder="请输入数量"
          >
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">金额 (单位后缀)</span>
          <span class="relative block">
            <input
              v-model="amount"
              type="number"
              class="inp pr-[38px]"
              placeholder="请输入金额"
            >
            <span class="pointer-events-none absolute right-[11px] top-1/2 -translate-y-1/2 text-[12.5px] text-ink-3">元</span>
          </span>
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">禁用态</span>
          <input
            class="inp"
            value="不可编辑的既有值"
            disabled
          >
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">搜索 · 表单档 (34)</span>
          <OaSearch
            v-model="keyword"
            clearable
            placeholder="搜索名称…"
          />
        </label>
        <label class="block">
          <span class="mb-1.5 block text-[12.5px] font-semibold text-ink">搜索 · 筛选条档 (36)</span>
          <OaSearch
            :model-value="''"
            :size="36"
            placeholder="搜索…"
          />
        </label>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          textarea 唯一档 (min-h 72 / max-h 160 封顶后内滚)
        </div>
        <OaTextarea
          v-model="note"
          class="mt-2"
          placeholder="多行备注…"
        />
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          OaFieldGroup · fieldset + 双列 grid 组件定死（整行字段 col-span-2）
        </div>
        <OaFieldGroup
          class="mt-2"
          legend="字段分组"
        >
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">字段 A</label>
            <input
              class="inp"
              placeholder="左列"
            >
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">字段 B</label>
            <input
              class="inp"
              placeholder="右列"
            >
          </div>
          <div class="col-span-2">
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
            <OaTextarea placeholder="整行备注…" />
          </div>
        </OaFieldGroup>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          AttachPicker · 附件选择唯一件（v-model AttachFile[] 七键；mock 轨 api-on=false 不发请求，至多 3 个）
        </div>
        <AttachPicker
          v-model="attaches"
          class="mt-2"
          :api-on="false"
          biz="report"
          :limit="3"
        />
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          OaChoiceField · 单选 · 布局五档（col / row / grid-2 / grid-3 / grid-4；同一值五组联动）
        </div>
        <div class="mt-2 flex flex-col gap-3">
          <div
            v-for="layout in LAYOUTS"
            :key="layout"
          >
            <div class="mb-1 text-[11.5px] text-ink-3">
              {{ layout }}
            </div>
            <OaChoiceField
              v-model="radioVal"
              type="radio"
              :layout="layout"
              :name="`lab-radio-${layout}`"
              :options="DIGEST"
            />
          </div>
        </div>
      </div>
      <div>
        <div class="text-[11.5px] font-semibold text-ink-3">
          OaChoiceField · 勾选 · 同一套布局五档（多值就地增删）
        </div>
        <div class="mt-2 flex flex-col gap-3">
          <div
            v-for="layout in LAYOUTS"
            :key="layout"
          >
            <div class="mb-1 text-[11.5px] text-ink-3">
              {{ layout }}
            </div>
            <OaChoiceField
              v-model="checkVal"
              type="check"
              :layout="layout"
              :options="FEATURES"
            />
          </div>
        </div>
      </div>
      <div class="text-[12px] text-ink-3">
        回显: 文本「{{ text || '—' }}」 · 数字「{{ num || '—' }}」 · 金额「{{ amount || '—' }}」 · 搜索「{{ keyword || '—' }}」 · 备注「{{ note || '—' }}」 · 附件「{{ attaches.length }} 个」 · 汇总「{{ DIGEST.find(d => d.v === radioVal)?.t }}」 · 功能「{{ checkVal.join('、') || '—' }}」
      </div>
    </div>
  </section>
</template>
