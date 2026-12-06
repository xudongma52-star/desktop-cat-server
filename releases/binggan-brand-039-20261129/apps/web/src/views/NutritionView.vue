<script setup lang="ts">
import { useAuthStore } from '../stores/auth'
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { apiRequest, describeApiError } from '../api/http'

import {eggWeight,usesMillilitres} from '../utils/food-portion'
import {liquidFactor,volume} from '../utils/liquid-volume'
import BodyMassSummary from '../components/BodyMassSummary.vue'
import FoodReference from '../components/FoodReference.vue'
import DailyNutrients from '../components/DailyNutrients.vue'
import FoodPicker from '../components/FoodPicker.vue'
import type { Food } from '../utils/food-search'
type Row={name:string; meal:string; grams:number; density:number; source?:string; reference?:number}
const auth=useAuthStore()
const picker=ref<InstanceType<typeof FoodPicker>>()
let editing:Row|null=null
function pick(row:Row|null){editing=row;void picker.value?.open()}
function selectFood(f:Food){
 const item={name:f.name,density:f.kcal,source:f.id,reference:f.kcal}
 const unit=eggWeight(f.id)
 const initialGrams=usesMillilitres(f.id)?500:(unit??100)
 if(editing){
  if(unit&&editing.source!==f.id){
   const previous=eggWeight(editing.source)
   editing.grams=previous?Number((editing.grams/previous*unit).toFixed(6)):unit
  }
  if(usesMillilitres(f.id)&&editing.source!==f.id)editing.grams=initialGrams
  Object.assign(editing,item)
 }else rows.value.push({...item,grams:initialGrams,meal:meal.value})
 editing=null
}
function custom(name:string){const item={name,density:0,source:'',reference:undefined};if(editing)Object.assign(editing,item);else rows.value.push({...item,grams:100,meal:meal.value});editing=null}
function sourceUrl(id:string){return id.startsWith('us:')?'https://fdc.nal.usda.gov/food-details/'+id.slice(3)+'/nutrients':'https://data.gov.tw/dataset/8543'}

type Profile={deficit?:number;height:number|null;weight:number|null;age:number|null;gender:string;activity:string}
type Day={weekBefore:{start:string;gap:number;days:number};version:number;profile:Profile;profileVersion:number;body:Profile;rows:Row[];previous:Row[];burn:number|null;basal:number|null}
const empty=():Profile=>({height:null,weight:null,age:null,gender:'',activity:''})
const today=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'Asia/Shanghai'}).format(new Date())
const meals=['早餐','午餐','晚餐','加餐']
const date=ref(today()),meal=ref('午餐'),rows=ref<Row[]>([]),prior=ref<Row[]>([])
const profile=ref(empty()),data=ref<Day>()
const busy=ref(false),problem=ref(''),msg=ref(''),form=ref<HTMLFormElement>()
const activeRows=computed(()=>rows.value.filter(r=>r.meal===meal.value))
const original=()=>data.value?.rows.filter(r=>r.meal===meal.value)||[]
const same=(a:unknown,b:unknown)=>JSON.stringify(a)===JSON.stringify(b)
const mealDirty=computed(()=>!same(activeRows.value,original()))
const profileDirty=computed(()=>!!data.value&&!same(profile.value,data.value.profile))
const dirty=computed(()=>mealDirty.value||profileDirty.value)
const kcal=(items:Row[])=>Math.round(items.reduce((s,r)=>s+r.grams*r.density/100,0))
const intake=computed(()=>kcal(rows.value))
const bmiBody=computed(()=>date.value===today()?profile.value:data.value?.body)
const deficit=computed(()=>data.value?.body.deficit??0)
const planned=computed(()=>{
 const burn=data.value?.burn
 return burn&&burn>deficit.value?burn-deficit.value:null
})
const gap=computed(()=>data.value?.burn!=null&&rows.value.length?data.value.burn-intake.value:null)
const libraryDialog=ref<HTMLDialogElement>()
const libraryOpened=ref(false)
function openLibrary(){libraryOpened.value=true;libraryDialog.value?.showModal()}
const week=computed(()=>{
 const before=data.value?.weekBefore
 if(!before)return null
 const total=before.gap+(gap.value??0)
 return {total,grams:Math.round(Math.abs(total)/7.7),days:before.days+Number(gap.value!=null),start:before.start}
})
function leave(){return !busy.value&&(!dirty.value||window.confirm('放弃尚未保存的修改？'))}
onBeforeRouteLeave(leave)
function guard(e:BeforeUnloadEvent){if(dirty.value){e.preventDefault();e.returnValue=''}}
onMounted(()=>{window.addEventListener('beforeunload',guard);void load(date.value)})
onBeforeUnmount(()=>window.removeEventListener('beforeunload',guard))
function apply(day:Day,part:'all'|'meal'|'profile'){
 const keepMeal=part!=='all'&&part!=='meal'&&mealDirty.value
 const keepProfile=part!=='all'&&part!=='profile'&&profileDirty.value
 const draft=activeRows.value
 const before=original()
 const oldProfile=data.value
 rows.value=day.rows.filter(r=>!keepMeal||r.meal!==meal.value).map(r=>({...r}))
 if(keepMeal){rows.value.push(...draft);day.rows=[...day.rows.filter(r=>r.meal!==meal.value),...before]}
 if(keepProfile&&oldProfile){day.profileVersion=oldProfile.profileVersion;day.profile=oldProfile.profile}
 else profile.value={...day.profile}
 prior.value=day.previous;data.value=day
}
async function run(work:()=>Promise<void>){
 if(busy.value)return false
 busy.value=true;problem.value='';msg.value=''
 try{await work();return true}catch(e){problem.value=describeApiError(e,'操作失败');return false}finally{busy.value=false}
}
const endpoint=()=>'/api/nutrition/'+date.value
async function load(d:string){await run(async()=>{const day=await apiRequest<Day>('/api/nutrition/'+d);apply(day,'all');date.value=d})}
async function chooseDate(e:Event){const el=e.target as HTMLInputElement;const d=el.value;el.value=date.value;if(d&&d<=today()&&leave())await load(d)}
async function saveMeal(){
 if(auth.readOnly || !form.value?.reportValidity())return false
 return run(async()=>{apply(await apiRequest<Day>(endpoint()+'/meal',{method:'PATCH',body:JSON.stringify({meal:meal.value,before:original(),rows:activeRows.value})}),'meal');msg.value=meal.value+'已保存'})
}
async function switchMeal(m:string){if(m!==meal.value&&(!mealDirty.value||await saveMeal()))meal.value=m}
async function saveProfile(){if(auth.readOnly)return;await run(async()=>{
 const item={...profile.value}
 for(const k of ['height','weight','age'] as const)item[k]=Number(item[k])||null
 const result=await apiRequest<Pick<Day,'profile'|'profileVersion'>>('/api/nutrition/profile',{method:'PUT',body:JSON.stringify({profile:item,version:data.value!.profileVersion})})
 Object.assign(data.value!,result);profile.value={...result.profile}
 apply(await apiRequest<Day>(endpoint()),'profile');msg.value='个人资料已保存'
})}
function addMeal(){const saved=prior.value.filter(r=>r.meal===meal.value);if(saved.length){rows.value.push(...saved.map(r=>({...r})));return}const parts:[string,number,number,string][]=[['七色米（干）',60,350,'label:rice'],['鸡胸肉（生，去皮去骨）',150,120,'us:171077'],['西兰花（生）',200,34,'us:170379'],['大豆油',10,884,'us:171411']];rows.value.push(...parts.map(([name,grams,density,source])=>({name,grams,density,source,reference:density,meal:meal.value})))}

</script>
<template><main class="nutrition content-page">
<header class="heading"><div class="heading-left"><button type="button" aria-haspopup="dialog" @click="openLibrary">食材营养库</button><h1>饮食打卡</h1></div>
<div class="heading-right"><section v-if="week" class="week" aria-label="本周累计" :title="week.start+' 至 '+date+'，按已记录饮食估算；约 7700 大卡折合 1 公斤，实际体重还受水分影响。'">
<span>本周累计{{week.total<0?'盈余':'缺口'}} <b>{{week.days?Math.abs(week.total):'—'}}</b> 大卡</span>
<span>折合约{{week.total<0?'增加':'减少'}} <b>{{week.days?week.grams:'—'}}</b> 克</span>
<small>截至 {{date.slice(5)}} · 已计 {{week.days}} 天</small></section><input aria-label="打卡日期" type="date" :value="date" :max="today()" :disabled="busy" @change="chooseDate"></div></header>
<dialog ref="libraryDialog" class="library-dialog" aria-label="食材营养库" @close="libraryOpened=false"><header><h2>食材营养库</h2><button type="button" @click="libraryDialog?.close()">关闭</button></header><FoodReference v-if="libraryOpened"/></dialog>
<p v-if="problem" role="alert">{{problem}} <button @click="leave()&&load(date)">重新加载</button></p>
<p v-if="!data&&busy">正在加载…</p>
<fieldset v-if="data" :disabled="busy">
<section class="summary"><div><span>{{gap!=null&&gap<0?'估算热量盈余':'估算热量缺口'}}</span><strong>{{gap==null?'—':Math.abs(gap)}}</strong> 大卡</div><div><span>当日摄入</span><b>{{intake}}</b> 大卡</div><div><span>全天估算消耗</span><b>{{data.burn??'—'}}</b> 大卡</div></section>
<BodyMassSummary v-if="bmiBody" :height="bmiBody.height" :weight="bmiBody.weight" :age="bmiBody.age"/><div class="budget" v-if="planned!=null"><span>目标缺口 <b>{{deficit}}</b> 大卡</span><span>计划摄入 <b>{{planned}}</b> 大卡</span><span>{{intake>planned?'超出计划':'剩余额度'}} <b>{{Math.abs(planned-intake)}}</b> 大卡</span></div>
<DailyNutrients :rows="rows" :kcal="intake" :age="data.body.age"  :sex="data.body.gender" :energy="planned" :reducing="deficit>0"/><nav aria-label="餐次" class="meals"><button v-for="m in meals" :key="m" :aria-pressed="meal===m" @click="switchMeal(m)">{{m}}<small>{{rows.some(r=>r.meal===m)?kcal(rows.filter(r=>r.meal===m))+' 大卡':'未记录'}}</small></button></nav>
<form ref="form" class="panel" @submit.prevent="saveMeal"><div class="bar"><h2>{{meal}}</h2><div v-if="!auth.readOnly"><button type="button" @click="addMeal">＋ 常吃餐</button> <button type="button" @click="pick(null)">＋ 食材</button></div></div>
<p v-if="!activeRows.length">这餐还没有记录。</p>
<div v-for="r in activeRows" :key="rows.indexOf(r)" class="food"><div class="row">
<span v-if="auth.readOnly" class="name">{{r.name}}</span><button v-else type="button" class="name" @click="pick(r)">{{r.name||'选择食材'}}　⌕</button>
<label v-if="eggWeight(r.source)" class="grams" :title="'每个约 '+eggWeight(r.source)+' 克可食部分'"><input :readonly="auth.readOnly" aria-label="鸡蛋数量（个）" type="number" :value="r.grams?Number((r.grams/eggWeight(r.source)!).toFixed(4)):''" @input="r.grams=Number((($event.target as HTMLInputElement).valueAsNumber*eggWeight(r.source)!).toFixed(6))||0" min="0.0001" :max="20000/eggWeight(r.source)!" required step="any"> 个</label>
<label v-else-if="usesMillilitres(r.source)" class="grams" title="按每毫升约 1 克估算"><input :readonly="auth.readOnly" aria-label="体积（毫升）" type="number" v-model.number="r.grams" min="0.0001" max="20000" required step="any"> 毫升</label>
<label v-else-if="liquidFactor(r.source)" class="grams" :title="'按每升约 '+liquidFactor(r.source)+' 克换算'"><input :readonly="auth.readOnly" aria-label="体积（升）" type="number" :value="r.grams?volume(r.grams,liquidFactor(r.source)!):''" @input="r.grams=Number((($event.target as HTMLInputElement).valueAsNumber*liquidFactor(r.source)!).toFixed(6))||0" min="0.0001" :max="20000/liquidFactor(r.source)!" required step="any"> 升</label>
<label v-else class="grams"><input :readonly="auth.readOnly" aria-label="重量（克）" type="number" v-model.number="r.grams" required min="0.1" max="20000" step="any"> 克</label>
<b>{{Math.round(r.grams*r.density/100)}} 大卡</b><button v-if="!auth.readOnly" type="button" class="remove" :aria-label="'移除'+r.name" @click="rows.splice(rows.indexOf(r),1)">移除</button></div>
<details :open="!r.source||undefined"><summary>热量参考 · {{r.density}} 大卡 / 100 克</summary><div class="fields">
<label v-if="!r.source">食材名称<input :readonly="auth.readOnly" v-model="r.name" maxlength="80" required></label>
<label>大卡 / 100 克<input :readonly="auth.readOnly" type="number" v-model.number="r.density" required min="0" max="1000" step="any"></label>
<span v-if="r.source==='label:rice'">包装估算 · 干重</span><a v-else-if="r.source" :href="sourceUrl(r.source)" target="_blank" rel="noopener">{{r.source.startsWith('us:')?'USDA':'食药署'}} {{r.source.slice(3)}}</a></div></details></div>
<footer v-if="!auth.readOnly"><button class="save" :disabled="!mealDirty">保存{{meal}}</button></footer></form>
<details class="panel"><summary>个人资料</summary><form @submit.prevent="saveProfile"><div class="fields"><label>体重（kg）<input :readonly="auth.readOnly" v-model.number="profile.weight" type="number" min="1" max="650" step="any"></label>
<label>身高（cm）<input :readonly="auth.readOnly" v-model.number="profile.height" type="number" min="1" max="260" step="any"></label>
<label>年龄<input :readonly="auth.readOnly" v-model.number="profile.age" type="number" min="1" max="120"></label>
<label>性别<select :disabled="auth.readOnly" v-model="profile.gender"><option value="">请选择</option><option value="male">男</option><option value="female">女</option></select></label>
<label>每日目标缺口（大卡）<input :readonly="auth.readOnly" v-model.number="profile.deficit" type="number" min="0" max="500" step="1" required></label><label>活动量<select :disabled="auth.readOnly" v-model="profile.activity"><option value="">请选择</option><option v-for="(s,k) in {sedentary:'久坐',light:'轻度活动',moderate:'中度活动',active:'高强度活动',very_active:'极高强度活动'}" :key="k" :value="k">{{s}}</option></select></label>
</div><p v-if="data.basal!=null">当日估算基础代谢　{{data.basal}} 大卡</p><footer v-if="!auth.readOnly"><button class="save" :disabled="!profileDirty">保存个人资料</button></footer></form></details>
<span role="status">{{msg}}</span></fieldset><FoodPicker ref="picker" @choose="selectFood" @custom="custom"/></main></template>
<style scoped>
.nutrition.content-page{max-width:960px;margin:auto;padding-top:clamp(18px,4vw,48px)}.budget{display:flex;flex-wrap:wrap;justify-content:space-between;gap:6px 16px;padding:10px 4px;font-size:.9rem}.heading,.bar,footer,.grams{display:flex;align-items:center;justify-content:space-between;gap:8px}.heading{margin-bottom:18px}.heading h1{font-size:clamp(1.6rem,4vw,2.4rem);margin:0}.heading input{width:auto}fieldset{border:0;margin:0;padding:0;min-width:0}.summary,.meals,.row,.fields{display:grid;gap:12px}.summary{grid-template-columns:1.2fr 1fr 1fr;background:#e7eddf;color:#324936;padding:clamp(12px,2.6vw,24px);border-radius:14px;font-size:.8rem}.summary span,.meals small{display:block}.summary strong,.summary b{font-size:clamp(1.25rem,3.5vw,2rem)}.meals{grid-template-columns:repeat(4,1fr);margin:18px 0 10px}.nutrition button,.nutrition input,.nutrition select{font:inherit;color:inherit;border:1px solid #c9cabc;border-radius:6px;padding:7px 10px;background:#fbfaf3;min-width:0}.nutrition button,summary{cursor:pointer}.meals button{text-align:left}.meals button[aria-pressed=true],.nutrition button.save{background:#42563f;color:white}.meals small{font-size:.76rem;margin-top:3px}.panel{background:#faf9f2;border:1px solid #d6d5c7;border-radius:10px;padding:14px 18px;margin:9px 0}.bar h2{font-size:1.22rem;margin:0}.food{padding:10px 0;border-bottom:1px solid #dedfd3}.row{grid-template-columns:minmax(0,1fr) 100px 80px auto;align-items:center}.row b{text-align:right;white-space:nowrap}.nutrition .name{text-align:left;background:transparent;border:0;padding-left:0}.grams input{width:100%}.food summary{color:#53614e;font-size:.8rem}.nutrition .remove{border:0;background:transparent;color:#805d50}.fields{grid-template-columns:repeat(auto-fit,minmax(min(150px,100%),1fr));align-items:end;margin:12px 0}.fields label{display:grid;gap:4px}.fields input,.fields select{width:100%}footer{justify-content:flex-end;margin-top:12px}.nutrition button:disabled{opacity:.55}summary{font-weight:550}.nutrition [role=alert]{color:#873a30}@media(max-width:580px){.row{grid-template-columns:1fr 74px auto;gap:5px}.name{grid-column:1/-1}.summary,.meals{gap:5px}.panel{padding:12px}.heading input{max-width:145px}.meals button{padding:7px}.summary{padding:10px}.grams{max-width:100px}}
.heading-left,.heading-right,.week{display:grid;gap:6px}.heading-left{justify-items:start}.heading-right{justify-items:end}.week{text-align:right;gap:1px;color:#40513c;font-size:.9rem}.week small{font-size:.74rem}.library-dialog{width:min(720px,94vw);max-height:87dvh;overflow:auto;box-sizing:border-box;color:inherit;background:#faf9f2;border:1px solid #cacabd;border-radius:12px;padding:16px}.library-dialog::backdrop{background:#2228}.library-dialog header{display:flex;align-items:center;justify-content:space-between}.library-dialog h2{margin:0 0 8px}
</style>





