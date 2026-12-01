<template>
  <span>{{ display }}</span>
</template>

<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'

const props = withDefaults(defineProps<{ value: number; duration?: number }>(), { duration: 520 })

const display = ref(0)
let frame = 0

const prefersReducedMotion = () =>
  window.matchMedia('(prefers-reduced-motion: reduce)').matches

/** easeOutQuart：数字先快后慢，收尾平稳，和滚动渐显的缓动一致 */
function animateTo(target: number) {
  cancelAnimationFrame(frame)
  const from = display.value
  if (prefersReducedMotion() || from === target) {
    display.value = target
    return
  }
  const start = performance.now()
  const delta = target - from
  const tick = (now: number) => {
    const progress = Math.min(1, (now - start) / props.duration)
    const eased = 1 - Math.pow(1 - progress, 4)
    display.value = Math.round(from + delta * eased)
    if (progress < 1) frame = requestAnimationFrame(tick)
  }
  frame = requestAnimationFrame(tick)
}

watch(() => props.value, animateTo, { immediate: true })

onUnmounted(() => cancelAnimationFrame(frame))
</script>
