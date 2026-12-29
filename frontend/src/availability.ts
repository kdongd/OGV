// Only show counts for open business dates that have configured inventory.
type Hours = { businessDate: string, closed: boolean, closesAt: string }
export type Availability = { date: string, count: number, closesAt: number }

export async function readAvailability(origin: string, dates: string[], signal: AbortSignal): Promise<Availability[]> {
  async function read(path: string) {
    const response = await fetch(origin + '/api/v1/' + path, {
      signal, cache: 'no-store', headers: { Accept: 'application/json' },
    })
    if (!response.ok) throw new Error('Availability unavailable')
    return response.json()
  }
  const schedule: Hours[] = await read('business-days?fromDate=' + dates[0] + '&toDate=' + dates.at(-1))
  const slots = await Promise.allSettled(dates.map(async date => {
    const day = schedule.find(d => d.businessDate === date)
    if (!day || day.closed !== false || !(Date.parse(day.closesAt) > Date.now())) return
    // Party size 1 includes every active table, independent of group size.
    const tables = await read('tables/availability?businessDate=' + date + '&partySize=1')
    if (!Array.isArray(tables) || !tables.length || !tables.every(row => typeof row?.available === 'boolean')) return
    return { date, count: tables.filter(row => row.available).length, closesAt: Date.parse(day.closesAt) }
  }))
  return slots.flatMap(slot => slot.status === 'fulfilled' && slot.value ? [slot.value] : [])
}
