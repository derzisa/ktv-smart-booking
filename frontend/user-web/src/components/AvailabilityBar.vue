<script setup lang="ts">
import { computed } from 'vue'
import dayjs from 'dayjs'
import utc from 'dayjs/plugin/utc'
import timezone from 'dayjs/plugin/timezone'
import type { BlockedIntervalVO } from '@/types/booking'

dayjs.extend(utc)
dayjs.extend(timezone)

/**
 * 时间轴（原型 03 / 04）
 * - 连续轨道：灰底 = 可预定时段，绿色片段 = blockedIntervals（CLOSED/OCCUPIED 同色）
 * - 片段 1:1 对应 blockedIntervals，不取整、不合并
 * - 两种模式都从 displayStart 起每小时一个刻度，含 displayStart+24h 终点共 25 个；午夜标「次日」
 * - 刻度按序号长短交替；绿色段在底层，覆盖到的刻度变白
 */
const props = withDefaults(
  defineProps<{
    displayStart: string
    displayEnd: string
    blocked: BlockedIntervalVO[]
    /** 卡片内迷你版：压缩字号与间距，刻度规则与完整模式一致 */
    compact?: boolean
  }>(),
  { compact: false },
)

const TZ = 'Asia/Shanghai'
const WINDOW_HOURS = 24

const start = computed(() => dayjs(props.displayStart).tz(TZ))
const end = computed(() =>
  props.displayEnd ? dayjs(props.displayEnd).tz(TZ) : start.value.add(WINDOW_HOURS, 'hour'),
)
const totalMs = computed(() => Math.max(end.value.diff(start.value), 1))

function toPercent(value: dayjs.Dayjs): number {
  const ratio = (value.diff(start.value) / totalMs.value) * 100
  return Math.min(Math.max(ratio, 0), 100)
}

interface Block {
  index: number
  from: dayjs.Dayjs
  to: dayjs.Dayjs
}

/** 真实分钟级阻塞区间，绿色段与刻度着色共用同一份数据 */
const blocks = computed<Block[]>(() =>
  props.blocked
    .map((item, index) => ({
      index,
      from: dayjs(item.startTime).tz(TZ),
      to: dayjs(item.endTime).tz(TZ),
    }))
    .filter((item) => item.from.isValid() && item.to.isValid() && item.to.isAfter(item.from))
    .sort((a, b) => a.from.valueOf() - b.from.valueOf()),
)

interface Segment {
  key: string
  left: number
  width: number
  squareLeft: boolean
  squareRight: boolean
}

const segments = computed<Segment[]>(() =>
  blocks.value.map((item, position) => {
    const left = toPercent(item.from)
    const right = toPercent(item.to)
    const prev = blocks.value[position - 1]
    const next = blocks.value[position + 1]
    return {
      key: `seg-${item.index}`,
      left,
      width: Math.max(right - left, 0.4),
      squareLeft: Boolean(prev && !item.from.isAfter(prev.to)),
      squareRight: Boolean(next && !next.from.isAfter(item.to)),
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
}

/** 25 个整点标签：跨日 0 点标「次日」，最后一根（次日同小时）仍显示数字 */
const ticks = computed<Tick[]>(() =>
  Array.from({ length: WINDOW_HOURS + 1 }, (_, index) => {
    const at = start.value.add(index, 'hour')
    const last = index === WINDOW_HOURS
    const nextDayZero = index > 0 && !last && at.hour() === 0
    return {
      key: `tick-${index}`,
      left: toPercent(at),
      midnight: nextDayZero,
      text: last ? String(at.hour()) : nextDayZero ? '次日' : String(at.hour()),
      first: index === 0,
      last,
    }
  }),
)

interface Mark {
  key: string
  left: number
  long: boolean
  first: boolean
  last: boolean
  onGreen: boolean
}

/** 25 根整点刻度：按序号奇长偶短（13 长 12 短），落在绿色区间内则变白 */
const marks = computed<Mark[]>(() =>
  Array.from({ length: WINDOW_HOURS + 1 }, (_, index) => {
    const at = start.value.add(index, 'hour')
    const onGreen = blocks.value.some(
      (item) => !at.isBefore(item.from) && at.isBefore(item.to),
    )
    return {
      key: `mark-${index}`,
      left: toPercent(at),
      long: index % 2 === 0,
      first: index === 0,
      last: index === WINDOW_HOURS,
      onGreen,
    }
  }),
)
</script>

<template>
  <div
    class="timeline"
    :class="{ 'timeline--compact': compact }"
  >
    <div class="track">
      <i
        v-for="mark in marks"
        :key="mark.key"
        class="scale__mark"
        :class="{
          'scale__mark--long': mark.long,
          'scale__mark--short': !mark.long,
          'scale__mark--on-green': mark.onGreen,
          'scale__mark--first': mark.first,
          'scale__mark--last': mark.last,
        }"
        :style="{ left: `${mark.left}%` }"
      />
      <span
        v-for="segment in segments"
        :key="segment.key"
        class="track__segment"
        :class="{
          'track__segment--square-left': segment.squareLeft,
          'track__segment--square-right': segment.squareRight,
        }"
        :style="{ left: `${segment.left}%`, width: `${segment.width}%` }"
      />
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
}

.timeline--compact {
  margin-top: 8px;
}

.track {
  position: relative;
  height: 10px;
  border-radius: 5px;
  background: #edeff2;
  overflow: hidden;
}

.track__segment {
  position: absolute;
  z-index: 1;
  top: 0;
  bottom: 0;
  background: var(--brand-green);
  border-radius: 5px;
}

.track__segment--square-left {
  border-top-left-radius: 0;
  border-bottom-left-radius: 0;
}

.track__segment--square-right {
  border-top-right-radius: 0;
  border-bottom-right-radius: 0;
}

.scale {
  position: relative;
  height: 16px;
  margin-top: 2px;
}

.scale__mark {
  position: absolute;
  z-index: 2;
  top: 3px;
  width: 1px;
  height: 3px;
  background: #c9ced6;
  transform: translateX(-50%);
}

.scale__mark--long {
  top: 2px;
  width: 2px;
  height: 6px;
  background: #b8bfc9;
}

.scale__mark--on-green {
  background: #fff;
}

.scale__mark--first {
  transform: translateX(0);
}

.scale__mark--last {
  transform: translateX(-100%);
}

.scale__item {
  position: absolute;
  top: 4px;
  transform: translateX(-50%);
}

.scale__item--first {
  transform: translateX(0);
}

.scale__item--first .scale__text {
  transform: scaleX(0.7);
  transform-origin: left center;
}

.scale__item--last .scale__text {
  transform: scaleX(0.7);
  transform-origin: right center;
}

.scale__item--last {
  transform: translateX(-100%);
}

.scale__text {
  display: block;
  font-size: 8px;
  font-style: normal;
  line-height: 1.2;
  color: var(--text-sub);
  white-space: nowrap;
  letter-spacing: -0.1px;
  font-variant-numeric: tabular-nums;
}

.timeline--compact .scale__text {
  letter-spacing: -0.3px;
}

/* 「次日」两字比数字宽：横向压缩，保证单行且不压相邻刻度 */
.scale__item--midnight .scale__text {
  color: var(--text-sub);
  transform: translateX(1px) scaleX(0.72);
}

.legend {
  display: flex;
  gap: 12px;
  margin-top: 3px;
  color: var(--text-sub);
  font-size: 11px;
}

.timeline:not(.timeline--compact) .legend {
  gap: 18px;
}

.timeline--compact .legend {
  gap: 12px;
  white-space: nowrap;
}

.legend__item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
}

.legend__swatch {
  width: 12px;
  height: 3px;
  border-radius: 1.5px;
  display: inline-block;
}

.legend__swatch--booked {
  background: var(--brand-green);
}

.legend__swatch--free {
  background: #edeff2;
}
</style>
