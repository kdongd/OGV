import { preview, type MenuOrder } from '../reservationData'

export type TableSelection = {
  date:string
  name:string
  premium:boolean
  party:number
  minimum:number
}

export type PreviewBooking = TableSelection & { kind?:'table', id:string, order:MenuOrder }
export type PreviewVisit = {kind:'visit', id:string, date:string, time:string, party:number}
type ReservationPreview = PreviewBooking | PreviewVisit

// Local UI rehearsal only. Never treat a browser record as payment proof.
const key = 'ogv.preview.bookings.v1'
function restore():ReservationPreview[] {
  if (!preview) return []
  try {
    const data = JSON.parse(sessionStorage.getItem(key) ?? '[]')
    return Array.isArray(data) ? data : []
  } catch { return [] }
}

let bookings = restore()
export function previewBookings() { return bookings }

export function savePreview(booking:ReservationPreview) {
  if (!preview) return
  bookings = [booking,...bookings.filter(item=>item.id!==booking.id)]
  try { sessionStorage.setItem(key, JSON.stringify(bookings)) }
  catch { /* Keep the in-memory preview when browser storage is disabled. */ }
}
