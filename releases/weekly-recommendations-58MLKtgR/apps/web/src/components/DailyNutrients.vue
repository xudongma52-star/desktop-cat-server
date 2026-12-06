<script setup lang="ts">
import {computed,ref} from 'vue'
import facts from '../assets/foods/nutrients.json'
import {portionText} from '../utils/food-portion'
import {summarize,guides,nutrientAmount} from '../utils/nutrient-day'
const props=defineProps<{rows:{source?:string;name:string;meal:string;density:number;grams:number}[];kcal:number;age:number|null;sex:string;energy:number|null;reducing:boolean}>()
const group=ref('主要营养')
const selected=ref('protein')
const nutrient=computed(()=>guides.find(g=>g.key===selected.value)!)
const byMeal=computed(()=>['早餐','午餐','晚餐','加餐'].map(meal=>({
 meal,foods:props.rows.filter(r=>r.meal===meal).map(row=>{

  return {name:row.name,portion:portionText(row.grams,row.source),
   kcal:Math.round(row.grams*row.density/100),amount:nutrientAmount(row,facts,selected.value)}
 })
})).filter(section=>section.foods.length))
const items=computed(()=>summarize(props.rows,facts,props.kcal,props.age,props.sex,props.energy,props.reducing).filter(i=>i.group===group.value))
const number=(n:number)=>Number(n.toFixed(2)).toLocaleString('zh-CN')
const eligible=computed(()=>props.age!=null&&props.age>=18&&props.age<=29&&['male','female'].includes(props.sex))
</script>
<template><section class="nutrients"><header><h2>全天营养摄入</h2><a :href="reducing&&group==='主要营养'?'https://www.nhc.gov.cn/sps/c100088/202312/3fbdf286857a4235be5749ca7a7b2ac9/files/1732845040999_78396.pdf':'https://www.cnsoc.org/drpostand/'"  target="_blank" rel="noopener">参考指南 ↗</a></header>
<nav aria-label="营养分类"><button v-for="g in ['主要营养','矿物质','维生素','食物明细']" :key="g" type="button" :aria-pressed="group===g" @click="group=g">{{g}}</button></nav>
<p v-if="eligible&&group==='主要营养'">{{energy ? '按计划摄入 '+energy+' 大卡折算' : '补全个人资料与活动量后可计算每日克数'}}</p>
<template v-if="group==='食物明细'">
<label class="select-nutrient">查看营养素 <select v-model="selected" aria-label="查看食物营养素"><optgroup v-for="section in ['主要营养','矿物质','维生素']" :key="section" :label="section"><option v-for="g in guides.filter(g=>g.group===section)" :key="g.key" :value="g.key">{{g.name}}</option></optgroup></select></label>
<table v-if="byMeal.length" aria-label="食物热量营养明细"><thead><tr><th>食物</th><th>份量</th><th>热量</th><th>{{nutrient.name}}</th></tr></thead>
<tbody v-for="section in byMeal" :key="section.meal"><tr class="meal-head"><th scope="rowgroup" colspan="4">{{section.meal}}</th></tr>
<tr v-for="(food,i) in section.foods" :key="i"><th scope="row">{{food.name}}</th><td>{{food.portion}}</td><td>{{food.kcal}} 大卡</td><td>{{food.amount==null?'暂无数据':number(food.amount)+' '+nutrient.unit}}</td></tr></tbody></table><p v-else>当天还没有饮食记录。</p></template>
<table v-else><thead><tr><th>营养素</th><th>已记录</th><th>个人每日参考</th><th>当前进度</th></tr></thead><tbody><tr v-for="item in items" :key="item.key">
<th>{{item.name}}</th><td>{{item.known?(item.missing?'≥ ':'')+number(item.value)+' '+item.unit:'—'}}<small v-if="item.share!=null&&item.known&&!item.missing">供能 {{number(item.share)}}%</small></td><td :title="item.basis">{{item.target}}</td><td>{{item.verdict}}</td>
</tr></tbody></table><p v-if="!eligible">当前参考表适用于 18–29 岁一般成年人，请核对个人资料中的年龄和性别。</p>
<p v-if="rows.some(r=>r.source==='label:rice')">七色米配比未知，营养素按等重干糙米估算。</p></section></template>
<style scoped>
.nutrients{margin:14px 0;padding:12px clamp(8px,2vw,18px);border:1px solid #d6d5c7;border-radius:10px;background:#faf9f2}.nutrients header{display:flex;align-items:center;justify-content:space-between}.nutrients h2{font-size:1.12rem;margin:0}.nutrients a,.nutrients p,small{font-size:.78rem;color:#52644d}.nutrients nav{display:flex;flex-wrap:wrap;gap:5px;margin:10px 0}.nutrients button[aria-pressed=true]{background:#42563f;color:white}table{width:100%;border-collapse:collapse;font-size:clamp(.77rem,2vw,.92rem)}th,td{text-align:right;padding:6px 2px;border-bottom:1px solid #dfdfd4}th:first-child{text-align:left}thead th{font-weight:500;color:#596154}small{display:block}
.meal-head th{background:#eef0e5;color:#42563f;padding-left:6px}.select-nutrient{display:flex;gap:8px;align-items:center;margin:10px 0}.nutrients td{font-variant-numeric:tabular-nums}
</style>


