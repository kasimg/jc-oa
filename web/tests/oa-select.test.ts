// 丙3 · 通用单选下拉 OaSelect (DictSearchSelect 升级更名 2026-11-05 统一刀) + 抽屉收款银行接线
// 钉三件事: ① 组件筛选吃 biz/selectSearch.filterOptions 同一口径, 点选才落 v-model ——
// 纯下拉不可手输, 打出来的字不会变成一个值; ② 回显/换选/键盘路径; ③ 抽屉 bank 挂组件
// 且选项走 dictLabels(findDictRow('bankList')) (A1 红线: 不直摸 values/keys 平行数组)。
// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import OaSelect from '@/components/OaSelect.vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

/** 仓内无 @vue/test-utils: createApp 挂宿主壳 (render.test.ts 同款 jsdom 模式) */
function mountSelect(options: string[], initial: string, extra: Record<string, unknown> = {}): {
    host: HTMLElement
    picked: ReturnType<typeof ref<string>>
    events: string[]
    q: (sel: string) => HTMLElement | null
    setQ: (v: string) => Promise<void>
    unmount: () => void
} {
    const host = document.createElement('div')
    document.body.appendChild(host)
    const picked = ref(initial)
    const events: string[] = []
    const Shell = defineComponent(() => {
        return () => h(OaSelect, {
            ...extra,
            options,
            modelValue: picked.value,
            'onUpdate:modelValue': (v: string) => {
                events.push(v)
                picked.value = v
            },
        })
    })
    const app = createApp(Shell)
    app.mount(host)
    // 弹层 Teleport 到 document.body，其余元素仍在 host 内
    const q = (sel: string): HTMLElement | null => host.querySelector(sel) ?? document.body.querySelector(sel)
    const setQ = async (v: string): Promise<void> => {
        const inp = host.querySelector<HTMLInputElement>('.oas-inp')!
        inp.value = v
        inp.dispatchEvent(new Event('input'))
        inp.dispatchEvent(new Event('focus'))
        await nextTick()
    }
    return { host, picked, events, q, setQ, unmount: () => app.unmount() }
}

const BANKS = ['工商银行', '中国银行', '招商银行', '浦发银行']

describe('OaSelect 筛选与取值', () => {
    afterEach(() => {
        document.body.innerHTML = ''
    })

    it('回显现值; 空值时显示 placeholder', () => {
        const a = mountSelect(BANKS, '招商银行')
        expect(a.q('.oas-cur')!.textContent).toBe('招商银行')
        a.unmount()
        const b = mountSelect(BANKS, '')
        expect(b.q('.oas-cur')).toBeNull()
        expect(b.host.querySelector<HTMLInputElement>('.oas-inp')!.placeholder).toBe('请选择')
        b.unmount()
    })

    it('❌ 清空: 有值才出, 点击回空不开面板; 空值/禁用态不出', async () => {
        const m = mountSelect(BANKS, '招商银行')
        const x = m.q('.oas-x')!
        expect(x).not.toBeNull()
        x.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }))
        await nextTick()
        expect(m.picked.value).toBe('')
        expect(m.events).toContain('')
        expect(m.q('.oa-pop')).toBeNull() // 不开面板
        expect(m.q('.oas-x')).toBeNull() // 清完即隐
        m.unmount()
        const d = mountSelect(BANKS, '招商银行', { disabled: true })
        expect(d.q('.oas-x')).toBeNull()
        d.unmount()
    })

    it('输入筛选项 (filterOptions 同口径: 包含匹配), 点选才落 v-model', async () => {
        const m = mountSelect(BANKS, '')
        await m.setQ('中国')
        const opts = [...document.body.querySelectorAll('.oa-opt')].map((o) => o.textContent)
        expect(opts).toEqual(['中国银行']) // 工商/招商/浦发不含「中国」字面
        document.body.querySelector<HTMLElement>('.oa-opt')!.dispatchEvent(new MouseEvent('mousedown'))
        await nextTick()
        expect(m.picked.value).toBe('中国银行')
        expect(m.events).toEqual(['中国银行'])
        // 选后面板关、查询清
        expect(m.q('.oa-pop')).toBeNull()
        m.unmount()
    })

    it('手打的字不落 v-model: 输入「不存在银行」只出空态, 值不动', async () => {
        const m = mountSelect(BANKS, '')
        await m.setQ('不存在的银行')
        expect(document.body.querySelector('.oa-empty')!.textContent).toBe('无匹配项')
        expect(m.picked.value).toBe('')
        expect(m.events).toEqual([])
        m.unmount()
    })

    it('Enter 选中当前高亮项', async () => {
        const m = mountSelect(BANKS, '')
        await m.setQ('银') // 四家全命中
        m.host.querySelector<HTMLInputElement>('.oas-inp')!.dispatchEvent(
            new KeyboardEvent('keydown', { key: 'ArrowDown' }),
        )
        m.host.querySelector<HTMLInputElement>('.oas-inp')!.dispatchEvent(
            new KeyboardEvent('keydown', { key: 'Enter' }),
        )
        await nextTick()
        expect(m.picked.value).toBe('中国银行') // idx 0→1, 第二项
        m.unmount()
    })

    it('组词期间退格不清空已选、回车不选值；组词结束行为恢复', async () => {
        const m = mountSelect(BANKS, '招商银行')
        const inp = m.host.querySelector<HTMLInputElement>('.oas-inp')!
        inp.dispatchEvent(new CompositionEvent('compositionstart'))
        inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Backspace', cancelable: true }))
        await nextTick()
        expect(m.picked.value).toBe('招商银行')
        await m.setQ('') // 开面板 (组词期键盘让位与面板开合无关)
        inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }))
        await nextTick()
        expect(m.picked.value).toBe('招商银行') // 回车让给输入法, 不高亮选值
        inp.value = '中国'
        inp.dispatchEvent(new CompositionEvent('compositionend'))
        await nextTick()
        inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }))
        await nextTick()
        expect(m.picked.value).toBe('中国银行') // 落字后恢复键盘选值
        m.unmount()
    })

    it('按键自带 isComposing 时同样让位（无 compositionstart 也拦得住）', async () => {
        const m = mountSelect(BANKS, '招商银行')
        m.host.querySelector<HTMLInputElement>('.oas-inp')!.dispatchEvent(
            new KeyboardEvent('keydown', { key: 'Backspace', isComposing: true, cancelable: true }),
        )
        await nextTick()
        expect(m.picked.value).toBe('招商银行')
        m.unmount()
    })

    it('壳宽缺省 160px: 无显式宽度类挂 oas-w, 不再落内联 min-width', () => {
        const m = mountSelect(BANKS, '招商银行')
        const shell = m.q('.oas')!
        expect(shell.classList.contains('oas-w')).toBe(true)
        expect(shell.style.minWidth).toBe('') // canvas 量测退役, 无内联压宽
        m.unmount()
    })

    it('显式宽度类让位: w-*/iw-* 时缺省宽类不挂', () => {
        const w = mountSelect(BANKS, '', { class: 'w-72' })
        expect(w.q('.oas')!.classList.contains('oas-w')).toBe(false)
        expect(w.q('.oas')!.classList.contains('w-72')).toBe(true)
        w.unmount()
        const iw = mountSelect(BANKS, '', { class: 'iw-m' })
        expect(iw.q('.oas')!.classList.contains('oas-w')).toBe(false)
        iw.unmount()
    })
})

// 连点闪退 (2026-11-06 财务看板口径下拉): 旧码点壳 = 内框先失焦起 120ms 关闭计时 → click 重新展开 →
// 计时到点收掉。真浏览器 (Edge 无头 CDP 真鼠标) 复现: 第 2 下起「点后 40ms 开 → 300ms 关」。
// jsdom 的 mousedown 没有「挪焦点」默认动作, 这里分两半钉: 壳上按下 preventDefault + 计时器随焦点回来作废。
describe('OaSelect 壳点击 (连点不闪退)', () => {
    afterEach(() => {
        document.body.innerHTML = ''
    })
    const down = (el: Element): boolean => {
        const e = new MouseEvent('mousedown', { bubbles: true, cancelable: true })
        el.dispatchEvent(e)
        return e.defaultPrevented
    }
    const click = async (el: Element): Promise<void> => {
        el.dispatchEvent(new MouseEvent('click', { bubbles: true }))
        await nextTick()
    }

    it('壳上按下不抢焦点 (词面/壳), 打字框本身放行 (光标定位)', () => {
        const m = mountSelect(BANKS, '招商银行')
        expect(down(m.q('.oas-cur')!)).toBe(true)
        expect(down(m.q('.oas')!)).toBe(true)
        expect(down(m.q('.oas-inp')!)).toBe(false)
        m.unmount()
    })

    it('失焦关闭计时可撤: 120ms 内焦点回来不收', async () => {
        const m = mountSelect(BANKS, '')
        const inp = m.host.querySelector<HTMLInputElement>('.oas-inp')!
        inp.dispatchEvent(new FocusEvent('focus'))
        await nextTick()
        expect(m.q('.oa-pop')).not.toBeNull()
        inp.dispatchEvent(new FocusEvent('blur'))
        inp.dispatchEvent(new FocusEvent('focus'))
        await new Promise((r) => setTimeout(r, 160)) // 组件里是真 120ms 定时器 (不用 fake timers: 会打断 nextTick)
        expect(m.q('.oa-pop')).not.toBeNull()
        m.unmount()
    })

    it('点壳开合切换 (原生 select 手感); 弹层里点击不收; 点打字框只开不关', async () => {
        const m = mountSelect(BANKS, '')
        await click(m.q('.oas')!)
        expect(m.q('.oa-pop')).not.toBeNull()
        await click(m.q('.oa-pop')!)
        expect(m.q('.oa-pop')).not.toBeNull()
        await click(m.q('.oas')!)
        expect(m.q('.oa-pop')).toBeNull()
        await click(m.q('.oas')!)
        expect(m.q('.oa-pop')).not.toBeNull()
        m.unmount()

        const s = mountSelect(BANKS, '')
        await click(s.q('.oas-inp')!)
        await click(s.q('.oas-inp')!)
        expect(s.q('.oa-pop')).not.toBeNull()
        s.unmount()
    })
})

describe('抽屉收款银行接线 (源码扫描 + 字典源)', () => {
    it('抽屉 bank 挂 OaSelect, 选项走 dictLabels(findDictRow) 语义出口', () => {
        // 2026-11-01 巨页拆分: 收款账户区抽到 SupplierAccountFields.vue, 扫描面=抽屉+组件并集 (断言内容不变)
        const drawer = ['src/components/SupplierChangeDrawer.vue', 'src/components/SupplierAccountFields.vue']
            .map((f) => readFileSync(join(process.cwd(), f), 'utf8')).join('')
        expect(drawer).toContain('OaSelect')
        expect(drawer).toContain('dictLabels(findDictRow(\'bankList\'))')
        // 不允许直摸平行数组 (A1 红线词面)
        expect(drawer).not.toMatch(/findDictRow\('bankList'\)\?\.values/)
    })

    it('mock 字典 bankList 已补常用银行至 20 家 (与 server seed 同一批)', async () => {
        const { findDictRow } = await import('@/data/system')
        const labels = findDictRow('bankList')?.values ?? []
        for (const b of ['工商银行', '农业银行', '中国银行', '建设银行', '交通银行', '邮储银行', '招商银行',
            '浦发银行', '中信银行', '兴业银行', '民生银行', '光大银行', '平安银行', '江苏银行', '农商银行',
            '华夏银行', '广发银行', '浙商银行', '渤海银行', '恒丰银行']) {
            expect(labels).toContain(b)
        }
    })

    it('server seed bankList 同批 20 家 (幂等样板内追加, 词面对拍)', () => {
        const sql = readFileSync(join(process.cwd(), '../server/db/seed/system.sql'), 'utf8')
        expect(sql).toContain("('bankList', '邮储银行', '邮储银行', 10, NULL)")
        expect(sql).toContain("('bankList', '平安银行', '平安银行', 15, NULL)")
        expect(sql).toContain("('bankList', '华夏银行', '华夏银行', 16, NULL)")
        expect(sql).toContain("('bankList', '恒丰银行', '恒丰银行', 20, NULL)")
    })

    it('V285 迁移与种子同批 20 家词面 (老库回补入口)', () => {
        const sql = readFileSync(join(process.cwd(),
            '../server/src/main/resources/db/migration/V285__bank_list_enrich.sql'), 'utf8')
        for (const b of ['工商银行', '江苏银行', '农商银行', '中信银行', '邮储银行', '平安银行',
            '华夏银行', '广发银行', '浙商银行', '渤海银行', '恒丰银行']) {
            expect(sql).toContain(`('${b}', `)
        }
    })
})
