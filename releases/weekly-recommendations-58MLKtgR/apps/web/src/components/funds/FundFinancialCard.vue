<script setup lang="ts">
import type { FundEvent, FundMetric } from '../../api/funds'
defineProps<{ event: FundEvent }>()
const format = (value: number) => new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 }).format(value)
function width(metric: FundMetric, value: number): string {
  const max = Math.max(Math.abs(metric.value), Math.abs(metric.previousValue ?? 0), 1)
  return `${Math.max(1, Math.abs(value) / max * 100)}%`
}
function change(metric: FundMetric): string | null {
  if (metric.previousValue === undefined || metric.previousValue <= 0) return null
  const percentage = (metric.value - metric.previousValue) / metric.previousValue * 100
  return `${percentage >= 0 ? '+' : ''}${percentage.toFixed(1)}%`
}
</script>

<template>
  <article class="financial-card">
    <div class="financial-top"><span>财报速读</span><time>{{ event.publishedOn }}</time></div>
    <h3>{{ event.title }}</h3>
    <div class="financial-metrics">
      <div v-for="(metric, index) in event.metrics" :key="index" class="metric">
        <div class="metric-top"><span>{{ metric.label }}</span><small v-if="change(metric)">同比 {{ change(metric) }}</small></div>
        <strong>{{ format(metric.value) }}<small>{{ metric.unit }}</small></strong>
        <div class="comparison" :aria-label="`${metric.label}：本期${metric.value}${metric.unit}${metric.previousValue !== undefined ? `，上年同期${metric.previousValue}${metric.unit}` : ''}`">
          <div v-if="metric.previousValue !== undefined" class="bar previous" :style="{ width: width(metric, metric.previousValue) }"></div>
          <div class="bar current" :style="{ width: width(metric, metric.value) }"></div>
        </div>
        <div v-if="metric.previousValue !== undefined" class="comparison-label">上年同期 {{ format(metric.previousValue) }} · 本期 {{ format(metric.value) }}</div>
        <p>{{ metric.period }} · {{ metric.basis }}</p>
      </div>
    </div>
    <p class="financial-fact">{{ event.facts }}</p>
  </article>
</template>

<style scoped>
.financial-card{padding:24px;border:1px solid #d7dbd0;border-radius:18px;background:#fafaf5}.financial-top{display:flex;justify-content:space-between;gap:12px;font-size:11px;color:#68765c}.financial-top>span{font-weight:650;letter-spacing:.13em}h3{font-size:17px;line-height:1.6;margin:12px 0 23px;color:#303b30}.financial-metrics{display:grid;grid-template-columns:repeat(auto-fit,minmax(165px,1fr));gap:25px}.metric-top{display:flex;align-items:center;justify-content:space-between;gap:8px;font-size:12px}.metric-top small{color:#657b50;font-size:11px}.metric strong{display:block;font-size:27px;font-weight:500;font-variant-numeric:tabular-nums;margin:10px 0 15px;color:#334b39}.metric strong small{font-size:10px;display:block;color:#7b8073;font-weight:400;margin-top:3px}.comparison{display:flex;flex-direction:column;gap:5px}.bar{height:7px;border-radius:3px;min-width:2px}.previous{background:#d6dccc}.current{background:#718666}.comparison-label{font-size:10px;color:#727b69;margin-top:9px}.metric p{font-size:10px;line-height:1.8;color:#83877c;margin:8px 0 0}.financial-fact{font-size:12px;line-height:1.9;color:#686f61;margin:23px 0 0;padding-top:17px;border-top:1px solid #e5e7dd}@media(max-width:600px){.financial-card{padding:18px}.financial-metrics{grid-template-columns:1fr 1fr;gap:18px}.metric strong{font-size:23px}}
</style>
