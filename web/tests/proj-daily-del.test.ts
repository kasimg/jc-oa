// @vitest-environment jsdom
// 日报多选删除 (2026-11-11): data 层 delDaily mock 轨按天删整天 (legacy 供应商行连带清) + 留痕与后端
// change_log「删除日报」逐字同口径; 日报页签勾选 → 删除钮 → ConfirmBox 确认 → 行消失;
// 「供应商与量」三列 (各单位完成量 / 完成量合计 / 应付) 随日报汇总单轨成死数, 同刀退役。
import { createApp, h, nextTick, type Component } from 'vue'
import { createPinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import ProjDailyTab from '@/components/ProjDailyTab.vue'
import ProjPartiesTab from '@/components/ProjPartiesTab.vue'
import { PROJECTS, type Project } from '@/data/projects'
import { delDaily } from '@/data/projectDaily'

const P = PROJECTS.find((p) => p.parties.length) as Project
const SUP = P.parties[0]!.sup

/** 三行两天: 2026-10-10 汇总行 + legacy 供应商行并存 (历史形状), 2026-10-11 单汇总行 */
function seedDaily(): void {
  P.daily = [
    { date: '2026-10-10', sup: '__ALL__', by: '测试', quality: 98, items: [{ type: '内容审核', unit: '条', qty: 40 }], heads: {} },
    { date: '2026-10-10', sup: SUP, by: '测试', quality: '', items: [{ type: '内容审核', unit: '条', qty: 10 }], heads: {} },
    { date: '2026-10-11', sup: '__ALL__', by: '测试', quality: '', items: [{ type: '内容审核', unit: '条', qty: 5 }], heads: {} },
  ]
}

async function mountCmp(cmp: Component, project: Project): Promise<HTMLDivElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  createApp({ render: () => h(cmp, { project }) }).use(createPinia()).mount(el)
  await nextTick()
  await nextTick()
  return el
}
function btn(el: HTMLDivElement, text: string): HTMLButtonElement {
  return [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement
}
/** 删除钮住 OaTable 选中条 #batch-actions (刀2c: 计数归选中条「已选 N 项」, 钮上不带尾巴);
 *  前缀定位 (「确认删除」不以此词开头); 勾 0 行时选中条整条不出现 → undefined */
function delBtn(el: HTMLDivElement): HTMLButtonElement | undefined {
  return [...el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('删除'))
}
async function flush(): Promise<void> {
  await new Promise((r) => setTimeout(r, 0))
  await nextTick()
}

beforeEach(() => {
  document.body.innerHTML = ''
  seedDaily()
})

describe('delDaily (data 层 mock 轨)', () => {
  it('按天删整天 (legacy 供应商行连带) + 留痕 detail 与后端同口径; 空选拒', async () => {
    const keepLogs = [...P.logs]
    try {
      await delDaily(P.id, ['2026-10-10'])
      expect((P.daily ?? []).map((d) => d.date)).toEqual(['2026-10-11'])
      expect(P.logs[0]).toMatchObject({ act: '删除日报', detail: '删除日报：2026-10-10 日产量 50' })
      await expect(delDaily(P.id, [])).rejects.toThrow('要删除的日报日期为必填')
    } finally {
      P.logs = keepLogs
    }
  })
})

describe('日报页签多选删除 (ProjDailyTab)', () => {
  it('未勾选时无删除钮 (选中条不出现); 勾选 → 选中条计数 → 删除 → 确认弹窗点明不可恢复 → 确认后该天行消失', async () => {
    const keepLogs = [...P.logs]
    try {
      const el = await mountCmp(ProjDailyTab, P)
      // 删除钮住选中条 #batch-actions (勾 0 行整条不出现 = 内建禁用语义, 替代原卡头 disabled 钮)
      expect(delBtn(el)).toBeUndefined()
      const boxes = [...el.querySelectorAll('tbody input[type="checkbox"]')] as HTMLInputElement[]
      expect(boxes.length).toBe(2) // 一天一行
      boxes[0]!.checked = true
      boxes[0]!.dispatchEvent(new Event('change'))
      await nextTick()
      expect(el.textContent).toContain('已选 1 项')
      expect(delBtn(el)!.disabled).toBe(false)
      delBtn(el)!.click()
      await nextTick()
      expect(el.textContent).toContain('删除后不可恢复')
      btn(el, '确认删除').click()
      await flush()
      expect((P.daily ?? []).length).toBeLessThan(3)
      expect(el.querySelectorAll('tbody input[type="checkbox"]').length).toBe(1)
      expect(el.textContent).not.toContain('删除后不可恢复') // 弹窗已关
      expect(el.textContent).not.toContain('已选') // 删除后清空勾选, 选中条消失
    } finally {
      P.logs = keepLogs
    }
  })
})

describe('供应商与量三列退役 (ProjPartiesTab)', () => {
  it('表头不再出「各单位完成量 / 完成量合计 / 应付」, 供应商与操作列保留', async () => {
    const el = await mountCmp(ProjPartiesTab, P)
    const heads = [...el.querySelectorAll('thead th')].map((th) => th.textContent?.trim() ?? '')
    expect(heads.join('|')).not.toMatch(/完成量|应付/)
    expect(heads).toContain('供应商')
    expect(heads).toContain('操作')
  })
})
