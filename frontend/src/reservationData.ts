import { useEffect, useState } from 'react'
import { reservationMenu } from './preview/reservationMenu'
import { days } from './events'

export function seatDescription(name:string) {
  return name==='S7' || name==='S8' ? 'Standing 0'+name.slice(1) : name
}

export type TableOption = {
  code:string, capacity?:number, minimumKrw:number, available:boolean
}

export type MenuOption = {
  menuId:number, name:string, category:string, priceKrw:number, availability:string
  section?:string, detail?:string
  accent?:'popular'|'premium'
  bottleChoice?: {
    tier:'hard'|'premium'
    options:{menuId:number, name:string}[]
  }
}

// One slot per unit. A set's included bottle is never a separately priced item.
export type MenuOrder = Record<number, (number | null)[]>

const origin = import.meta.env.VITE_OGV_API_ORIGIN || ''
// Only an explicit demo build or a standalone dev server may simulate bookings.
export const demoBuild = import.meta.env.MODE === 'demo'
export const preview = demoBuild || (import.meta.env.DEV && !origin)

const sixSeatLimit = 6

export function tableCapacity(table:TableOption) {
  const code = table.code.toUpperCase()
  return code==='T1' || code==='T6'
    ? Math.min(table.capacity ?? sixSeatLimit, sixSeatLimit)
    : table.capacity
}

// Keep the room's existing preview rates separate from the seating policy.
function previewMinimum(code:string, weekend:boolean) {
  if (code==='ROOM') return weekend ? 300_000 : 200_000
  if (!weekend || code.startsWith('B')) return 200_000
  return code==='T1' || code==='T6' ? 500_000 : 300_000
}

// Sample prices and occupancy for the standalone preview.
function sampleData(path: string) {
  if (path.startsWith('menus')) return reservationMenu(path.endsWith('=en'))
  const query = new URLSearchParams(path.split('?')[1])
  const day = days.findIndex(d=>d.date===query.get('businessDate'))
  const capacities = {T1:sixSeatLimit,T2:4,T3:4,T4:4,T5:4,T6:sixSeatLimit,S7:4,S8:4,B1:4,B2:4,B3:4,B4:4,B5:4,ROOM:undefined}
  const weekend = days[day].weekend
  return Object.entries(capacities).map(([code,capacity])=>{
    return {code,capacity,minimumKrw:previewMinimum(code,weekend),
      available:capacity===undefined || capacity>=Number(query.get('partySize'))}
  })
}

export function useOptions<T>(path:string | null) {
  const [result,setResult] = useState<{path:string,rows:T[]|null}>()
  const [attempt,retry] = useState(0)
  useEffect(()=>{
    if (!path || preview) return
    const controller = new AbortController()
    const timer = window.setTimeout(()=>controller.abort(),10000)
    let active = true
    async function load(key:string) {
      try {
        const res = await fetch(origin+'/api/v1/'+key,{signal:controller.signal,cache:'no-store'})
        if (!res.ok) throw new Error()
        const rows = await res.json()
        if (!Array.isArray(rows)) throw new Error()
        if (active) setResult({path:key,rows})
      } catch {
        if (active) setResult({path:key,rows:null})
      } finally { window.clearTimeout(timer) }
    }
    load(path)
    return ()=>{ active=false; controller.abort(); window.clearTimeout(timer) }
  },[path,attempt])
  const rows = !path ? undefined : preview ? sampleData(path) as T[] : result?.path===path ? result.rows : undefined
  return {rows, reload:()=>{setResult(undefined);retry(n=>n+1)}}
}
