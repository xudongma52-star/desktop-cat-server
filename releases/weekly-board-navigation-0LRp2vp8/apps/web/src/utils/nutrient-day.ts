type FoodRow={source?:string;grams:number}
type Table=Record<string,Partial<Record<string,number>>>
type Guide={key:string;name:string;unit:string;group:string;male:number;female:number;limit?:number}
const groups=['主要营养','矿物质','维生素']
function guide(key:string,name:string,unit:string,group:number,male:number,female=male,limit?:number):Guide{
 return {key,name,unit,group:groups[group],male,female,limit}
}
// 中国营养学会 DRIs 2023 表 9、10。碳水、脂肪与饱和脂肪采用供能比。
export const guides=[
 guide('protein','蛋白质','g',0,65,55),guide('carbs','碳水化合物','g',0,50),
 guide('fat','脂肪','g',0,20),guide('fiber','膳食纤维','g',0,25),guide('sat','饱和脂肪','g',0,10),
 guide('calcium','钙','mg',1,800,800,2000),guide('iron','铁','mg',1,12,18,42),
 guide('zinc','锌','mg',1,12.5,8.5,40),guide('potassium','钾','mg',1,2000),
 guide('sodium','钠','mg',1,2000),guide('magnesium','镁','mg',1,330),
 guide('phosphorus','磷','mg',1,720,720,3500),guide('copper','铜','mg',1,.8,.8,8),
 guide('selenium','硒','μg',1,60,60,400),guide('c','维生素 C','mg',2,100,100,2000),
 guide('a','维生素 A','μg RAE',2,770,660),guide('d','维生素 D','μg',2,10,10,50),
 guide('b1','维生素 B1','mg',2,1.4,1.2),guide('b2','维生素 B2','mg',2,1.4,1.2),
 guide('b6','维生素 B6','mg',2,1.4,1.4,60),guide('b12','维生素 B12','μg',2,2.4),
 guide('folate','叶酸','μg DFE',2,400)
]
const energyShares:Record<string,{low:number;high:number;kcalPerGram:number}>={
 protein:{low:10,high:20,kcalPerGram:4},carbs:{low:50,high:65,kcalPerGram:4},
 fat:{low:20,high:30,kcalPerGram:9},sat:{low:0,high:10,kcalPerGram:9}
}
export function nutrientAmount(row:FoodRow,foods:Table,key:string){
 const id=row.source==='label:rice'?'us:169703':row.source
 const amount=id?foods[id]?.[key]:undefined
 return amount==null?null:amount*row.grams/100
}
export function summarize(rows:FoodRow[],foods:Table,kcal:number,age:number|null,sex:string,energy:number|null,reducing=false){
 const eligible=age!=null&&age>=18&&age<=29&&['male','female'].includes(sex)
 return guides.map(g=>{
  let value=0,missing=0
  for(const row of rows){
   const amount=nutrientAmount(row,foods,g.key)
   if(amount==null){missing++;continue}
   value+=amount
  }
  const n=sex==='male'?g.male:g.female
  let target=n+' '+g.unit, verdict=value<n?'尚未达到':'已达到'
  let share:number|null=null
  let basis=''
  const macro=energyShares[g.key]
  if(macro){
   const {kcalPerGram}=macro
   const low=reducing&&g.key==='protein'?15:macro.low
   const high=reducing&&g.key==='carbs'?60:macro.high
   share=kcal>0?value*kcalPerGram/kcal*100:null
   basis=(low===0?'低于 '+high:low+'–'+high)+'% 供能'
   if(g.key==='protein')basis+='；同龄人群推荐摄入量 '+n+' g/天'
   if(energy!=null&&energy>0){
    const grams=(percent:number)=>energy*percent/(100*kcalPerGram)
    const display=(percent:number)=>Number(grams(percent).toFixed(1))
    target=(low===0?'<'+display(high):display(low)+'–'+display(high))+' g'
    if(low===0)verdict=value>=grams(high)?'达到或超过限值':'限量内'
    else verdict=value<grams(low)?'尚未达到':value>grams(high)?'高于参考范围':'范围内'
   }else{target='—';verdict='缺少能量基准'}
  }
  if(g.key==='fiber')target='25–30 g'
  if(g.key==='sodium'){target='≤2000 mg';verdict=value>2000?'超过建议量':'限量内'}
  if(g.limit&&value>g.limit)verdict='超过可耐受上限'
  if(!eligible){target='—';verdict='仅显示摄入'}
  if(!rows.length)verdict='待记录'
  else if(missing)verdict='数据不全'
  return {...g,value,missing,share,target,basis:eligible?basis:'',verdict,known:rows.length-missing}
 })
}

