import { useLayoutEffect, useRef, useState } from 'react'
import { ArrowRight, ChevronRight } from 'lucide-react'
import { Link, useLocation } from 'react-router'
import { animate, motion, useMotionValue, useReducedMotion, useTransform, type MotionValue } from 'motion/react'
import { ContentImage } from './ContentImage'
import { dateOf, days, events, type Night, type Text } from './events'
import './events.css'

const internal = { fromApp: true }
export const tableEvent = {
  path: '/events/table-service', title: 'Table Service', image: 'ogv-table-service.jpg',
  booking: '/book',
}
export const visitEvent = {
  path: '/events/on-the-house', title: 'On the House', image: 'ogv-on-the-house.jpg',
  booking: '/book?type=visit',
}
const offers = [tableEvent, visitEvent]
type Offer = typeof tableEvent

function offerText(offer: Offer, t: Text) {
  return offer === tableEvent ? {
    label: t('테이블 예약', 'Table booking'),
    condition: t('온라인 한정', 'Online only'),
    benefit: t('서비스 샴페인 1병', 'Complimentary champagne'),
    description: t('예약하신 테이블로 가져다드려요.', 'One complimentary bottle at your table.'),
    book: t('테이블 예약하기', 'Reserve a table'),
  } : {
    label: t('일반 방문 예약', 'Lounge visit'),
    condition: t('일~목', 'Sun–Thu'),
    benefit: t('프리드링크 1잔', 'One free drink'),
    description: t('예약 내역을 보여주고 칵테일이나 샷 중 한 잔을 고르세요.', 'Show your booking and choose a cocktail or a shot.'),
    book: t('일반 방문 예약하기', 'Reserve a visit'),
  }
}

// A second copy keeps the other cover on both sides when there are just two offers.
const sleeves = [...offers, ...offers]
function Album({index, position}: {index:number, position:MotionValue<number>}) {
  const offset = useTransform(position, value => {
    const delta = index - value
    return delta - Math.round(delta / sleeves.length) * sleeves.length
  })
  const distance = useTransform(offset, Math.abs)
  const x = useTransform(offset, amount => amount * 95 + '%')
  const scale = useTransform(distance, [0,1], [1,.81])
  const opacity = useTransform(distance, [0,1,1.65], [1,.44,0])
  return <motion.div className="offer-album" style={{x,scale,opacity}} aria-hidden="true">
    <ContentImage src={'/art/'+sleeves[index].image} alt="" draggable={false}/>
  </motion.div>
}

function OfferCarousel({t,positions}: {t:Text, positions:Map<string,number>}) {
  const {key} = useLocation()
  const [active,setActive] = useState(() => positions.get(key) ?? 0)
  const position = useMotionValue(active)
  const origin = useRef(active)
  const swiped = useRef(false)
  const centre = useRef<HTMLAnchorElement>(null)
  const reduced = useReducedMotion()
  const offer = offers[active]
  const text = offerText(offer,t)
  const blend = useTransform(position, value => Math.abs(value - 2 * Math.round(value / 2)))
  const fade = useTransform(blend, value => 1 - value)

  useLayoutEffect(()=>{
    const index = positions.get(key) ?? 0
    position.jump(index)
    setActive(index)
    return () => position.stop()
  },[key,positions,position])

  function settle(target:number) {
    const index = (target % offers.length + offers.length) % offers.length
    positions.set(key,index)
    setActive(index)
    if (reduced) position.jump(target)
    else animate(position,target,{duration:.4,ease:[.2,.75,.22,1]})
  }
  function shift(step:number) {
    settle(Math.round(position.get()) + step)
  }

  return <section className="offer-carousel" aria-label={t('예약 혜택','Booking offers')}
    aria-roledescription={t('슬라이드','Carousel')}
    onKeyDown={e=>{
      if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return
      e.preventDefault()
      shift(e.key === 'ArrowLeft' ? -1 : 1)
    }}>
    <div className="offer-glow" aria-hidden="true">
      <motion.img src={'/art/'+tableEvent.image} alt="" style={{opacity:fade}}/>
      <motion.img src={'/art/'+visitEvent.image} alt="" style={{opacity:blend}}/>
    </div>
    <motion.div className="offer-rail"
      onPointerDown={()=>{swiped.current=false}}
      onPanStart={()=>{
        position.stop()
        origin.current = Math.round(position.get())
      }}
      onPan={(_, {offset})=>{
        const dx = offset.x / (centre.current?.clientWidth || 1)
        if (Math.abs(offset.x)>5) swiped.current=true
        position.set(origin.current - Math.max(-1,Math.min(1,dx)))
      }}
      onPanEnd={(e,{offset,velocity})=>{
        const dx = offset.x / (centre.current?.clientWidth || 1)
        const commit = Math.abs(dx)>.18 || (Math.abs(dx)>.04 && Math.abs(velocity.x)>400)
        settle(origin.current - (commit && e.type!=='pointercancel' ? Math.sign(dx) : 0))
      }}
      onClickCapture={e=>{
        if (e.detail && (swiped.current || position.isAnimating())) {
          e.preventDefault()
          e.stopPropagation()
        }
      }}>
      {sleeves.map((_,i)=><Album key={i} index={i} position={position}/>)}
      <button aria-label={t('이전 혜택','Previous offer')} onClick={()=>shift(-1)}/>
      <Link ref={centre} className="offer-link" to={offer.path} state={internal}
        aria-label={offer.title+' · '+text.benefit} draggable={false}/>
      <button aria-label={t('다음 혜택','Next offer')} onClick={()=>shift(1)}/>
    </motion.div>
    <Link className="offer-copy" to={offer.path} state={internal} aria-live="polite" aria-atomic="true">
      <strong key={offer.path}>{text.label}</strong>
      <span key={text.benefit}>{text.condition} · {text.benefit}</span>
    </Link>
    <div className="offer-switch">
      {offers.map((item,i)=><button key={item.path} aria-label={item.title}
        aria-pressed={active===i} onClick={()=>{if(i!==active) shift(i-active)}}/>)}
    </div>
  </section>
}

const eventDays = [...new Set(events.map(night=>night.day))].sort((a,b)=>a-b)
const filters = [null,...eventDays]
const schedules = filters.map(day=>day===null ? events : events.filter(night=>night.day===day))
const boundDate = (value:number)=>Math.max(0,Math.min(filters.length-1,value))

export function EventList({t,positions}: {t: Text, positions: Map<string, number>}) {
  const {key} = useLocation()
  const scheduleKey = 'schedule:' + key
  const [active,setActive] = useState(()=>positions.get(scheduleKey) ?? 0)
  const reduced = useReducedMotion()
  const preview = useRef<HTMLDivElement>(null)
  const dragged = useRef(false)
  const from = useRef(0)
  const cursor = useMotionValue(active)
  const x = useTransform(cursor,index=>index*100+'%')
  const pageX = useTransform(cursor,index=>-index*100+'%')

  function select(index:number) {
    // Keep the date strip under the finger when filtering a scrolled list down to one row.
    if (preview.current && index!==active) {
      const remaining = document.documentElement.scrollHeight - window.scrollY - window.innerHeight
      preview.current.style.minHeight = index===0 ? '' : Math.max(0,preview.current.offsetHeight-remaining)+'px'
    }
    positions.set(scheduleKey,index)
    setActive(index)
    if (reduced) cursor.jump(index)
    else animate(cursor,index,{duration:.3,ease:[.22,.8,.3,1]})
  }

  return <div className="event-list">
    <OfferCarousel t={t} positions={positions}/>
    <section aria-labelledby="event-schedule">
      <div className="schedule-title">
        <h2 id="event-schedule" lang="en">Up Next</h2>
      </div>
      <motion.div className="night-slider"
        onPointerDown={()=>{dragged.current=false}}
        onPanStart={()=>{
          from.current=active
          cursor.stop()
        }}
        onPan={(_, {offset})=>{
          if (Math.abs(offset.x)<5 && !dragged.current) return
          dragged.current=true
          const delta=offset.x/(preview.current?.clientWidth || 1)
          cursor.set(boundDate(from.current-Math.max(-1,Math.min(1,delta))))
        }}
        onPanEnd={(event,{offset,velocity})=>{
          const distance=Math.abs(offset.x)
          const advance=distance>(preview.current?.clientWidth || 1)*.16 ||
            (distance>12 && Math.abs(velocity.x)>350)
          const step=dragged.current && advance && event.type!=='pointercancel' ? Math.sign(offset.x) : 0
          select(boundDate(from.current-step))
        }}
        onClickCapture={e=>{
          if (e.detail && dragged.current) {
            e.preventDefault()
            e.stopPropagation()
          }
        }}>
        <div className="night-dates" role="group" aria-label={t('이벤트 날짜','Event dates')}>
          {filters.map((index,i)=>{
            const day = index===null ? null : days[index]
            return <button key={index ?? 'all'} aria-pressed={active===i} aria-controls="night-preview"
              aria-label={day ? day.label+' '+day.weekday : t('전체 이벤트','All events')}
              onClick={()=>select(i)}>
              {day ? <time dateTime={day.date}>{day.label}</time> : 'All'}
            </button>
          })}
          <motion.span className="night-cursor" aria-hidden="true" style={{x,width:100/filters.length+'%'}}/>
        </div>
        <div ref={preview} id="night-preview" aria-live="polite">
          <motion.div className="night-pages" style={{x:pageX}}>
            {schedules.map((items,i)=><div key={filters[i] ?? 'all'} className="night-page" inert={active!==i}>
              {items.map(night=><Link key={night.id} className="night-track" lang="en"
                to={'/events/'+night.id} state={internal} draggable={false}>
                <span className={'art '+night.id} aria-hidden="true"/>
                <span className="night-name"><strong>{night.title}</strong><small>{night.genre}</small></span>
                {filters[i]===null && <time dateTime={days[night.day].date}>{dateOf(night)}</time>}
                <ChevronRight size={16} strokeWidth={1.6} aria-hidden="true"/>
              </Link>)}
            </div>)}
          </motion.div>
        </div>
      </motion.div>
    </section>
  </div>
}

export function OfferDetail({offer,t}: {offer: Offer, t: Text}) {
  const text = offerText(offer,t)
  const other = offer === tableEvent ? visitEvent : tableEvent
  return <article className="event-detail">
    <ContentImage className="event-print" src={'/art/'+offer.image} alt={offer.title} fetchPriority="high"/>
    <div className="event-info">
      <span>{text.label} · {text.condition}</span>
      <h2>{text.benefit}</h2>
      <p>{text.description}</p>
      <small>{t('샴페인과 프리드링크는 중복 적용 불가', 'Choose one offer per visit.')}</small>
      <Link className="event-book" to={offer.booking} state={internal}>{text.book}<ArrowRight size={18}/></Link>
      <small className="event-preview">{t('실제 제공 조건은 달라질 수 있어요.', 'Offer terms may change.')}</small>
      <Link className="other-offer" to={other.path} state={internal}>
        <ContentImage src={'/art/'+other.image} alt=""/>
        <span><small>{offerText(other,t).label}</small><strong>{offerText(other,t).benefit}</strong></span>
        <ChevronRight size={18}/>
      </Link>
    </div>
  </article>
}

export function NightDetail({night,t}: {night: Night,t: Text}) {
  return <article className="event-detail">
    <div className={'art event-print '+night.id} aria-hidden="true"/>
    <div className="event-info">
      <span>{dateOf(night)} · 22:00</span>
      <h2>{night.title}</h2>
      <p>{night.genre}</p>
      <Link className="event-book" to={'/book?date='+days[night.day].label} state={internal}>
        {t('이 날짜로 테이블 예약하기','Reserve a table for this date')}<ArrowRight size={18}/>
      </Link>
      <small className="event-preview">{t('미리보기용으로 만든 행사 일정이에요.', 'This event is an example for the preview.')}</small>
    </div>
  </article>
}
