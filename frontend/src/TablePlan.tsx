import { useEffect, useState } from 'react'
import { motion } from 'motion/react'
import type { Text } from './events'
import { seatDescription } from './reservationData'
import { ContentImage } from './ContentImage'
import '@fontsource/bodoni-moda/latin-500.css'
import './table-plan.css'

// OGV-example, first lounge. Positions are percentages of the original plan.
const loungeStops = [
  { id: 'entrance', kr: '입구', en: 'Entrance', x: 50, y: 87.8, krDetail: '입구에서 들어오면 왼쪽에 바, 정면에 DJ 부스가 있습니다.', enDetail: 'The bar is to your left and the DJ booth is ahead as you enter.' },
  { id: 'bar', kr: '바', en: 'Bar', x: 11.4, y: 31.6, krDetail: '오늘의 첫 잔은 이곳에서. 입구 왼편을 따라 이어지는 긴 바에서 메뉴를 골라 보세요.', enDetail: 'Start the evening with a drink at the long bar on your left as you enter.' },
  { id: 'dj', kr: 'DJ 부스', en: 'DJ Booth', x: 51, y: 18, krDetail: '입구 기준 정면에 있습니다. 부스 앞에 원형 스탠딩 테이블 두 개가 있습니다.', enDetail: 'The DJ booth is opposite the entrance, with two round standing tables in front.' },
  { id: 'room', x: 84, y: 35, shape: 'room' },
  { id: '1', x: 12, y: 71.5, shape: 'long' },
  { id: '2', x: 23.5, y: 71 },
  { id: '3', x: 35.2, y: 71 },
  { id: '4', x: 61.2, y: 65 },
  { id: '5', x: 60.9, y: 53.6 },
  { id: '6', x: 60.5, y: 43.9, shape: 'wide' },
  { id: 'S7', x: 41.2, y: 30.2, standing:true },
  { id: 'S8', x: 55.1, y: 30.2, standing:true },
  { id: 'B1', x: 10.5, y: 54.2, bar:true },
  { id: 'B2', x: 22.2, y: 54.2, bar:true },
  // The counter between B2 and B3 is for ordering, not a seat.
  { id: 'B3', x: 22, y: 40.6, bar:true },
  { id: 'B4', x: 22, y: 31.6, bar:true },
  { id: 'B5', x: 22, y: 22.6, bar:true }
]

type Stop = typeof loungeStops[number]

function mapLabel(stop: Stop) {
  if (stop.id==='room') return 'Room'
  return stop.en || (stop.standing || stop.bar ? stop.id : 'T' + stop.id)
}

export const seats = loungeStops.filter(stop => !stop.kr).map(stop => ({id: stop.id, label: mapLabel(stop)}))

function stopName(stop: Stop, t: Text) {
  if (stop.id==='room') return t('룸','Room')
  if (stop.kr) return t(stop.kr, stop.en)
  if (stop.bar) return t('바 '+stop.id.slice(1)+'번','Bar '+stop.id.slice(1))
  return stop.standing ? seatDescription(stop.id) : t(stop.id + '번 테이블', 'Table ' + stop.id)
}

export type TourView = 'room' | 'space' | 'plan'
type PlanProps = {
  t: Text
  seat: string
  showGuide: boolean
  hasSeats: boolean
  roomCapacity?: number
  available: (code:string) => boolean
  choose: (id: string) => void
  view: TourView
  setView: (next: TourView) => void
}

function RoomInterior({ t, roomCapacity }: Pick<PlanProps,'t'|'roomCapacity'>) {
  return <div className="room-interior">
    <ContentImage src="/art/room-champagne.jpg?v=3" fallbackSrc="/art/lounge.webp"
      alt={t('샴페인 버킷과 양주, 생수, 음료가 놓인 프라이빗 룸 연출 이미지','Private room with champagne, spirits, water and soft drinks')}/>
    <div className="room-title">
      <h3 lang="en">Private Room</h3>
      {roomCapacity!=null && <span>{t('최대 ','Up to ')}{roomCapacity}{t('명',' guests')}</span>}
    </div>
    <span aria-hidden="true" className="room-shade"/>
    <span aria-hidden="true" className="room-door"/>
  </div>
}

// OGV-example's first lounge tour. The two illustrations are not live venue photos.
export function TablePlan({ t, seat, showGuide, hasSeats, roomCapacity, available, choose, view, setView }: PlanProps) {
  const [place, setPlace] = useState<string>()
  const openingRoom = place === 'room'
  useEffect(() => {
    if (!openingRoom) return
    const timer = window.setTimeout(() => setView('room'), 220)
    return () => window.clearTimeout(timer)
  }, [openingRoom, setView])

  function inspect(stop: Stop) {
    if (stop.id==='room') return setPlace('room')
    setPlace(stop.kr ? stop.id : undefined)
    if (!stop.kr) choose(stop.id)
  }
  const selected = loungeStops.find(stop => stop.id === place)
  const switchView = (next: TourView) => {
    setView(next)
    setPlace(undefined)
  }
  const views=[
    ['space',t('전체 공간','Overview')],
    ['plan',t('좌석 배치도','Floor plan')],
    ['room',t('룸 내부','Private room')]
  ] as const

  return <section className="table-plan" id="plan">
    <div className="tour-views" role="group" aria-label={t('보기 방식','Tour view')}>
      {views.map(([id,title]) => <button key={id} type="button" aria-pressed={view === id}
        onClick={() => switchView(id)}>{title}</button>)}
    </div>
    {showGuide && <div className="tour-guide">
      <p id="seat-guide" className="seat-guide" aria-hidden={view==='room'}>
        {hasSeats ? <>
          {t('','Select a ')}<strong>{t('빨간색 좌석','red seat')}</strong>
          {t('을 선택해 이용 조건을 확인하세요.',' to see booking details.')}
        </> : t('예약 가능한 좌석이 없어요. 날짜나 인원을 바꿔 주세요.','No seats available. Try another date or party size.')}
      </p>
      <p className="seat-guide" aria-hidden={view!=='room'}>
        {t('DJ 부스 오른쪽에 있는 프라이빗 룸입니다.','The private room is to the right of the DJ booth.')}
      </p>
    </div>}
    <motion.div key={view} className="seating-frame" data-view={view}
      initial={view==='room' ? false : {opacity:.65}} animate={{opacity:1}} transition={{duration:.16}}>
      {view==='room' ? <RoomInterior t={t} roomCapacity={roomCapacity}/> :
        <div className={'seating-map '+view} role="group" aria-describedby={showGuide ? 'seat-guide' : undefined} aria-label={t('좌석 선택','Select a seat')}>
          {view==='space' ? <ContentImage src="/art/lounge-1-seating-v4.webp" fetchPriority="high"
            alt={t('1호점 전체 공간 가상 이미지','OGV lounge rendering')}/> :
            <div className="fixtures" aria-hidden="true">
              <div className="bar-counter"/><div className="dj-desk"/><div className="suite"/>
              <div className="restroom"/><div className="sofa-left"/><div className="sofa-right"/>
            </div>}
          <span className="map-sign wc" style={{left:view==='space' ? '81.6%' : '84%',top:'55.6%'}}>WC</span>
          {loungeStops.map(stop=>{
            const location = {left:stop.x+'%',top:stop.y+'%'}
            const label = mapLabel(stop)
            if (view==='space' && stop.kr) {
              return <span key={stop.id} className={'map-sign '+stop.id} style={location}>{label}</span>
            }
            const kind = stop.kr ? 'landmark '+stop.id : 'seat '+(stop.bar?'bar-seat':stop.shape || '')
            return <button key={stop.id} type="button" className={kind}
              style={location} aria-label={stopName(stop,t)}
              aria-pressed={stop.kr || openingRoom ? place===stop.id : seat===stop.id}
              disabled={!stop.kr && !available(label)}
              onClick={()=>inspect(stop)}>
              <span>{label}</span>
            </button>
          })}
        </div>}
    </motion.div>
    {view==='space' && <small className="render-note">{t('실제 공간을 바탕으로 재현한 이미지입니다.','Rendering based on the venue.')}</small>}
    {view==='room' && <small className="render-note">{t('연출 이미지로 실제 인테리어와 주류 구성은 다를 수 있습니다.','Illustration only. Décor and drinks may vary.')}</small>}
    {view === 'plan' && selected?.kr && <div className="tour-detail" aria-live="polite">
      <h3>{stopName(selected,t)}</h3>
      <p>{t(selected.krDetail,selected.enDetail)}</p>
    </div>}
  </section>
}
