<template>
  <div class="deco-layer" :class="`deco-${variant}`" aria-hidden="true">
    <span
      v-for="item in items"
      :key="item.id"
      class="deco-item"
      :style="{
        left: item.x,
        top: item.y,
        fontSize: `${item.size}px`,
        color: item.color,
        opacity: item.opacity,
        animationDelay: item.delay,
        animationDuration: item.duration,
        '--rot': `${item.rot}deg`
      }"
    >{{ item.char }}</span>
  </div>
</template>

<script setup lang="ts">
type DecorItem = {
  id: number
  char: string
  x: string
  y: string
  size: number
  color?: string
  opacity: number
  delay: string
  duration: string
  rot: number
}

const props = withDefaults(defineProps<{ variant?: 'auth' | 'app' }>(), { variant: 'app' })

/** 音符用彩色字符，校园元素用 emoji；只放在左右留白与上下边缘，避开中间的左右分栏卡片 */
const authItems: DecorItem[] = [
  { id: 1, char: '♪', x: '2.4%', y: '18%', size: 38, color: '#9db4ff', opacity: 0.85, delay: '-1s', duration: '8s', rot: -8 },
  { id: 2, char: '♫', x: '96%', y: '13%', size: 46, color: '#a9c1ff', opacity: 0.8, delay: '-3.4s', duration: '10s', rot: 10 },
  { id: 3, char: '♬', x: '3.4%', y: '67%', size: 42, color: '#8ff0c6', opacity: 0.8, delay: '-2.2s', duration: '9s', rot: 6 },
  { id: 4, char: '♩', x: '95.4%', y: '73%', size: 34, color: '#ffd479', opacity: 0.8, delay: '-5s', duration: '11s', rot: -12 },
  { id: 5, char: '🎓', x: '1.2%', y: '42%', size: 34, opacity: 0.75, delay: '-2.8s', duration: '12s', rot: -6 },
  { id: 6, char: '📚', x: '97.2%', y: '46%', size: 30, opacity: 0.7, delay: '-4.2s', duration: '10.5s', rot: 8 },
  { id: 7, char: '🎤', x: '12%', y: '3%', size: 28, opacity: 0.7, delay: '-6s', duration: '9.5s', rot: 4 },
  { id: 8, char: '📷', x: '82%', y: '3.4%', size: 28, opacity: 0.7, delay: '-1.6s', duration: '11.5s', rot: -8 },
  { id: 9, char: '🎬', x: '7%', y: '92%', size: 28, opacity: 0.6, delay: '-3.8s', duration: '10s', rot: 6 },
  { id: 10, char: '🎵', x: '88%', y: '93%', size: 26, opacity: 0.6, delay: '-5.6s', duration: '9s', rot: -10 },
  { id: 11, char: '🎶', x: '44%', y: '2.2%', size: 24, opacity: 0.5, delay: '-2.4s', duration: '12s', rot: 8 },
  { id: 12, char: '🍃', x: '64%', y: '2.6%', size: 22, opacity: 0.45, delay: '-7s', duration: '13s', rot: -6 },
  { id: 13, char: '✏️', x: '1.4%', y: '85%', size: 26, opacity: 0.65, delay: '-4.6s', duration: '11s', rot: 10 },
  { id: 14, char: '♪', x: '97.6%', y: '89%', size: 26, color: '#c3b0ff', opacity: 0.8, delay: '-6.4s', duration: '8.5s', rot: 14 }
]

const appItems: DecorItem[] = [
  { id: 1, char: '🎵', x: '0.35%', y: '22%', size: 19, opacity: 0.55, delay: '-1.2s', duration: '9s', rot: -8 },
  { id: 2, char: '♪', x: '97.8%', y: '30%', size: 26, color: '#6f90ff', opacity: 0.6, delay: '-3.1s', duration: '8s', rot: 10 },
  { id: 3, char: '♫', x: '97.9%', y: '58%', size: 24, color: '#7c5ce6', opacity: 0.55, delay: '-5.2s', duration: '10s', rot: -12 },
  { id: 4, char: '🎓', x: '0.5%', y: '70%', size: 19, opacity: 0.5, delay: '-2.4s', duration: '11s', rot: 6 },
  { id: 5, char: '📚', x: '97.7%', y: '86%', size: 22, opacity: 0.5, delay: '-4.4s', duration: '12s', rot: -6 },
  { id: 6, char: '♬', x: '0.3%', y: '42%', size: 18, color: '#1fa971', opacity: 0.55, delay: '-6.1s', duration: '9.5s', rot: -10 },
  { id: 7, char: '🎤', x: '97.9%', y: '14%', size: 20, opacity: 0.5, delay: '-3.6s', duration: '10.5s', rot: 8 },
  { id: 8, char: '🎬', x: '0.6%', y: '90%', size: 18, opacity: 0.5, delay: '-5.8s', duration: '11.5s', rot: -8 },
  { id: 9, char: '♩', x: '97.9%', y: '48%', size: 18, color: '#e0902a', opacity: 0.6, delay: '-1.8s', duration: '8.5s', rot: 12 },
  { id: 10, char: '📷', x: '0.35%', y: '34%', size: 18, opacity: 0.5, delay: '-7s', duration: '12.5s', rot: 4 }
]

const items = props.variant === 'auth' ? authItems : appItems
</script>
