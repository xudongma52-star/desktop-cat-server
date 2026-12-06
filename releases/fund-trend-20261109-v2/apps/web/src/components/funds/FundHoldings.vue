<script setup lang="ts">
import { computed } from 'vue'
import type { FundReportData } from '../../api/funds'
const props = defineProps<{ report: FundReportData; fundCode: string }>()
const emit = defineEmits<{ company: [code: string] }>()
const parents = computed(() => new Set(props.report.holdings.filter(h => h.relation === 'INDIRECT').map(h => h.viaFundCode)))
const targetFunds = computed(() => props.report.holdings.filter(h => parents.value.has(h.securityCode)))
const positionGroups = computed(() => {
  const groups = new Map<string, { title: string; holdings: FundReportData['holdings']; maxWeight: number }>()
  for (const holding of props.report.holdings.filter(h => !parents.value.has(h.securityCode))) {
    const key = `${holding.weightScope}:${holding.viaFundCode ?? ''}`
    if (!groups.has(key)) groups.set(key, { title: holding.weightScope === 'TARGET_FUND' ? `目标基金 ${holding.viaFundCode} 内占比` : holding.weightScope === 'INDEX' ? '指数成分占比' : '占关注基金净资产比例', holdings: [], maxWeight: 1 })
    const group = groups.get(key)!
    group.holdings.push(holding); group.maxWeight = Math.max(group.maxWeight, holding.weight ?? 0)
  }
  return [...groups.values()]
})
</script>
<template><section class="holdings-panel"><div class="holdings-meta"><span>持仓截至 {{ report.holdingsAsOf }}</span><span>披露于 {{ report.holdingsPublishedOn }}</span></div><p class="coverage">{{ report.coverage }}</p><div v-for="target in targetFunds" :key="target.securityCode" class="target-fund"><span>投资路径</span><strong>{{ fundCode }} → {{ target.securityCode }}</strong><p>{{ target.name }} · 占联接基金净资产 {{ target.weight?.toFixed(2) }}%</p><small>下方间接持仓比例属于目标基金。</small></div><template v-for="group in positionGroups" :key="group.title"><div class="holding-scale"><span>{{ group.title }}</span><span>占比</span></div><button v-for="holding in group.holdings" :key="holding.securityCode" class="holding-row" @click="emit('company', holding.securityCode)"><div class="holding-name"><strong>{{ holding.name }}</strong><small>{{ holding.market }} · {{ holding.securityCode }} {{ holding.relation === 'INDIRECT' ? '· 间接' : holding.relation === 'INDEX' ? '· 指数关联' : '' }}</small></div><div class="holding-bar"><i :style="{ width: `${(holding.weight ?? 0) / group.maxWeight * 100}%` }"></i></div><span class="holding-value">{{ holding.weight === undefined ? '未披露' : `${holding.weight.toFixed(2)}%` }}</span></button></template><p class="coverage">点击公司查看关联信息；条形按各组最大披露占比缩放。持仓来自定期披露，并非实时组合。</p></section></template>
<style scoped src="../../styles/fund-research.css"></style>
