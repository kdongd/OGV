import { useLayoutEffect, useRef, useState } from 'react'
import { ArrowRight, Check, CalendarDays, X, ChevronDown, ChevronLeft, ChevronRight, Minus, Plus } from 'lucide-react'
import { useLocation, useNavigate, useSearchParams } from 'react-router'
import { VisitConfirmation, VisitPass, visitTime } from './VisitPass'
import { TablePlan, seats, type TourView } from './TablePlan'
import { days, isWeekend, type Text } from './events'
import { Deposit, BookedTable, depositKrw } from './BookingDetails'
import { previewBookings, savePreview } from './preview/bookings'
import { preview, seatDescription, useOptions, tableCapacity, type TableOption } from './reservationData'
import './reservation.css'

export type ReservationProps = {
  t: Text
  currentDay: number
  currentSeat: string
  setDay: (day: number) => void
  setSeat: (id: string) => void
}

function isPremiumSeat(seat:typeof seats[number]) {
  return seat.label==='T1' || seat.label==='T6'
}

function seatName(seat:typeof seats[number]) {
  if (seat.label.startsWith('T')) return 'Table 0'+seat.id
  if (seat.label.startsWith('B')) return 'Bar 0'+seat.id.slice(1)
  return seat.label
}

function dateName(index:number, t:Text) {
  return formatDate(days[index].date,t)
}

function formatDate(date:string, t:Text) {
  return new Intl.DateTimeFormat(t('ko-KR','en-US'), {
    month:'long', day:'numeric', weekday:'short', timeZone:'UTC'
  }).format(new Date(date))
}

function monthStart(date:string, offset=0) {
  const first = new Date(date)
  return new Date(Date.UTC(first.getUTCFullYear(),first.getUTCMonth()+offset,1)).toISOString().slice(0,10)
}

type DateButtonProps = { day:number, t:Text, open:()=>void }

function DateButton({ day, t, open, compact }: DateButtonProps & {compact?:boolean}) {
  return <button type="button" className="booking-date" aria-haspopup="dialog"
    aria-label={t('방문 날짜 변경 ','Change date ')+dateName(day,t)} onClick={open}>
    <CalendarDays size={compact ? 14 : 20} strokeWidth={1.7}/>
    <span>{!compact && <small>{t('방문 날짜','Visit date')}</small>}{dateName(day,t)}</span>
    <ChevronDown size={compact ? 12 : 16}/>
  </button>
}

function TableFilters({ party, changeParty, compact=false, ...date }: DateButtonProps & {party:number, changeParty:(size:number)=>void, compact?:boolean}) {
  const { t } = date
  const size = compact ? 12 : 17
  return <div className={compact ? 'seat-filters' : 'booking-filters'}>
    <DateButton {...date} compact={compact}/>
    <div className="party-size">
      <button type="button" aria-label={t('인원 줄이기','Fewer guests')} disabled={party===1}
        onClick={()=>changeParty(party-1)}><Minus size={size}/></button>
      <strong aria-live="polite">{party}{t('명',party===1?' guest':' guests')}</strong>
      <button type="button" aria-label={t('인원 늘리기','More guests')}
        onClick={()=>changeParty(party+1)}><Plus size={size}/></button>
    </div>
  </div>
}

function Dates({ day, visit, choose, t, close }: {day:number, visit:boolean, choose:(index:number)=>void, t:Text, close:()=>void}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const heading = useRef<HTMLHeadingElement>(null)
  const track = useRef<HTMLDivElement>(null)
  const selectedMonth = monthStart(days[day].date)
  const [month, setMonth] = useState(selectedMonth)
  const [pendingDay, setPendingDay] = useState(day)
  const months = [monthStart(month,-1),month,monthStart(month,1)]

  // Keep the visible month in the middle so native swiping works in either direction.
  function scrollMonth(offset:number) {
    const slider = track.current
    if (!slider) return
    const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    slider.scrollTo({left:(1+offset)*slider.clientWidth,behavior:!offset || reduce ? 'instant' : 'smooth'})
  }
  useLayoutEffect(()=>{
    dialog.current?.showModal()
    heading.current?.focus({preventScroll:true})
  },[])
  useLayoutEffect(()=>{ scrollMonth(0) },[month])
  const title = new Intl.DateTimeFormat(t('ko-KR','en-US'), {
    month:'long', year:'numeric', timeZone:'UTC'
  }).format(new Date(month))
  const weekdays = t('일 월 화 수 목 금 토','Su Mo Tu We Th Fr Sa').split(' ')
  return <dialog className="date-picker" ref={dialog} aria-labelledby="date-picker-title" onClose={close}
      onClick={e=>{if(e.target===e.currentTarget) dialog.current?.close()}}>
      <div>
        <div className="date-top">
          <h2 id="date-picker-title" ref={heading} tabIndex={-1}>{t('방문 날짜 선택','Choose a date')}</h2>
          <button aria-label={t('닫기','Close')} onClick={()=>dialog.current?.close()}><X size={22} strokeWidth={1.65}/></button>
        </div>
        <div className="calendar-month">
          <button aria-label={t('이전 달','Previous month')} onClick={()=>scrollMonth(-1)}><ChevronLeft size={22}/></button>
          <h3 aria-live="polite">{title}</h3>
          <button aria-label={t('다음 달','Next month')} onClick={()=>scrollMonth(1)}><ChevronRight size={22}/></button>
        </div>
        <div className="calendar-track" ref={track} onScroll={e=>{
          const {scrollLeft,clientWidth,scrollWidth} = e.currentTarget
          if (!clientWidth) return
          if (scrollLeft <= 1) setMonth(months[0])
          else if (scrollLeft >= scrollWidth-clientWidth-1) setMonth(months[2])
        }}>
          {months.map(start=>{
            const first = new Date(start)
            const count = new Date(Date.UTC(first.getUTCFullYear(),first.getUTCMonth()+1,0)).getUTCDate()
            return <div key={start} className="date-grid" inert={month!==start}>
              {weekdays.map((name,i)=><span key={name} data-weekend={isWeekend(i)} aria-hidden="true">{name}</span>)}
              {Array.from({length:count},(_,offset)=>{
                const n = offset+1
                const date = start.slice(0,8)+String(n).padStart(2,'0')
                const weekday = (first.getUTCDay()+offset)%7
                const i = days.findIndex(d=>d.date===date)
                const disabled = i<0 || (visit && days[i].weekend)
                return <button key={date} data-sunday={weekday===0} style={offset===0 ? {gridColumnStart:weekday+1} : undefined}
                  disabled={disabled} aria-pressed={pendingDay===i} aria-current={i===0 ? 'date' : undefined}
                  aria-label={i<0 ? date : dateName(i,t)}
                  onClick={()=>setPendingDay(i)}>
                  <span>{n}</span>
                </button>
              })}
            </div>
          })}
        </div>
        {visit && <small>{t('일반 방문은 일요일부터 목요일까지 예약할 수 있습니다.','Visits are available Sunday to Thursday.')}</small>}
        <div className="calendar-actions">
          <span aria-live="polite">{dateName(pendingDay,t)}</span>
          <button type="button" onClick={()=>{
            dialog.current?.close()
            if (pendingDay!==day) choose(pendingDay)
          }}>{visit ? t('선택 완료','Done') : t('예약하기','Reserve')}</button>
        </div>
      </div>
    </dialog>
}

function visitDate(index:number) {
  const next = days.findIndex((d,i)=>i>=index && !d.weekend)
  if (next >= 0) return next
  // If the window ends on a weekend, stay near the selected date.
  let previous = index
  while (previous > 0 && days[previous].weekend) previous--
  return previous
}

const stepDepth = {plan:0, date:0, deposit:1, confirmed:2, menu:3}

export function Reservation({ t, currentDay, setDay, currentSeat, setSeat }: ReservationProps) {
  const [params, setParams] = useSearchParams()
  const { state } = useLocation()
  const navigate = useNavigate()
  const saved = previewBookings().find(row=>row.id===params.get('booking'))
  const guestPass = saved?.kind==='visit' ? saved : undefined
  const booking = saved?.kind==='visit' ? undefined : saved
  const visit = !!guestPass || (!booking && params.get('type')==='visit')
  const requested = days.findIndex(d=>d.label===params.get('date'))
  const date = requested < 0 ? currentDay : requested
  const day = visit ? visitDate(date) : date
  const party = Math.max(1, parseInt(params.get('partySize') || '',10) || (visit ? 2 : 4))
  const arrival = visitTime(days[day].date,params.get('time'))
  const [calendarOpen, setCalendarOpen] = useState(false)
  const {rows:tables,reload} = useOptions<TableOption>(visit || booking ? null :
    'tables/availability?businessDate='+days[day].date+'&partySize='+party)
  const findTable = (code:string) => tables?.find(row=>row.code.toUpperCase()===code.toUpperCase())
  const available = (code:string) => {
    const option = findTable(code)
    if (!option?.available) return false
    const capacity = tableCapacity(option)
    return capacity==null || party<=capacity
  }
  const room = findTable('ROOM')
  const hasSeats = seats.some(s=>available(s.label))
  const requestedSeat = seats.find(s=>s.id===(params.get('table') ?? currentSeat))
  const seat = requestedSeat && available(requestedSeat.label) ? requestedSeat : undefined
  const requestedTable = requestedSeat && findTable(requestedSeat.label)
  const capacity = requestedTable && tableCapacity(requestedTable)
  const overCapacity = capacity!=null && party>capacity
  const table = seat && requestedTable
  const seatAction = tables===undefined ? t('좌석 조회 중','Checking tables')
    : overCapacity ? t('최대 인원을 초과했습니다','Party exceeds table capacity')
    : seat ? t('예약하기','Reserve')
    : hasSeats ? t('좌석을 선택해 주세요','Select a seat')
    : t('예약 가능한 좌석이 없습니다','No seats available')
  const mode = params.get('view')
  const view:TourView = mode==='plan' || mode==='room' ? mode : 'space'
  const [review,setReview] = useState<{date:string,time:string,party:number}|null>(null)
  const time = guestPass?.time ?? arrival.selected
  const payment = !visit && mode==='deposit' && !!table
  const price = (krw:number) => krw.toLocaleString('en-US')+t('원',' KRW')
  const plan = !visit && !payment && !booking
  const step = guestPass ? 'confirmed' : booking ? (mode==='menu' ? 'menu' : 'confirmed') : payment ? 'deposit' : plan ? 'plan' : 'date'
  const page = useRef<HTMLDivElement>(null)
  const reserveButton = useRef<HTMLButtonElement>(null)
  const previousStep = useRef<keyof typeof stepDepth>(step)
  useLayoutEffect(()=>{
    const panel = page.current
    const from = previousStep.current
    previousStep.current = step
    if (!panel) return
    panel.focus({preventScroll:true})
    if (stepDepth[from]===stepDepth[step]) return

    const back = stepDepth[from]>stepDepth[step]
    panel.dataset.direction = back ? 'back' : 'forward'
    // Browsers without snapshot transitions still get a short entrance.
    if (!document.startViewTransition && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      const enter = panel.animate([
        {opacity:0,transform:'translateX('+(back ? -18 : 26)+'px)'},
        {opacity:1,transform:'translateX(0)'}
      ],{duration:270,easing:'cubic-bezier(.2,.8,.2,1)'})
      return ()=>enter.cancel()
    }
  },[step])

  function update(next:Record<string,string>, forward=false) {
    setParams({date:days[day].label,partySize:String(party),...next}, {
      viewTransition:forward, replace:!forward, state:forward ? {fromApp:true} : state, preventScrollReset:!forward
    })
  }
  function pickDate(i:number, asVisit=visit) {
    if (asVisit || visit) setSeat('')
    setDay(i)
    update({date:days[i].label, ...(asVisit ? {type:'visit',time:arrival.selected,partySize:String(visit ? party : 2)} : {view,...(visit ? {partySize:'4'} : {})}),
      ...(!asVisit && !visit && requestedSeat ? {table:requestedSeat.id} : {})})
  }
  const dateButton = { day, t, open:()=>setCalendarOpen(true) }
  const filters = { ...dateButton, party, changeParty:(size:number)=>
    update({partySize:String(size),view,...(requestedSeat ? {table:requestedSeat.id} : {})}) }
  function selectTable(table:string, next:TourView) {
    setSeat(table)
    update({view:next, ...(table ? {table} : {})})
  }
  function chooseTable(id:string) {
    selectTable(id,view)
    if (view==='room' || id==='room') return
    requestAnimationFrame(()=>{
      reserveButton.current?.scrollIntoView({
        block:'nearest', inline:'nearest',
        behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth'
      })
    })
  }
  function openDeposit(table:string) {
    setSeat(table)
    update({table,view:'deposit'},true)
  }
  const included = t('서비스 샴페인','Complimentary champagne')
  const minimumLabel = t('테이블 이용 최소 주문 금액','Table minimum spend')
  const seating = t('방문 시 빈 테이블이 있으면 무료로 이용할 수 있어요.','If a table is available on arrival, you can use it for free.')
  function confirmVisit() {
    if (!preview || !review || days[day].weekend) return
    const id = 'visit-'+Date.now().toString(36)
    savePreview({kind:'visit',id,...review})
    setReview(null)
    setParams({booking:id},{viewTransition:true,state:{fromApp:true}})
  }
  return <div className="reservation" ref={page} tabIndex={-1} data-step={step} data-visit={visit}>
    {booking && <BookedTable key={booking.id+step} booking={booking} t={t} price={price}/>}
    {payment && seat && table && <Deposit t={t} price={price} selection={{
      date:days[day].date, party, minimum:table.minimumKrw, premium:isPremiumSeat(seat),
      name:seat.id==='room' ? 'Private Room' : seatName(seat)
    }}/>}
    {(plan || step==='date') && <>
      {calendarOpen && <Dates day={day} visit={visit} t={t} choose={pickDate} close={()=>setCalendarOpen(false)}/>}
      <div className="reservation-types" role="group" aria-label={t('예약 종류','Reservation type')}>
        <button aria-pressed={!visit} onClick={()=>visit && pickDate(day,false)}>{t('테이블 예약','Table')}</button>
        <button aria-pressed={visit} onClick={()=>!visit && pickDate(visitDate(day),true)}>{t('일반 방문 예약','Visit')}</button>
      </div>
    </>}
    {visit && <section className="visit-booking">
      {guestPass && <div className="booking-status">
        <Check size={20} aria-hidden="true"/><h2>{t('일반 방문 예약 확정','Visit confirmed')}</h2>
        <span>{t('미리보기','Preview')}</span>
      </div>}
      <VisitPass t={t} readOnly={!!guestPass} time={time}
        date={guestPass ? formatDate(guestPass.date,t) : dateName(day,t)}
        arrival={arrival} party={guestPass?.party ?? party} openDates={dateButton.open}
        change={(time,size)=>update({type:'visit',time,partySize:String(size)})}/>
      <small className="visit-seating">{seating}<br/>{t('좌석은 미리 지정할 수 없어요.','Seats cannot be reserved in advance.')}</small>
      {guestPass ? <>
        <small className="booking-demo" role="status">{t('이 예약은 매장에 접수되지 않습니다.','This visit was not sent to the venue.')}</small>
        <button className="reservation-next booking-action" onClick={()=>navigate('/my',{replace:true})}>
          {t('내 예약 보기','My reservations')}<ArrowRight size={17}/>
        </button>
      </> : <>
        <button className="reservation-next booking-action" aria-haspopup="dialog" disabled={!time}
          onClick={()=>setReview({date:arrival.date,time,party})}>
          {t('일반 방문 예약하기','Reserve a visit')}<ArrowRight size={17}/>
        </button>
        {review && <VisitConfirmation {...review} t={t} preview={preview}
          close={()=>setReview(null)} confirm={confirmVisit}/>}
      </>}
    </section>}
    {plan && <>
      {view!=='room' && <TableFilters {...filters}/>}
      {tables===undefined && (!requestedSeat || view==='room') ? <div className="plan-loading skeleton" role="status" aria-label={t('좌석 조회 중','Checking tables')}/> :
        tables===null ? <button className="reservation-next" onClick={reload}>{t('좌석 다시 불러오기','Retry loading tables')}</button> :
      <>
      <TablePlan t={t} seat={seat?.id ?? ''} showGuide={!requestedSeat} available={available} hasSeats={hasSeats} view={view}
        choose={chooseTable} roomCapacity={room?.capacity} setView={next=>selectTable(requestedSeat?.id ?? '',next)}/>
      {view!=='room' ? <>
        <div className="seat-legend">
          <span>{t('예약 가능','Available')}</span><span>{t('선택','Selected')}</span><span>{t('예약 불가','Unavailable')}</span>
        </div>
        <TableFilters {...filters} compact/>
        {tables===undefined ? <div className="seat-choice skeleton" role="status" aria-label={t('좌석 조회 중','Checking tables')}/> :
        requestedTable && requestedSeat && (seat || overCapacity) ? <div className="seat-choice" aria-live="polite"
          data-premium={isPremiumSeat(requestedSeat)}>
          <div><strong>{seatDescription(seatName(requestedSeat))}</strong>
          <small>{capacity!=null && <><span className={overCapacity ? 'capacity-warning' : undefined}>{t('최대 ','Up to ')}{capacity}{t('명',' guests')}</span> · </>}{included}</small></div>
          <div className="seat-prices">
            <small>{minimumLabel} <b>{price(requestedTable.minimumKrw)}</b></small>
            <small>{t('예약금 선결제','Upfront deposit')} <b>{price(depositKrw)}</b></small>
          </div>
        </div> : requestedSeat ? <p className="seat-hint seat-unavailable" role="status">
          {seatDescription(requestedSeat.label)}{t(' · 선택한 날짜와 인원으로 예약할 수 없어요.',' is unavailable for this date and party size.')}
        </p> : hasSeats && <p className="seat-hint">{t('테이블 예약 시 서비스 샴페인 제공','Complimentary champagne with your table')}</p>}
        <button ref={reserveButton} className="reservation-next choose-menu" disabled={!seat} aria-live="polite"
          onClick={()=>seat && openDeposit(seat.id)}>
          {seatAction}
          {seat && <ArrowRight size={16}/>}
        </button>
      </> : <div className="room-details">
        {available('ROOM') ? <>
          <p className="room-offer">
            <span lang="en">The Private Side of OGV</span>
            {t('온라인 예약 시 ','Book online for ')}<strong>{t('서비스 샴페인','complimentary champagne')}</strong>{t('을 준비해 드립니다.','.')}
          </p>
          <button type="button" className="reservation-next" onClick={()=>openDeposit('room')}>
            {t('룸 예약하기','Reserve room')}<ArrowRight size={19}/>
          </button>
        </> : <p>{room?.capacity!=null && party>room.capacity
          ? t('선택한 인원이 룸 정원을 초과했어요.','Your party exceeds the room capacity.')
          : t('선택한 날짜에는 룸을 예약할 수 없어요.','The room is unavailable on this date.')}</p>}
      </div>}
      </>}
    </>}
  </div>
}
