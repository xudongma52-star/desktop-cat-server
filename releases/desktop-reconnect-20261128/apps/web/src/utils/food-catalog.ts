import url from '../assets/foods/catalog.json?url'
import {indexFoods,type Food,type FoodRecord} from './food-search'
let loaded:Promise<Food[]>|undefined
export function loadCatalog(){
  return loaded??=(async()=>{
    const response=await fetch(url,{cache:'force-cache'})
    if(!response.ok)throw Error('HTTP '+response.status)
    const rows:FoodRecord[]=await response.json()
    return indexFoods([['label:rice','七色米（干）',350,'七色饭 杂粮饭 包装估算'],...rows])
  })().catch(error=>{loaded=undefined;throw error})
}
const groups:[string,RegExp][]=[
 ['糕点',/蛋挞/],['饮用水',/饮用水/],['饮品',/咖啡/],['油与调味',/油$|豆瓣酱|食盐/],['主食薯类',/米饭|糙米|七色米|芋头|马铃薯|甜玉米|燕麦|鸡蛋面|冬粉|小米|薏仁|面包/],
 ['水产',/鱼|虾|蟹|贝|牡蛎/],['水果',/草莓|奇异果|柳橙|西瓜|黄桃|牛油果|蓝莓|香蕉/],
 ['蔬菜菌菇',/鸡毛菜/],['肉蛋',/烤肠|鸡|牛(?!奶)|猪|鸭|羊|鹌鹑|梅花肉/],['豆奶坚果',/豆腐|豆干|^[绿红黄]豆$|乳|奶|核桃|杏仁/]
]
export function foodSections(foods:Food[]){
 const map=new Map<string,Food[]>([['全部',foods]])
 for(const food of foods){
  const title=groups.find(([,pattern])=>pattern.test(food.name))?.[0]??'蔬菜菌菇'
  if(!map.has(title))map.set(title,[])
  map.get(title)!.push(food)
 }
 return map
}

