import { useRef, useState, type TouchEvent } from 'react'
import { ArrowRight, Check, Minus, Plus, X, ChevronDown, ChevronLeft, ChevronRight } from 'lucide-react'
import { ContentImage } from './ContentImage'
import type { MenuOption, MenuOrder } from './reservationData'
import type { Text } from './events'
import { menuUrl, sheets, sheetImage } from './BarMenu'
import './reservation-menu.css'

type Props = {
  t: Text
  seatName: string
  premium: boolean
  visitDetails: string
  minimum: number
  price: (amount:number)=>string
  items: MenuOption[] | null | undefined
  retry: ()=>void
  order: MenuOrder
  change: (id:number, units:(number|null)[])=>void
  next: ()=>void
}

const sectionOf = (item:MenuOption) => item.section ?? item.category

function orderLine(item:MenuOption, units:MenuOrder[number]) {
  const {bottleChoice}=item
  const bottles=new Map<string,number>()
  let pending=false
  if (bottleChoice) {
    for (const id of units) {
      const bottle=bottleChoice.options.find(option=>option.menuId===id)
      if (!bottle) { pending=true; continue }
      const name=bottle.name
      bottles.set(name,(bottles.get(name) ?? 0)+1)
    }
  }
  return {item,quantity:units.length,amount:units.length*item.priceKrw,bottles,pending}
}

// The shot-set sheet includes food. Keep it out of the reservation menu.
const pages = [sheets[1],sheets[5],sheets[6]]

function MenuSheets({t}:{t:Text}) {
  const dialog=useRef<HTMLDialogElement>(null)
  const heading=useRef<HTMLElement>(null)
  const strip=useRef<HTMLDivElement>(null)
  const [page,setPage]=useState(0)
  const [failed,setFailed]=useState<string[]>([])
  const swipe=useRef<{x:number,y:number,started:number,offset:number}|null>(null)

  function startSwipe(e:TouchEvent) {
    if (e.touches.length!==1 || (window.visualViewport?.scale ?? 1)>1.01) {
      finishSwipe(true)
      return
    }
    const touch=e.touches[0]
    swipe.current={x:touch.clientX,y:touch.clientY,started:e.timeStamp,offset:0}
  }
  function moveSwipe(e:TouchEvent) {
    const start=swipe.current
    const viewer=dialog.current
    if (!start || !viewer) return
    if (e.touches.length!==1) return finishSwipe(true)
    const dx=Math.abs(e.touches[0].clientX-start.x)
    const dy=e.touches[0].clientY-start.y
    if (!start.offset) {
      if (Math.max(dx,Math.abs(dy))<8) return
      if (dy<=dx) return finishSwipe(true)
    }
    start.offset=Math.max(0,dy)
    const progress=Math.min(1,start.offset/220)
    viewer.classList.add('dragging')
    viewer.style.setProperty('--pull',String(progress))
  }
  function finishSwipe(cancelled:boolean, time=0) {
    const start=swipe.current
    const viewer=dialog.current
    swipe.current=null
    if (!viewer || !start) return
    const y=start.offset
    viewer.classList.remove('dragging')
    viewer.style.removeProperty('--pull')
    if (!y || !viewer.open) return
    const dismiss=!cancelled && (y>Math.min(110,viewer.clientHeight*.15) || (y>45 && y/(time-start.started)>.55))
    viewer.classList.toggle('closing',dismiss)
    if (!dismiss) return
    const fade=viewer.getAnimations().find(a=>'transitionProperty' in a && a.transitionProperty==='opacity')
    if (fade) fade.onfinish=()=>viewer.close()
    else viewer.close()
  }
  function go(i:number, smooth=false) {
    const list=strip.current
    if (!list) return
    setPage(i)
    list.scrollTo({left:list.clientWidth*i,behavior:smooth && !window.matchMedia('(prefers-reduced-motion: reduce)').matches?'smooth':'instant'})
  }
  const [,ko,en]=pages[page]
  return <section className="menu-sheets" aria-label={t('공식 메뉴판','Official menu')}>
    <div className="menu-thumbs">
      {pages.map(([id,kr,name],i)=><button type="button" key={id} aria-haspopup="dialog"
        onClick={()=>{dialog.current?.showModal();heading.current?.focus({preventScroll:true});go(i)}}>
        <span>{!failed.includes(id) && <ContentImage src={sheetImage(id)} alt=""
          onError={()=>setFailed(old=>[...old,id])}/>}</span>
        {t(kr,name)}
      </button>)}
    </div>
    <dialog ref={dialog} className="menu-viewer" aria-label={t('공식 메뉴판','Official menu')}
      onClose={e=>{e.currentTarget.classList.remove('closing'); finishSwipe(true)}}>
      <div>
        <button type="button" aria-label={t('닫기','Close')} onClick={()=>dialog.current?.close()}><X size={21}/></button>
        <strong ref={heading} tabIndex={-1}>{t(ko,en)}</strong>
      </div>
      <div className="menu-pages" ref={strip} onTouchStart={startSwipe} onTouchMove={moveSwipe}
        onTouchEnd={e=>finishSwipe(false,e.timeStamp)} onTouchCancel={()=>finishSwipe(true)} onScroll={e=>{
        const list=e.currentTarget
        if (list.clientWidth) setPage(Math.max(0,Math.min(pages.length-1,Math.round(list.scrollLeft/list.clientWidth))))
      }}>
        {pages.map(([id,kr,name],i)=><div key={id} inert={page!==i}>
          {failed.includes(id) ? <a href={menuUrl} target="_blank" rel="noopener noreferrer">{t('공식 메뉴판 열기','Open official menu')} ↗</a>
            : <img alt={t(kr,name)} src={sheetImage(id)}/>}
        </div>)}
      </div>
      <div>
        <button type="button" disabled={page===0} aria-label={t('이전 메뉴판','Previous page')} onClick={()=>go(page-1,true)}><ChevronLeft/></button>
        <span aria-live="polite">{page+1} / {pages.length}</span>
        <button type="button" disabled={page===pages.length-1} aria-label={t('다음 메뉴판','Next page')} onClick={()=>go(page+1,true)}><ChevronRight/></button>
      </div>
    </dialog>
  </section>
}

type ItemControls = Pick<Props,'t'|'change'> & {item:MenuOption,units:MenuOrder[number]}
type PickerArea = 'menu' | 'order'
type Picker = {area:PickerArea, id:number, pendingOnly:boolean}

function Quantity({t,item,units,change}:ItemControls) {
  return <div className="menu-quantity" role="group" aria-label={item.name}>
    <button type="button" disabled={!units.length} aria-label={item.name+t(' 수량 줄이기',' decrease quantity')}
      onClick={()=>change(item.menuId,units.slice(0,-1))}><Minus size={16}/></button>
    <output aria-label={item.name+t(' 수량',' quantity')}>{units.length}</output>
    <button type="button" aria-label={item.name+t(' 수량 늘리기',' increase quantity')}
      onClick={()=>change(item.menuId,[...units,null])}><Plus size={16}/></button>
  </div>
}

function BottlePicker({t,item,units,change,pendingOnly=false}:ItemControls & {pendingOnly?:boolean}) {
  if (!item.bottleChoice) return null
  const {tier,options}=item.bottleChoice
  const label=tier==='hard' ? t('하드보틀 선택','Choose a hard bottle') : t('프리미엄 하드보틀 선택','Choose a premium hard bottle')
  return <div className="set-bottles">
    {units.map((id,index)=>pendingOnly && options.some(b=>b.menuId===id) ? null : <div key={index} role="group" aria-label={item.name+' '+label+' '+(index+1)}
      data-pending={!options.some(b=>b.menuId===id)}>
      {units.length>1 && <small>{item.name} {index+1} / {units.length}</small>}
      <div className="set-options">
        {options.map(option=><button type="button" key={option.menuId} aria-pressed={id===option.menuId}
          onClick={()=>change(item.menuId,units.map((value,i)=>i===index ? option.menuId : value))}>
          {option.name}<Check aria-hidden="true" size={18} strokeWidth={2.5}/>
        </button>)}
      </div>
    </div>)}
  </div>
}

export function ReservationMenu({t,seatName,premium,visitDetails,minimum,price,items,retry,order,change,next}:Props) {
  const [filter,setFilter] = useState<string>()
  const [picker,setPicker] = useState<Picker>()
  const summary=useRef<HTMLElement>(null)

  function scrollToOrder(id:number) {
    requestAnimationFrame(()=>{
      const section=summary.current
      const row=section?.querySelector<HTMLElement>(`[data-order-id="${id}"]`)
      if (!section || !row) return
      row.querySelector<HTMLButtonElement>('.set-toggle')?.focus({preventScroll:true})
      const target=row.getBoundingClientRect().bottom-section.getBoundingClientRect().top>window.innerHeight-210 ? row : section
      target.scrollIntoView({block:'start',behavior:matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth'})
    })
  }

  function itemControls(item:MenuOption,area:PickerArea) {
    const id=item.menuId
    const units=order[id] ?? []
    const expanded=picker?.area===area && picker.id===id
    const toggle=()=>setPicker(expanded ? undefined : {area,id,pendingOnly:false})
    const resize:Props['change']=(_,updated)=>{
      change(id,updated)
      if (updated.length>units.length) {
        if (item.bottleChoice) setPicker({area,id,pendingOnly:true})
        else if (area==='menu') scrollToOrder(id)
      } else if (picker?.id===id && (!updated.length || (picker.pendingOnly && !updated.includes(null)))) setPicker(undefined)
    }
    const select:Props['change']=(_,updated)=>{
      change(id,updated)
      if (orderLine(item,updated).pending) {
        setPicker({area,id,pendingOnly:true})
        return
      }
      setPicker(undefined)
      scrollToOrder(id)
    }
    return {
      name:item.bottleChoice && units.length>0
        ? <button className="set-toggle" type="button" aria-expanded={expanded} onClick={toggle}>
            {item.name}<ChevronDown size={15} aria-hidden="true"/>
          </button>
        : item.name,
      quantity:<Quantity t={t} item={item} units={units} change={resize}/>,
      list:expanded && <BottlePicker t={t} item={item} units={units} change={select} pendingOnly={picker.pendingOnly}/>
    }
  }
  const labels:Record<string,string> = {
    ALCOHOL:t('주류','Alcohol'), DRINK:t('음료','Drinks'),
    OTHER:t('기타','Other'), sets:t('세트','Sets'), champagne:t('샴페인','Champagne'),
    bottles:t('보틀','Bottles'), whisky:t('위스키','Whisky'), vip:'VIP'
  }
  const available = Array.from(new Set(items?.map(sectionOf)))
  const active = filter && available.includes(filter) ? filter : available[0]
  const lines=(items ?? []).filter(item=>order[item.menuId]?.length)
    .map(item=>orderLine(item,order[item.menuId]))
  const total=lines.reduce((sum,line)=>sum+line.amount,0)
  const alcohol=lines.reduce((sum,line)=>line.item.category==='ALCOHOL' ? sum+line.amount : sum,0)
  const pending=lines.some(line=>line.pending)
  const count=lines.reduce((sum,line)=>sum+line.quantity,0)
  const remaining = Math.max(0,minimum-alcohol)
  const ready = remaining===0 && alcohol>0
  return <section className="reservation-menu" aria-labelledby="menu-title">
    <div className="menu-cover seat-choice" data-premium={premium}>
      <div><strong lang="en">{seatName}</strong><small>{visitDetails}</small></div>
      <div><small>{t('테이블 이용 최소 주문 금액','Table minimum spend')}</small><b>{price(minimum)}</b></div>
    </div>
    <MenuSheets t={t}/>
    <div className="menu-heading">
      <h2 id="menu-title">{t('메뉴 선택','Menu')}</h2>
      <small className="bottle-note">
        {t('보틀 주문 시 음료와 물이 기본 제공됩니다.','Bottle orders include soft drinks and water.')}
      </small>
      {available.length>1 && <div role="group" aria-label={t('메뉴 종류','Categories')}>
        {available.map(category=><button type="button" key={category}
          aria-pressed={active===category} onClick={()=>setFilter(category)}>{labels[category]}</button>)}
      </div>}
    </div>
    {items===undefined ? <div className="menu-loading" role="status" aria-label={t('메뉴 불러오는 중','Loading menu')}>
      {[0,1,2,3].map(i=><div key={i} className="skeleton"/>)}
    </div> : items===null ? <button className="reservation-next" onClick={retry}>{t('메뉴 다시 불러오기','Retry loading menu')}</button> :
    !items.length ? <p>{t('현재 선택 가능한 메뉴가 없습니다.','No items available.')}</p> :
    <>
      <ul className="menu-items" data-section={active}>
        {items.filter(item=>sectionOf(item)===active).map(item=>{
          const controls=itemControls(item,'menu')
          return <li key={item.menuId}>
            <div className="menu-pick" data-accent={item.accent} data-picked={!!order[item.menuId]?.length}>
              <div className="menu-product">
                <strong>{controls.name}{item.accent==='popular' && <em className="menu-hot" lang="en">HOT</em>}</strong>
                {item.detail && <small>{item.detail}</small>}
                <span>{price(item.priceKrw)}</span>
              </div>
              {controls.quantity}
            </div>
            {controls.list}
          </li>
        })}
      </ul>
      <div className="menu-checkout">
        {lines.length>0 && <section className="menu-order" ref={summary} aria-labelledby="order-title">
          <h2 id="order-title">{t('주문 내역','Your order')}<span>{t('총 '+count+'개',count+(count===1?' item':' items'))}</span></h2>
          <ul>
            {lines.map(({item,amount,bottles,pending})=>{
              const controls=itemControls(item,'order')
              return <li key={item.menuId} data-order-id={item.menuId}>
                <strong>{controls.name}</strong>
                {controls.quantity}
                <b>{price(amount)}</b>
                {item.bottleChoice && bottles.size>0 && <small className="order-bottles">
                  {Array.from(bottles,([name,count])=>count>1 ? name+' × '+count : name).join(', ')}
                </small>}
                {pending && !controls.list && <small>{t('보틀을 선택해 주세요','Choose a bottle')}</small>}
                {!item.bottleChoice && item.detail && <small>{item.detail}</small>}
                {controls.list}
              </li>
            })}
          </ul>
        </section>}
        <div className="menu-spend" aria-live="polite">
          <span>{t('합계','Total')}</span><b>{price(total)}</b>
        </div>
        {remaining>0 && <small className="menu-minimum">
          {t('테이블 이용 최소 주문 금액까지 ','')}<span>{price(remaining)}</span>{t('',' to minimum spend')}
        </small>}
        {ready && !pending && <small className="booking-demo">{t('추가 결제 없이 저장됩니다. 잔액은 매장에서 결제해 주세요.','No charge now. Pay the balance at the venue.')}</small>}
        <button className="menu-review" type="button" disabled={!ready || pending} onClick={next}>
          {t('메뉴 저장하기','Save menu')}<ArrowRight size={16}/>
        </button>
      </div>
    </>}
  </section>
}
