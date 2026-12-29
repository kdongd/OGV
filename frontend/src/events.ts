export type Text = (ko: string, en: string) => string

// Use Seoul dates, including for visitors in other time zones.
const seoul = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Seoul' })
const today = Date.parse(seoul.format(new Date()) + 'T00:00:00Z')
const weekdays = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT']
export const isWeekend = (weekday:number) => weekday === 5 || weekday === 6

// Keep the last day inclusive, even when the target month is shorter.
const bookingMonths = 2
const start = new Date(today)
const lastDay = new Date(Date.UTC(start.getUTCFullYear(), start.getUTCMonth()+bookingMonths+1, 0))
const until = lastDay.setUTCDate(Math.min(start.getUTCDate(), lastDay.getUTCDate()))
export const days = Array.from({ length: (until-today)/86_400_000+1 }, (_, i) => {
  const date = new Date(today + i * 86_400_000)
  const day = date.getUTCDay()
  const label = date.toISOString().slice(5, 10).replace('-', '.')
  return { date: date.toISOString().slice(0, 10), label, weekday: weekdays[day], weekend: isWeekend(day) }
})
export const events = [
  { id: 'velvet', title: 'Velvet Hour', day: 1, genre: 'R&B · Soul' },
  { id: 'blue', title: 'Blue Note', day: 2, genre: 'Deep House' },
  { id: 'cherry', title: 'Cherry Cut', day: 4, genre: 'Hip-Hop · R&B' },
  { id: 'chrome', title: 'Silver Bloom', day: 6, genre: 'UK Garage' },
  { id: 'gold', title: 'Afterglow', day: 7, genre: 'Disco · Funk' },
]
export type Night = typeof events[number]
// OGV official gallery, https://orgasmvalley.com/view
const entrance = { id: 'ogv-entrance', title: 'Entrance', image: 'ogv-entrance.jpg', position: '50% 21%' }
const party = { id: 'ogv-party', title: 'In Motion', image: 'ogv-party.jpg', position: '50% 40%' }
const floor = { id: 'ogv-floor', title: 'Dance Floor', image: 'ogv-floor.jpg', position: '50% 50%' }
const cocktail = { id: 'ogv-cocktail', title: 'Cocktails', image: 'ogv-cocktail.jpg', position: '50% 48%' }
const music = { id: 'ogv-music', title: 'Music', image: 'ogv-music.jpg', position: '50% 30%' }

export const sectionPhotos = {
  Tables: [floor, cocktail, party, entrance],
  Events: [party, floor, entrance, music, cocktail],
  Menu: [cocktail],
  Music: [music, floor, party],
  Lounge: [entrance, floor, music, party, cocktail],
}

export const rooms = [entrance, floor, music, cocktail, party]

export function dateOf(night: Night) {
  const { label, weekday } = days[night.day]
  return label + ' ' + weekday
}
