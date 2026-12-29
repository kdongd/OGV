import { useState } from 'react'
import { ArrowRight, Check } from 'lucide-react'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router'
import type { Text } from './events'
import { preview, seatDescription, useOptions, type MenuOption } from './reservationData'
import { savePreview, type PreviewBooking, type TableSelection } from './preview/bookings'
import { ReservationMenu } from './ReservationMenu'

export const depositKrw = 100_000

export function visitLabel(selection:Pick<TableSelection,'date'|'party'>, t:Text) {
  const date = new Intl.DateTimeFormat(t('ko-KR','en-US'), {
    month:'long',day:'numeric',weekday:'short',timeZone:'UTC'
  }).format(new Date(selection.date))
  return date+' · '+selection.party+t('명',selection.party===1?' guest':' guests')
}

type Props = { t:Text, price:(amount:number)=>string }

function Summary({selection,t,price}:Props & {selection:TableSelection}) {
  return <>
    <div className="booking-pass ticket" data-ticket="TABLE">
      <div className="ticket-face">
        <strong lang="en">{seatDescription(selection.name)}</strong>
        <div>{visitLabel(selection,t)}</div>
      </div>
    </div>
    <dl className="booking-bill">
      <div><dt>{t('온라인 예약 혜택','Online booking perk')}</dt><dd>{t('서비스 샴페인 1병','1 complimentary bottle of champagne')}</dd></div>
      <div><dt>{t('테이블 이용 최소 주문 금액','Table minimum spend')}</dt><dd>{price(selection.minimum)}</dd></div>
    </dl>
  </>
}

export function Deposit({selection,t,price}:Props & {selection:TableSelection}) {
  const [,setParams] = useSearchParams()
  function simulateDeposit() {
    if (!preview) return
    const id = Date.now().toString(36)
    savePreview({...selection,id,order:{}})
    setParams({booking:id},{replace:true,viewTransition:true,state:{fromApp:true}})
  }
  return <section className="booking-details" aria-label={t('예약금 결제','Pay deposit')}>
    <Summary selection={selection} t={t} price={price}/>
    <small>{t('테이블 이용 최소 주문 금액에는 주류만 포함됩니다.','Only alcoholic drinks count toward the minimum.')}</small>
    <div className="booking-payment">
      <strong>{t('예약금','Deposit')}</strong><b>{price(depositKrw)}</b>
    </div>
    <small>{t('예약금은 현장 결제 금액에서 차감됩니다.','Your deposit will be deducted from your bill at the venue.')}</small>
    <small>{t('메뉴는 예약 후 또는 매장에서 선택하실 수 있어요.','Choose your drinks after booking or at the venue.')}</small>
    <button className="reservation-next booking-action" disabled={!preview} onClick={simulateDeposit}>
      {t('예약금 결제하기','Pay deposit')}<ArrowRight size={17}/>
    </button>
    <small className="booking-demo">{preview
      ? t('미리보기 · 실제 결제 및 예약은 진행되지 않습니다.','Preview only · No payment or reservation will be made.')
      : t('현재 온라인 결제를 이용할 수 없습니다.','Online payment is currently unavailable.')}</small>
  </section>
}

export function BookedTable({booking,t,price}:Props & {booking:PreviewBooking}) {
  const [params,setParams] = useSearchParams()
  const navigate = useNavigate()
  const {state} = useLocation()
  const [order,setOrder] = useState(booking.order)
  const {rows,reload} = useOptions<MenuOption>('menus?locale='+t('ko','en'))
  const drinks = rows?.filter(item=>item.availability==='ON_SALE' && item.category!=='FOOD') ?? rows
  const saved = drinks?.filter(item=>booking.order[item.menuId]?.length) ?? []
  const total = saved.reduce((sum,item)=>sum+item.priceKrw*booking.order[item.menuId].length,0)
  function saveMenu() {
    savePreview({...booking,order})
    if (state?.fromConfirmation) navigate(-1)
    else setParams({booking:booking.id},{replace:true,viewTransition:true})
  }
  if (params.get('view')==='menu') return <ReservationMenu
    t={t} seatName={seatDescription(booking.name)} premium={booking.premium} visitDetails={visitLabel(booking,t)}
    minimum={booking.minimum} price={price} items={drinks} retry={reload} order={order}
    change={(id,units)=>setOrder(old=>({...old,[id]:units}))} next={saveMenu}/>
  return <section className="booking-details">
    <div className="booking-status">
      <Check size={20}/><h2>{t('예약 확정','Reservation confirmed')}</h2>
      <span>{t('미리보기','Preview')}</span>
    </div>
    <Summary selection={booking} t={t} price={price}/>
    <div className="booking-paid">{t('결제한 예약금','Deposit paid')}<b>{price(depositKrw)}</b></div>
    <div className="booking-preorder">
      {saved.length ? <>
        <h3>{t('미리 선택한 메뉴','Your selections')}</h3>
        <dl className="booking-bill">
          {saved.map(item=>{
            const units=booking.order[item.menuId]
            return <div key={item.menuId}>
              <dt>{item.name} × {units.length}
                {item.bottleChoice && <small>{units.map(id=>item.bottleChoice?.options.find(b=>b.menuId===id)?.name).join(' · ')}</small>}
              </dt>
              <dd>{price(item.priceKrw*units.length)}</dd>
            </div>
          })}
          <div><dt>{t('현장 결제 예정 금액','Due at the venue')}</dt><dd>{price(total-depositKrw)}</dd></div>
        </dl>
        <small>{t('선택한 메뉴에서 예약금을 뺀 금액입니다.','Your selections less the deposit.')}</small>
      </> : <>
        <h3>{t('미리 준비해 드릴까요?','Ready when you arrive')}</h3>
        <p>{t('메뉴를 미리 고르시면 도착에 맞춰 테이블을 세팅해 드려요.','Pick your drinks ahead of time and we’ll set your table for arrival.')}</p>
        <small>{t('메뉴 결제는 매장에서 진행됩니다.','Pay for your drinks at the venue.')}</small>
      </>}
      <button className="reservation-next booking-action" onClick={()=>
        setParams({booking:booking.id,view:'menu'},{viewTransition:true,state:{fromApp:true,fromConfirmation:true}})}>
        {saved.length ? t('메뉴 변경하기','Change menu') : t('메뉴 미리 선택하기','Choose drinks now')}<ArrowRight size={17}/>
      </button>
      <Link to="/my" replace className="booking-later">
        {saved.length ? t('내 예약 보기','My reservations') : t('나중에 선택하기','Choose later')}
      </Link>
    </div>
    {!saved.length && <small className="booking-demo">{t('MY에서 언제든 메뉴를 선택할 수 있어요.','You can choose later in My OGV.')}</small>}
  </section>
}
