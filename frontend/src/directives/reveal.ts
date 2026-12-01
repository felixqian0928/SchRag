import type { Directive } from 'vue'

type RevealOptions = { delay?: number; offset?: number }
type RevealValue = number | RevealOptions | undefined

const prefersReducedMotion = () =>
  typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches

let observer: IntersectionObserver | null = null

function getObserver(): IntersectionObserver {
  if (!observer) {
    observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (!entry.isIntersecting) continue
          const el = entry.target as HTMLElement
          el.classList.add('is-revealed')
          observer?.unobserve(el)
          // 动画结束后摘掉属性，避免 [data-reveal] 的 transition 覆盖卡片自身的 hover 过渡
          const delay = Number(el.style.getPropertyValue('--reveal-delay').replace('ms', '')) || 0
          window.setTimeout(() => {
            el.removeAttribute('data-reveal')
            el.style.removeProperty('--reveal-delay')
            el.style.removeProperty('--reveal-offset')
          }, delay + 560)
        }
      },
      // 元素露出约 8% 且越过底部 6% 时触发，避免刚露一点就播完
      { threshold: 0.08, rootMargin: '0px 0px -6% 0px' }
    )
  }
  return observer
}

function resolveDelay(value: RevealValue): number {
  if (typeof value === 'number') return value
  return value?.delay ?? 0
}

function resolveOffset(value: RevealValue): number {
  if (typeof value === 'number') return 26
  return value?.offset ?? 26
}

/** 进入可视区时渐显 + 上浮，只播一次 */
export const vReveal: Directive<HTMLElement, RevealValue> = {
  mounted(el, binding) {
    if (prefersReducedMotion()) {
      el.classList.add('is-revealed')
      return
    }
    el.dataset.reveal = ''
    const delay = resolveDelay(binding.value)
    if (delay) el.style.setProperty('--reveal-delay', `${delay}ms`)
    const offset = resolveOffset(binding.value)
    if (offset !== 18) el.style.setProperty('--reveal-offset', `${offset}px`)
    getObserver().observe(el)
  },
  unmounted(el) {
    observer?.unobserve(el)
  }
}
