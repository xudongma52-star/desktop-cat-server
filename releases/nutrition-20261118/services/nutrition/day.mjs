import { Nutrition } from '/src/lib/nutrition.js'
export function calculate(body, rows) {
  const total = Nutrition.sum(rows.map(row => Nutrition.calculate({
    quantity: row.grams / 100, nutrition: { calories: row.density }
  })))
  const intake = Math.round(total.calories || 0)
  const ready = body.gender && body.age && body.activity && body.height && body.weight
  const basal = body.gender && body.age && body.weight && body.height
    ? Math.round(9.99 * body.weight + 6.25 * body.height - 4.92 * body.age + (body.gender === "male" ? 5 : -161)) : null
  const burn = ready ? Nutrition.calculateTDEE({
    gender: body.gender, age: body.age, activity: body.activity,
    height_cm: body.height, weight_kg: body.weight
  }) : null
  return { intake, basal, burn, gap: rows.length && burn ? burn - intake : null }
}


export function mondayOf(date){
 const day=new Date(date+'T00:00:00Z')
 day.setUTCDate(day.getUTCDate()-(day.getUTCDay()+6)%7)
 return day.toISOString().slice(0,10)
}
export function sumRecordedDays(days){
 let gap=0,count=0
 for(const day of days){
  const daily=calculate(day.body,day.rows).gap
  if(daily==null)continue
  gap+=daily
  count++
 }
 return {gap,days:count}
}
