import { useEffect, useLayoutEffect, useRef, useState, type PointerEvent, type ReactNode } from 'react'
import { ArrowRight, ArrowUpRight, Bell, Check, ChevronLeft, ChevronRight, Globe } from 'lucide-react'
import { motion, useReducedMotion } from 'motion/react'
import { createBrowserRouter, Link, Navigate, Outlet, ScrollRestoration, useLocation, useMatch,
  useNavigate, useOutletContext, useParams, type LinkProps } from 'react-router'
import { Cover } from './Cover'
import { MotionImage } from './ContentImage'
import { EventList, NightDetail, OfferDetail, tableEvent, visitEvent } from './EventViews'
import { InsideGallery, InsideViewer } from './InsideGallery'
import { ThisWeek, useLineup } from './ThisWeek'
import { BarMenu, DrinkList } from './BarMenu'
import { Goods } from './Goods'
import { VisitUs } from './VisitUs'
import { Footer } from './Footer'
import { Dock } from './Dock'
import { readAvailability, type Availability } from './availability'
import { Reservation } from './Reservation'
import { demoBuild, preview, seatDescription } from './reservationData'
import { previewBookings } from './preview/bookings'
import { visitLabel } from './BookingDetails'
import { arrivalLabel } from './VisitPass'
import '@fontsource/bodoni-moda/latin-600-italic.css'
import wordmark from './valley-wordmark.svg'
import { dateOf, days, events, rooms, sectionPhotos, type Text } from './events'

type Section = keyof typeof sectionPhotos
const sections = Object.keys(sectionPhotos) as Section[]
// Campaign artwork belongs to the carousel. The gallery keeps the original venue photos.
const campaigns = {
  Tables: tableEvent,
  Events: visitEvent,
  Menu: { image: sectionPhotos.Menu[0].image, title: 'Bar Menu' },
  Music: { image: 'ogv-rotation.jpg', title: 'In Rotation' },
  Lounge: { image: 'ogv-rodeo.jpg', title: 'Apgujeong Rodeo B1' },
}
const covers = sections.map(key => ({ id: key, ...campaigns[key] }))
const offerPath = visitEvent.path
const offerCaption = (t: Text) => t('멤버 한정 · 칵테일 또는 샷 한 잔', 'Members · A free cocktail or shot')
const ease = [.2, .72, .18, 1] as const
const languageKey = 'ogv.language'

function prefersEnglish() {
  try {
    return localStorage.getItem(languageKey) === 'en'
  } catch {
    return false
  }
}


type HomeView = { cover: number, room: number }
type Context = {
  week: ReturnType<typeof useLineup>
  t: Text
  language: ReactNode
  homeViews: Map<string, HomeView>
  eventViews: Map<string, number>
  day: number
  choose: (day: number) => void
  seat: string
  chooseSeat: (id: string) => void
}

function useApp() {
  return useOutletContext<Context>()
}

const internal = { fromApp: true }
function PageLink(props: LinkProps) {
  return <Link state={internal} {...props}/>
}

function App() {
  const week = useLineup()
  const [english, setEnglish] = useState(prefersEnglish)
  function selectLanguage(en: boolean) {
    setEnglish(en)
    try {
      localStorage.setItem(languageKey, en ? 'en' : 'ko')
    } catch {
      // Language switching still works when browser storage is blocked.
    }
  }
  const t: Text = (ko, en) => english ? en : ko
  const homeViews = useRef(new Map<string, HomeView>()).current
  const eventViews = useRef(new Map<string, number>()).current
  const [day, choose] = useState(0)
  const [seat, chooseSeat] = useState('')
  useEffect(() => {
    document.documentElement.lang = english ? 'en' : 'ko'
  }, [english])
  const language = <>
    <button className="header-action" popoverTarget="languages" aria-label={t('언어 선택', 'Language')}>
      <Globe size={18} strokeWidth={1.65} aria-hidden="true"/>
    </button>
    <div id="languages" popover="auto" role="group" aria-label={t('언어 선택', 'Language')}>
      <button lang="ko" popoverTarget="languages" popoverTargetAction="hide" aria-pressed={!english} onClick={() => selectLanguage(false)}>
        한국어{!english && <Check size={17} aria-hidden="true"/>}
      </button>
      <button lang="en" popoverTarget="languages" popoverTargetAction="hide" aria-pressed={english} onClick={() => selectLanguage(true)}>
        English{english && <Check size={17} aria-hidden="true"/>}
      </button>
    </div>
  </>
  return <>
    <Outlet context={{t, week, language, homeViews, eventViews, day, choose, seat, chooseSeat} satisfies Context}/>
    <Dock t={t}/>
    <ScrollRestoration/>
  </>
}

function Page({ title, children, fallback = '/' }: { title: string, children: ReactNode, fallback?: string }) {
  const { t, language } = useApp()
  const { state } = useLocation()
  const navigate = useNavigate()
  const heading = useRef<HTMLHeadingElement>(null)
  useLayoutEffect(() => {
    const originalTitle = document.title
    document.title = title + ' · OGV'
    heading.current?.focus({preventScroll: true})
    return () => { document.title = originalTitle }
  }, [title])
  return <>
    <header className="page-header">
      <button aria-label={t('뒤로', 'Back')} onClick={() => state?.fromApp ? navigate(-1) : navigate(fallback, {replace:true})}>
        <ChevronLeft size={25}/>
      </button>
      <h1 ref={heading} tabIndex={-1}>{title}</h1>
      {language}
    </header>
    <main className="panel">
      <motion.div initial={{opacity:0, x:10}} animate={{opacity:1, x:0}} transition={{duration:.2, ease}}>
        {children}
      </motion.div>
    </main>
  </>
}

// Keep the originating screen mounted under the photo dialog, including its scroll position.
function GalleryHost() {
  const inside = useMatch('/inside/:photo?')
  const menu = useMatch('/menu')
  const {state} = useLocation()
  return <>
    {menu || (inside && state?.fromMenu) ? <Menu/> : <Home/>}
    {inside && <Gallery/>}
  </>
}

function Home() {
  const { t, week, language, homeViews } = useApp()
  const key = useRef(useLocation().key).current
  const navigate = useNavigate()
  const centre = useRef(homeViews.get(key)?.room ?? Math.floor(rooms.length / 2))
  const [cover, setCover] = useState(() => homeViews.get(key)?.cover ?? 0)
  const section = sections[cover]
  const flash = useRef<HTMLSpanElement>(null)
  const lastFlash = useRef(-Infinity)
  const previousPhoto = useRef(section)
  const reduced = useReducedMotion()
  useLayoutEffect(() => {
    return () => {
      homeViews.set(key, {cover: sections.indexOf(previousPhoto.current), room: centre.current})
    }
  }, [homeViews, key])
  useLayoutEffect(() => {
    const changed = previousPhoto.current !== section
    previousPhoto.current = section
    const now = performance.now()
    if (!changed || reduced || now - lastFlash.current < 750) return
    lastFlash.current = now
    flash.current?.animate([{ opacity: 0 }, { opacity: .14, offset: .4 }, { opacity: 0 }], {
      duration: 420, easing: 'ease-in-out',
    })
  }, [section, reduced])

  function showSection(index: number) {
    setCover(index)
    window.scrollTo({top: 0, behavior: reduced ? 'instant' : 'smooth'})
  }

  const captions = {
    Tables: t('웹 예약 한정 · 샴페인 서비스', 'Online bookings · Champagne included'),
    Events: offerCaption(t),
    Menu: t('칵테일 & 보틀', 'Cocktails & Bottles'),
    Music: 'Hip-Hop / R&B / Deep House',
    Lounge: t('매장 사진 보기', 'Explore the lounge'),
  }
  const galleryPath = '/gallery/' + section.toLowerCase()
  const targets = { Tables: tableEvent.path, Events: offerPath, Menu: galleryPath, Music: '/music', Lounge: galleryPath }
  return <>
    <div className="masthead">
      <header>
        <button className="logo" onClick={() => showSection(0)} aria-label={t('Orgasm Valley 홈','Orgasm Valley Home')}>
          <img src={wordmark} alt="Orgasm Valley" width="192" height="31"/>
        </button>
        {language}
        <PageLink className="header-action" to="/notifications" aria-label={t('알림','Notifications')}>
          <Bell size={21} strokeWidth={1.7} aria-hidden="true"/>
        </PageLink>
        <PageLink className="header-action" to="/menu" aria-label={t('메뉴','Menu')}>
          <svg width="23" height="20" viewBox="0 0 23 20" fill="none" aria-hidden="true">
            <path d="M1 6h21M7 14h15" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"/>
          </svg>
        </PageLink>
      </header>
      <nav className="sections" aria-label={t('상단 메뉴','Sections')}>
        {sections.map((key, index) => <button key={key} data-section={key} onClick={() => showSection(index)}
          aria-pressed={section === key} aria-controls="cover-gallery">
          <span>{key}</span>
        </button>)}
      </nav>
    </div>
    <main className="home-main">
      <div className="discovery">
        <Cover items={covers} flash={flash} index={cover} select={setCover}
          captions={sections.map(key => captions[key])} t={t}
          follow={() => navigate(targets[section], {state: internal})}
          open={() => navigate(section === 'Events' ? '/events' : galleryPath, {state: internal})}/>
        <div className="home-sections">
          <section className="venue" aria-labelledby="inside-title">
            <div className="heading">
              <h2 id="inside-title" lang="en">INSIDE <span>OGV</span></h2>
              <PageLink to="/inside" preventScrollReset>
                <span lang="en">All</span><ChevronRight size={15}/>
              </PageLink>
            </div>
            <InsideGallery centre={centre}/>
          </section>
          <HomeBooking/>
          <ThisWeek week={week} t={t}/>
          <BarMenu/>
          <Goods/>
          <VisitUs t={t}/>
        </div>
      </div>
    </main>
    <Footer t={t}/>
  </>
}

function LiveAvailability() {
  const { t } = useApp()
  const origin = import.meta.env.VITE_OGV_API_ORIGIN || ''
  const [slots, setSlots] = useState<Availability[] | undefined>(preview ? [] : undefined)
  useEffect(() => {
    if (preview) return
    const dates = days.filter((day, i) => i === 0 || (i < 7 && day.weekend)).map(day => day.date)
    let request: AbortController | undefined
    async function refresh() {
      request?.abort()
      if (document.hidden) return
      request = new AbortController()
      const { signal } = request
      const data = await readAvailability(origin, dates, signal).catch(() => [])
      if (!signal.aborted) setSlots(data.filter(slot => slot.closesAt > Date.now()))
    }
    refresh()
    const timer = window.setInterval(refresh, 60000)
    document.addEventListener('visibilitychange', refresh)
    return () => {
      request?.abort()
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [origin])
  if (!slots) return <div className="availability" role="status" aria-busy="true"
    aria-label={t('잔여 테이블 확인 중', 'Checking table availability')}>
    <span className="skeleton"/><span className="skeleton"/>
  </div>
  if (!slots.length) return null
  return <div className="availability">
    {slots.map(({ date, count }) => {
      const day = days.find(d => d.date === date)!
      const label = day.label + ' ' + day.weekday
      return count ? <PageLink key={date} to={'/book?date=' + day.label}>
        {label} · {t('잔여 ' + count + '테이블', count + (count === 1 ? ' table left' : ' tables left'))}
      </PageLink> : <span key={date}>{label} · {t('예약 마감', 'Fully booked')}</span>
    })}
  </div>
}

function pressTicket(event: PointerEvent<HTMLAnchorElement>) {
  const ticket = event.currentTarget
  if (!event.isPrimary || (event.type === 'pointerdown' ? event.button !== 0 : !ticket.hasAttribute('data-pressed'))) return
  const bounds = ticket.getBoundingClientRect()
  const fraction = (value: number) => String(Math.max(0, Math.min(1, value)))
  ticket.style.setProperty('--press-x', fraction((event.clientX - bounds.left) / bounds.width))
  ticket.style.setProperty('--press-y', fraction((event.clientY - bounds.top) / bounds.height))
  ticket.dataset.pressed = 'true'
}

function releaseTicket(event: PointerEvent<HTMLAnchorElement>) {
  if (event.isPrimary) delete event.currentTarget.dataset.pressed
}

function HomeBooking() {
  const { t } = useApp()
  const tickets = [
    {
      title: 'TABLE', path: '/book',
      name: 'Table',
      condition: t('온라인 테이블 예약 혜택', 'Book a table online'),
      benefit: t('서비스 샴페인 제공', 'Free champagne'),
    },
    {
      title: 'VISIT', path: '/book?type=visit',
      name: 'Visit',
      condition: t('온라인 방문 예약 혜택', 'Book a visit online'),
      benefit: t('프리드링크 1잔 제공', 'One free drink'),
    },
  ]
  return <section className="home-booking" aria-labelledby="booking-title">
    <div className="heading">
      <h2 id="booking-title" lang="en">RESERVATION</h2>
    </div>
    <div className="tickets">
      {tickets.map(ticket =>
        <PageLink key={ticket.title} className="ticket" data-ticket={ticket.title} to={ticket.path}
          onPointerDown={pressTicket} onPointerMove={pressTicket}
          onPointerUp={releaseTicket} onPointerCancel={releaseTicket} onPointerLeave={releaseTicket}>
          <span className="ticket-face" aria-hidden="true">
            <span lang="en">{ticket.name}</span>
          </span>
          <span className="ticket-stub">
            <span>{ticket.condition}</span>
            <strong>{ticket.benefit}</strong>
            <ArrowUpRight size={17} aria-hidden="true"/>
          </span>
        </PageLink>)}
    </div>
    <LiveAvailability/>
  </section>
}

function WeeklyPoster() {
  const { t, week } = useApp()
  return <Page title="THIS WEEK"><ThisWeek week={week} t={t} full/></Page>
}

function Booking() {
  const { t, day, choose, seat, chooseSeat } = useApp()
  return <Page title="Reservation">
    <Reservation t={t} currentDay={day} setDay={choose} currentSeat={seat} setSeat={chooseSeat}/>
  </Page>
}

function Gallery() {
  const { t } = useApp()
  const { section, photo } = useParams()
  const { state } = useLocation()
  const navigate = useNavigate()
  const category = sections.find(item => item.toLowerCase() === section)
  const photos = category ? sectionPhotos[category] : rooms
  const room = Math.max(0, photos.findIndex(item => item.id === photo))
  const item = photos[room]
  function shift(step: number) {
    const next = photos[(room + step + photos.length) % photos.length]
    const base = category ? '/gallery/' + section : '/inside'
    navigate(base + '/' + next.id, {replace:true, state, preventScrollReset:true})
  }
  if (!section) return <InsideViewer t={t} index={room} shift={shift}
    close={()=>state?.fromApp ? navigate(-1) : navigate('/',{replace:true})}/>
  return <Page title={category ?? 'Inside OGV'}>
    <MotionImage className="room-photo" key={item.id} src={'/art/' + item.image} alt={item.title}
      initial={{opacity:.6}} animate={{opacity:1}} drag={photos.length > 1 ? 'x' : false} dragConstraints={{left:0,right:0}} dragElastic={.16}
      draggable={false} onDragEnd={(_, {offset}) => {
        if (Math.abs(offset.x) > 45) shift(-Math.sign(offset.x))
      }}/>
    {photos.length > 1 && <div className="room-controls">
      <button onClick={() => shift(-1)} aria-label={t('이전 사진','Previous photo')}><ChevronLeft/></button>
      <strong aria-live="polite">{item.title}</strong>
      <button onClick={() => shift(1)} aria-label={t('다음 사진','Next photo')}><ChevronRight/></button>
    </div>}
    <BookLink/>
  </Page>
}

function BookLink() {
  return <PageLink className="cta" to="/book">
    Reserve <ArrowRight size={19}/>
  </PageLink>
}

function Sample() {
  const { t } = useApp()
  return <small className="disclaimer">{t('미리보기용으로 만든 행사 일정이에요.', 'These events are examples for this preview.')}</small>
}

function Collection({music = false}: {music?: boolean}) {
  const { t, eventViews } = useApp()
  if (!music) return <Page title="Events"><EventList t={t} positions={eventViews}/></Page>
  return <Page title={t('음악으로 고르는 밤','Nights by sound')}>
    {events.map(item => <PageLink key={item.id} className="row" to={'/events/' + item.id}>
      <span className={'art disc ' + item.id}/>
      <span>{item.genre}<small>{dateOf(item)} · {item.title}</small></span>
      <ChevronRight size={19}/>
    </PageLink>)}
    <Sample/>
  </Page>
}

function EventPage() {
  const { t } = useApp()
  const { event } = useParams()
  const offer = [tableEvent,visitEvent].find(item => item.path === '/events/'+event)
  if (offer) return <Page title={offer.title} fallback="/events">
    <OfferDetail offer={offer} t={t}/>
  </Page>
  const night = events.find(item => item.id === event)
  if (!night) return <Navigate to="/events" replace/>
  return <Page title={night.title} fallback="/events">
    <NightDetail night={night} t={t}/>
  </Page>
}

function Menu() {
  const links = {Featured:'/', Events:'/events', Music:'/music', Reserve:'/book', 'Bar Menu':'/drinks', Lounge:'/inside', My:'/my'}
  return <Page title="Menu">
    {Object.entries(links).map(([label, path]) =>
      <PageLink className="row" key={label} to={path} preventScrollReset={path==='/inside'}
        state={path==='/inside' ? {...internal,fromMenu:true} : internal}>{label}<ChevronRight/></PageLink>)}
  </Page>
}

function Drinks() {
  const { t } = useApp()
  return <Page title="Menu"><DrinkList t={t}/></Page>
}

function Notifications() {
  const { t } = useApp()
  return <Page title={t('알림','Notifications')}>
    <p className="empty-alerts">{t('아직 받은 알림이 없어요.', 'No notifications yet.')}</p>
  </Page>
}

function My() {
  const { t } = useApp()
  const bookings = previewBookings()
  return <Page title="My OGV">
    {bookings.length>0 && <>
      <h2>{t('내 예약 · 미리보기','My reservations · Preview')}</h2>
      {bookings.map(booking=><PageLink key={booking.id} className="row my-booking" to={'/book?booking='+booking.id}>
        {booking.kind==='visit' ? <>
          <span>{t('일반 방문 예약','Lounge visit')}<small>{visitLabel(booking,t)} · {arrivalLabel(booking.time,t)}</small></span>
          <span>{t('예약 확인','View pass')}</span>
        </> : <>
          <span>{seatDescription(booking.name)}<small>{visitLabel(booking,t)}</small></span>
          <span>{Object.values(booking.order).some(units=>units.length)
            ? t('메뉴 변경','Edit menu') : t('메뉴 선택','Choose menu')}</span>
        </>}
        <ChevronRight size={16}/>
      </PageLink>)}
    </>}
    {demoBuild ? <>
      <p>{t('예약 내역은 이 탭에서만 확인할 수 있어요. 실제 결제나 매장 접수는 진행되지 않습니다.','Reservations stay in this tab. No payment or booking is sent to the venue.')}</p>
      {!bookings.length && <BookLink/>}
    </> : <>
    <p>{t('로그인하면 내 예약, 킵한 술, 회원 혜택을 모아 볼 수 있어요.', 'Sign in to view your reservations, stored bottles and member benefits.')}</p>
    <small>{t('미리보기에서는 로그인할 수 없어요.', 'Sign-in is unavailable in this preview.')}</small>
    </>}
    <PageLink className="row" to={offerPath}>{t('회원 혜택 보기','Explore perks')}<ChevronRight/></PageLink>
  </Page>
}

export const router = createBrowserRouter([{
  path: '/', Component: App, children: [
    { index: true, Component: GalleryHost },
    { path: 'book', Component: Booking },
    { path: 'this-week', Component: WeeklyPoster },
    { path: 'inside/:photo?', Component: GalleryHost },
    { path: 'gallery/:section/:photo?', Component: Gallery },
    { path: 'events', Component: Collection },
    { path: 'events/:event', Component: EventPage },
    { path: 'music', element: <Collection music/> },
    { path: 'menu', Component: GalleryHost },
    { path: 'drinks', Component: Drinks },
    { path: 'notifications', Component: Notifications },
    { path: 'perks', element: <Navigate to={offerPath} replace/> },
    { path: 'my', Component: My },
    { path: '*', element: <Navigate to="/" replace/> },
  ],
}])
