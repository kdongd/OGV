import { useLayoutEffect, useRef, useState } from 'react'
import { ChevronDown, Minus, Plus, X } from 'lucide-react'
import { ContentImage } from './ContentImage'
import type { Text } from './events'

// Slots belong to the selected business night, including the hours after midnight.
const arrivalTimes = ['22:00','22:30','23:00','23:30','00:00','00:30','01:00','01:30','02:00']
const nextDay = (time:string)=>time<='02:00'

export function visitTime(date:string, requested:string|null) {
  const start = Date.parse(date+'T22:00:00+09:00')
  const now = Date.now()
  const available = arrivalTimes.filter((_,i)=>start+i*30*60_000>now)
  const selected = available.find(time=>time===requested) ?? available[0] ?? ''
  return {date,available,selected}
}

function arrivalDate(date:string,time:string,t:Text) {
  const day = new Date(date+'T00:00:00Z')
  if (nextDay(time)) day.setUTCDate(day.getUTCDate()+1)
  return new Intl.DateTimeFormat(t('ko-KR','en-US'), {
    weekday:'short',month:'short',day:'numeric',timeZone:'UTC'
  }).format(day)
}

export function arrivalLabel(time:string,t:Text) {
  if (!time) return t('예약 마감','Unavailable')
  return (nextDay(time) ? t('다음 날 ','Next day ') : '')+time
}

type Props = {
  t:Text
  date:string
  arrival:ReturnType<typeof visitTime>
  party:number
  readOnly:boolean
  time:string
  openDates:()=>void
  change:(time:string,party:number)=>void
}

function ArrivalPicker({t,date,arrival,close,choose}:Pick<Props,'t'|'date'|'arrival'> & {
  close:()=>void, choose:(time:string)=>void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [pending,setPending] = useState(arrival.selected)
  useLayoutEffect(()=>{
    dialog.current?.showModal()
    dialog.current?.querySelector<HTMLButtonElement>('[aria-pressed=true]')?.focus({preventScroll:true})
  },[])
  return <dialog ref={dialog} className="date-picker arrival-picker" aria-labelledby="arrival-title"
    onClose={close} onClick={e=>{if(e.target===e.currentTarget) dialog.current?.close()}}>
    <div>
      <div className="date-top">
        <h2 id="arrival-title">{t('방문 예정 시간 선택','Choose arrival time')}</h2>
        <button type="button" aria-label={t('닫기','Close')} onClick={()=>dialog.current?.close()}><X size={22} strokeWidth={1.65}/></button>
      </div>
      <h3>{date}</h3>
      <div className="arrival-slots">
        {arrivalTimes.map(time=>
          <button key={time} type="button" disabled={!arrival.available.includes(time)}
            aria-pressed={pending===time} onClick={()=>setPending(time)}>{time}</button>)}
      </div>
      <div className="calendar-actions">
        <span aria-live="polite" aria-atomic="true">{arrivalDate(arrival.date,pending,t)} <b>{pending}</b></span>
        <button type="button" onClick={()=>{
          dialog.current?.close()
          if (pending!==arrival.selected) choose(pending)
        }}>{t('선택 완료','Done')}</button>
      </div>
    </div>
  </dialog>
}

export function VisitConfirmation({t,date,time,party,preview,close,confirm}:Pick<Props,'t'|'date'|'time'|'party'> & {
  preview:boolean, close:()=>void, confirm:()=>void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [expired,setExpired] = useState(false)
  useLayoutEffect(()=>{
    dialog.current?.showModal()
    dialog.current?.querySelector('h2')?.focus({preventScroll:true})
  },[])

  function submit() {
    if (!preview || !dialog.current?.open) return
    if (!visitTime(date,time).available.includes(time)) {
      setExpired(true)
      return
    }
    dialog.current.close()
    confirm()
  }

  return <dialog ref={dialog} className="date-picker visit-confirm" aria-labelledby="visit-confirm-title"
    onClose={close} onClick={e=>{if(e.target===e.currentTarget) dialog.current?.close()}}>
    <div>
      <div className="date-top">
        <h2 id="visit-confirm-title" tabIndex={-1}>{t('예약 내용 확인','Review visit')}</h2>
        <button type="button" aria-label={t('닫기','Close')} onClick={()=>dialog.current?.close()}><X size={21} strokeWidth={1.65}/></button>
      </div>
      <dl>
        <div><dt>{t('방문 날짜','Visit date')}</dt><dd>{arrivalDate(date,time,t)}</dd></div>
        <div><dt>{t('방문 예정 시간','Arrival time')}</dt><dd>{time}</dd></div>
        <div><dt>{t('방문 인원','Guests')}</dt><dd>{party}{t('명',party===1?' guest':' guests')}</dd></div>
      </dl>
      <small className="booking-demo" role="status">{!preview
        ? t('현재 온라인 예약을 이용할 수 없습니다.','Online reservations are currently unavailable.')
        : expired ? t('선택한 시간이 지났어요. 창을 닫고 다시 선택해 주세요.','This time has passed. Close this window and select another time.')
        : t('미리보기 · 실제 예약은 진행되지 않습니다.','Preview only · No reservation will be made.')}</small>
      <button type="button" className="reservation-next booking-action" disabled={!preview || expired} onClick={submit}>
        {t('예약 확정하기','Confirm visit')}
      </button>
    </div>
  </dialog>
}

export function VisitPass({t,date,arrival,party,readOnly,time,openDates,change}:Props) {
  const [choosingTime,setChoosingTime] = useState(false)
  const dateLabel=t('방문 날짜','Visit date')
  const timeLabel=t('방문 예정 시간','Arrival time')
  const partyLabel=t('방문 인원','Guests')
  const guests=party+t('명',party===1?' guest':' guests')
  return <div className="visit-pass">
    <div className="visit-art">
      <ContentImage src="/art/ogv-orgasm-bar.jpg" alt="" fetchPriority="high"/>
      <span lang="en">SUN — THU</span>
      <h2 lang="en">Lounge Visit</h2>
      <strong>{t('프리드링크 1잔 제공','One complimentary drink')}</strong>
    </div>
    <div className="visit-fields">
      {readOnly ? <>
        <div><span>{dateLabel}</span><b>{date}</b></div>
        <div><span>{timeLabel}</span><b>{arrivalLabel(time,t)}</b></div>
        <div><span>{partyLabel}</span><b>{guests}</b></div>
      </> : <>
        <button type="button" aria-haspopup="dialog" onClick={openDates}>
          <span>{dateLabel}</span><b>{date}</b><ChevronDown size={16}/>
        </button>
        <button type="button" aria-haspopup="dialog" disabled={!time} onClick={()=>setChoosingTime(true)}>
          <span>{timeLabel}</span><b>{time || t('예약 마감','Unavailable')}</b><ChevronDown size={16}/>
        </button>
        <div>
          <span>{partyLabel}</span>
          <div className="party-size">
            <button type="button" aria-label={t('인원 줄이기','Fewer guests')} disabled={party===1}
              onClick={()=>change(time,party-1)}><Minus size={15}/></button>
            <strong aria-live="polite">{guests}</strong>
            <button type="button" aria-label={t('인원 늘리기','More guests')}
              onClick={()=>change(time,party+1)}><Plus size={15}/></button>
          </div>
        </div>
      </>}
    </div>
    {choosingTime && <ArrivalPicker t={t} date={date} arrival={arrival}
      close={()=>setChoosingTime(false)} choose={value=>change(value,party)}/>}
    <div className="visit-stub" aria-hidden="true" lang="en">OGV GUEST PASS</div>
  </div>
}
