<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import type { BlockedIntervalVO } from '@/types/booking'

dayjs.extend(utc)
dayjs.extend(timezone)

/**
 * 时间轴（Night Signal 换肤）
 * - 按窗口内真实整点（Asia/Shanghai）生成刻度：整点窗 25 根、非整点窗 24 根，全部标签显示
 * - blockedIntervals 1:1 映射（不取整、不合并），两项图例
 * - 点击阻塞段按 reason 提示：OCCUPIED=该时段已被预订，CLOSED=非营业时段，暂不可预订
 * - 可选 selectedStart/selectedEnd 绘制按分钟定位的选中框（不传不显示，向后兼容）
 */
const props = withDefaults(
  defineProps<{
    displayStart: string
    displayEnd: string
    blocked: BlockedIntervalVO[]
    compact?: boolean
    selectedStart?: string
    selectedEnd?: string
  }>(),
  {
    compact: false,
    selectedStart: '',
    selectedEnd: '',
  },
)

const TZ = 'Asia/Shanghai'
const WINDOW_HOURS = 24

const start = computed(() => dayjs(props.displayStart).tz(TZ))
const end = computed(() =>
  props.displayEnd
    ? dayjs(props.displayEnd).tz(TZ)
    : start.value.add(WINDOW_HOURS, 'hour'),
)
const totalMs = computed(() => Math.max(end.value.diff(start.value), 1))

function toPercent(value: dayjs.Dayjs): number {
  const ratio = (value.diff(start.value) / totalMs.value) * 100
  return Math.min(Math.max(ratio, 0), 100)
}

interface Segment {
  key: string
  left: number
  width: number
  reason: BlockedIntervalVO['reason']
  fromMs: number
  toMs: number
}

const validBlocks = computed(() =>
  props.blocked
    .map((item, index) => ({
      index,
      reason: item.reason,
      from: dayjs(item.startTime).tz(TZ),
      to: dayjs(item.endTime).tz(TZ),
    }))
    .filter(
      (item) =>
        item.from.isValid() && item.to.isValid() && item.to.isAfter(item.from),
    )
    .sort((a, b) => a.from.valueOf() - b.from.valueOf()),
)

const segments = computed<Segment[]>(() =>
  validBlocks.value.map((item) => {
    const left = toPercent(item.from)
    const right = toPercent(item.to)
    return {
      key: `seg-${item.index}`,
      left,
      width: Math.max(right - left, 0.4),
      reason: item.reason,
      fromMs: item.from.valueOf(),
      toMs: item.to.valueOf(),
    }
  }),
)

interface Tick {
  key: string
  left: number
  text: string
  midnight: boolean
  first: boolean
  last: boolean
  onDark: boolean
  long: boolean
}

/**
 * 真实整点刻度：遍历 [displayStart, displayEnd] 内所有分钟=0 的时刻。
 * 整点起点含首尾共 25 根；半小时起点（如 14:30）为 15:00..次日 14:00 共 24 根，不伪造两端非整点刻度。
 */
const ticks = computed<Tick[]>(() => {
  const s = start.value
  const e = end.value
  if (!s.isValid() || !e.isValid()) return []
  const sMs = s.valueOf()
  const eMs = e.valueOf()
  if (eMs <= sMs) return []
  const isExactHour = s.minute() === 0 && s.second() === 0 && s.millisecond() === 0
  const firstAt = isExactHour ? s : s.startOf('hour').add(1, 'hour')
  const instants: dayjs.Dayjs[] = []
  let cursor = firstAt
  let guard = 0
  while (cursor.valueOf() <= eMs && guard < 48) {
    instants.push(cursor)
    cursor = cursor.add(1, 'hour')
    guard += 1
  }
  return instants.map((at, index) => {
    const last = index === instants.length - 1
    const midnight = index > 0 && !last && at.hour() === 0
    const left = toPercent(at)
    return {
      key: `tick-${at.valueOf()}`,
      left,
      midnight,
      text: midnight ? '次日' : String(at.hour()),
      // 贴边平移只在刻度确实位于 0% / 100% 时启用，非整点窗口首末刻度仍居中于刻度线
      first: index === 0 && left < 0.01,
      last: last && left > 99.99,
      onDark: validBlocks.value.some(
        (b) => !at.isBefore(b.from) && at.isBefore(b.to),
      ),
      long: at.hour() % 2 === 0,
    }
  })
})

const selection = computed(() => {
  if (!props.selectedStart || !props.selectedEnd) return null
  const s = dayjs(props.selectedStart).tz(TZ)
  const e = dayjs(props.selectedEnd).tz(TZ)
  if (!s.isValid() || !e.isValid()) return null
  const l = toPercent(s)
  const r = toPercent(e)
  if (r <= l) return null
  const width = Math.max(r - l, 0.8)
  return { left: Math.min(l, 100 - width), width }
})

const trackRef = ref<HTMLElement | null>(null)
const tip = ref<{ leftPx: number; text: string } | null>(null)
let tipTimer: ReturnType<typeof setTimeout> | null = null

function clearTip(): void {
  if (tipTimer !== null) {
    clearTimeout(tipTimer)
    tipTimer = null
  }
}

function onSegmentClick(segment: Segment): void {
  clearTip()
  const ws = start.value.valueOf()
  const we = end.value.valueOf()
  const from = dayjs(Math.max(segment.fromMs, ws)).tz(TZ)
  const to = dayjs(Math.min(segment.toMs, we)).tz(TZ)
  const cross = to.format('YYYY-MM-DD') !== from.format('YYYY-MM-DD')
  const reasonText =
    segment.reason === 'CLOSED'
      ? '非营业时段，暂不可预订'
      : '该时段已被预订'
  const text = `${from.format('HH:mm')}–${cross ? '次日 ' : ''}${to.format('HH:mm')} ${reasonText}`

  const track = trackRef.value
  const centerPx = track
    ? ((segment.left + segment.width / 2) / 100) * track.clientWidth
    : 150
  const width = track?.clientWidth ?? 300
  const leftPx = Math.max(88, Math.min(Math.max(width - 88, 88), centerPx))
  tip.value = { leftPx, text }
  tipTimer = setTimeout(() => {
    tip.value = null
    tipTimer = null
  }, 2400)
}

onBeforeUnmount(clearTip)
</script>

<template>
  <div
    class="timeline"
    :class="{ 'timeline--compact': compact, 'timeline--sel': Boolean(selection) }"
  >
    <div class="track-wrap">
      <div class="tl-tip" v-if="tip" :style="{ left: `${tip.leftPx}px` }">
        {{ tip.text }}
      </div>
      <div ref="trackRef" class="track">
        <span
          v-for="segment in segments"
          :key="segment.key"
          class="track__segment"
          :style="{ left: `${segment.left}%`, width: `${segment.width}%` }"
          @click.stop="onSegmentClick(segment)"
        />
        <i
          v-for="tick in ticks"
          :key="`m-${tick.key}`"
          class="track__mark"
          :class="{
            'track__mark--long': tick.long,
            'track__mark--on-dark': tick.onDark,
            'track__mark--first': tick.first,
            'track__mark--last': tick.last,
          }"
          :style="{ left: `${tick.left}%` }"
        />
        <i
          v-if="selection"
          class="track__sel"
          :style="{ left: `${selection.left}%`, width: `${selection.width}%` }"
        />
      </div>
    </div>

    <div class="scale">
      <span
        v-for="tick in ticks"
        :key="tick.key"
        class="scale__item"
        :class="{
          'scale__item--midnight': tick.midnight,
          'scale__item--first': tick.first,
          'scale__item--last': tick.last,
        }"
        :style="{ left: `${tick.left}%` }"
      >
        <em class="scale__text">{{ tick.text }}</em>
      </span>
    </div>

    <div class="legend">
      <span class="legend__item">
        <i class="legend__swatch legend__swatch--booked" />已预订时段
      </span>
      <span class="legend__item">
        <i class="legend__swatch legend__swatch--free" />可预订时段
      </span>
    </div>
  </div>
</template>

<style scoped>
.timeline {
  margin-top: 12px;
  position: relative;
  font-family: var(--font);
}

.timeline--sel {
  margin-top: 16px;
}

.timeline--compact {
  margin-top: 10px;
}

.track-wrap {
  position: relative;
}

.track {
  position: relative;
  height: 12px;
  border-radius: 3px;
  background: #E3E6F4;
}

.timeline--compact .track {
  height: 9px;
}

.track__segment {
  position: absolute;
  z-index: 1;
  top: 0;
  bottom: 0;
  background: var(--ink);
  border-radius: 0;
  cursor: pointer;
}

.track__mark {
  position: absolute;
  z-index: 2;
  top: 50%;
  width: 1.5px;
  height: 10px;
  background: #BFC5DD;
  transform: translate(-50%, -50%);
  pointer-events: none;
  border-radius: 1px;
}

.track__mark--long {
  height: 18px;
}

.timeline--compact .track__mark--long {
  height: 14px;
}

.timeline--compact .track__mark {
  height: 7px;
}

.track__mark--on-dark {
  background: #fff;
}

.track__mark--first {
  transform: translate(0, -50%);
}

.track__mark--last {
  transform: translate(-100%, -50%);
}

.track__sel {
  position: absolute;
  z-index: 4;
  top: -6px;
  bottom: -6px;
  border: 1.5px solid var(--accent);
  border-radius: 7px;
  background: rgba(255, 91, 44, 0.1);
  pointer-events: none;
}

.tl-tip {
  position: absolute;
  top: -8px;
  transform: translate(-50%, -100%);
  background: var(--ink);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  padding: 6px 10px;
  border-radius: 8px;
  white-space: nowrap;
  z-index: 20;
  box-shadow: 0 6px 16px rgba(11, 14, 36, 0.28);
  pointer-events: none;
  font-family: var(--num);
}

.scale {
  position: relative;
  height: 14px;
  margin-top: 5px;
}

.scale__item {
  position: absolute;
  top: 0;
  transform: translateX(-50%) scaleX(0.78);
  transform-origin: center bottom;
}

.scale__item--first {
  transform: translateX(0) scaleX(0.78);
  transform-origin: left bottom;
}

.scale__item--last {
  transform: translateX(-100%) scaleX(0.78);
  transform-origin: right bottom;
}

.scale__item--midnight {
  transform: translateX(-50%) scaleX(0.58);
}

.scale__text {
  display: block;
  font-family: var(--num);
  font-size: 10px;
  font-style: normal;
  line-height: 14px;
  color: var(--t3);
  white-space: nowrap;
  font-weight: 500;
  letter-spacing: -0.2px;
}

.timeline--compact .scale__item {
  transform: translateX(-50%) scaleX(0.64);
}

.timeline--compact .scale__item--first {
  transform: translateX(0) scaleX(0.64);
  transform-origin: left bottom;
}

.timeline--compact .scale__item--last {
  transform: translateX(-100%) scaleX(0.64);
  transform-origin: right bottom;
}

.timeline--compact .scale__item--midnight {
  transform: translateX(-50%) scaleX(0.5);
}

.timeline--compact .scale__text {
  font-size: 10px;
}

.scale__item--midnight .scale__text {
  letter-spacing: 0;
}

.legend {
  display: flex;
  gap: 16px;
  margin-top: 6px;
  font-size: 12px;
  color: var(--t3);
}

.legend__item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  white-space: nowrap;
}

.legend__swatch {
  width: 12px;
  height: 4px;
  border-radius: 2px;
  display: inline-block;
}

.legend__swatch--booked {
  background: var(--ink);
}

.legend__swatch--free {
  background: #E3E6F4;
}
</style>
