import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router'
import { animate, motion, useInView, useMotionValue, useReducedMotion, useTransform } from 'motion/react'
import { ArrowUpRight, ChevronLeft, ChevronRight } from 'lucide-react'
import type { Text } from './events'
import { ContentImage } from './ContentImage'
import { preview } from './reservationData'
import './this-week.css'

type Lineup = {
  publishedAt?: string, start: string | null, end: string | null
  cover: string, poster: string, permalink: string
}

const origin = import.meta.env.VITE_OGV_API_ORIGIN || ''
// Keep the last published OGV post available even before Instagram sync is configured.
const publishedLineup: Lineup = {
  start: '2026-12-27', end: '2027-01-02',
  cover: new URL('./preview/week-20261227.jpg', import.meta.url).href,
  poster: new URL('./preview/lineup-20261227.jpg', import.meta.url).href,
  permalink: 'https://www.instagram.com/orgasmvalley/p/Dhccr3ykq3z/',
}

export function useLineup() {
  const [week, setWeek] = useState<Lineup | undefined>(preview ? publishedLineup : undefined)
  useEffect(() => {
    if (preview) return
    let request: AbortController | undefined
    async function refresh() {
      if (document.hidden) return
      request?.abort()
      request = new AbortController()
      const {signal} = request
      try {
        const result = await fetch(origin + '/api/v1/lineup', {signal, cache:'no-store'})
        if (!result.ok) throw new Error()
        const data: Lineup | null = result.status === 204 ? null : await result.json()
        if (!signal.aborted) setWeek(current => {
          const last = current ?? publishedLineup
          if (!data?.poster || !data.cover || !data.publishedAt) return last
          const previous = last.publishedAt ?? publishedLineup.start + 'T00:00:00+09:00'
          return Date.parse(data.publishedAt) >= Date.parse(previous) ? data : last
        })
      } catch {
        if (!signal.aborted) setWeek(current => current ?? publishedLineup)
      }
    }
    refresh()
    const timer = window.setInterval(refresh, 15 * 60_000)
    document.addEventListener('visibilitychange', refresh)
    return () => {
      request?.abort()
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [])
  return week
}

type Props = {week: ReturnType<typeof useLineup>, t: Text, full?: boolean}

function VinylCover({ children }: { children: React.ReactNode }) {
  const sleeve = useRef<HTMLSpanElement>(null)
  const visible = useInView(sleeve)
  return <span className="week-sleeve" ref={sleeve}>
    <span className="week-vinyl" aria-hidden="true"
      style={{ animationPlayState: visible ? 'running' : 'paused' }}>
      <span>OGV</span>
    </span>
    {children}
  </span>
}

export function ThisWeek({ week, t, full = false }: Props) {
  const { state } = useLocation()
  const [index, select] = useState(full && state?.weekSlide === 1 ? 1 : 0)
  const strip = useRef<HTMLDivElement>(null)
  const dragged = useRef(false)
  const position = useMotionValue(index)
  const x = useTransform(position, value => (-100 * value) + '%')
  const panStart = useRef(index)
  const reduce = useReducedMotion()
  if (week === undefined) return <section className={full ? 'week-full week-loading' : 'week week-loading'}
    role="status" aria-busy="true" aria-label={t('라인업 불러오는 중', 'Loading lineup')}>
    <div className="heading"><span className="skeleton"/><span className="skeleton"/></div>
    <div className="week-body">
      <div className="week-view skeleton"/>
      {!full && <div className="week-info">
        <span className="skeleton"/><span className="skeleton"/><span className="skeleton"/>
      </div>}
    </div>
  </section>
  const date = (value: string) => value.slice(5).replace('-', '.')
  const range = week.start && week.end ? date(week.start) + ' — ' + date(week.end)
    : week.publishedAt ? t('게시일 ', 'Posted ') + new Intl.DateTimeFormat(t('ko-KR','en-US'), {
      timeZone:'Asia/Seoul', month:'short', day:'numeric'
    }).format(new Date(week.publishedAt)) : ''
  const hasCover = week.cover !== week.poster
  const images = hasCover ? [week.cover, week.poster] : [week.poster]
  const active = hasCover ? index : 0
  function settle(target: number) {
    select(target)
    if (reduce) position.jump(target)
    else animate(position, target, {duration:.32, ease:[.22,.75,.24,1]})
  }
  const labels = [t('DJ 라인업 커버','DJ lineup cover'),t('DJ 라인업 포스터','DJ lineup poster')]
  const source = <a className="week-instagram" href="https://www.instagram.com/orgasmvalley/" target="_blank" rel="noreferrer">
    <img src="/icons/instagram.webp" width="17" height="17" alt="Instagram"/>
    @orgasmvalley
  </a>
  const controls = hasCover && <div className="week-switch">
    <button onClick={() => settle(1-index)} aria-label={t('이전 사진','Previous photo')}><ChevronLeft size={19}/></button>
    <span aria-live="polite">{index+1} / 2</span>
    <button onClick={() => settle(1-index)} aria-label={t('다음 사진','Next photo')}><ChevronRight size={19}/></button>
  </div>

  return <section className={full ? 'week-full' : 'week'} aria-label="This Week">
    <div className="heading">{full ? <strong>{range}</strong> : <h2 lang="en">THIS <span>WEEK</span></h2>}{source}</div>
    <div className="week-body">
      <div className="week-view">
        <motion.div className="week-strip" ref={strip}
          onPointerDown={() => { dragged.current = false }}
          onPanStart={() => {
            position.stop()
            panStart.current = position.get()
          }}
          onPan={(_, {offset}) => {
            if (!hasCover || !strip.current || Math.abs(offset.x) < 5) return
            dragged.current = true
            position.set(Math.min(1, Math.max(0, panStart.current - offset.x / strip.current.clientWidth)))
          }}
          onPanEnd={(event, {offset,velocity}) => {
            const swipe = Math.abs(offset.x) > 28 || (Math.abs(offset.x) > 8 && Math.abs(velocity.x) > 420)
            settle(event.type !== 'pointercancel' && hasCover && swipe ? (offset.x < 0 ? 1 : 0) : index)
          }}
          onClickCapture={e => { if (e.detail && dragged.current) e.preventDefault() }}>
          <motion.div className="week-images" style={{x:hasCover ? x : 0}}>
            {images.map((src,i) => {
              const image = <ContentImage src={src} fallbackSrc={week.poster} alt={range + ' ' + labels[hasCover ? i : 1]}
                draggable={false} referrerPolicy="no-referrer" loading="lazy"/>
              return full ? <a href={src} key={src} tabIndex={active === i ? 0 : -1}
                aria-hidden={active !== i} target="_blank" rel="noreferrer" draggable={false}>{image}</a> :
                <Link key={src} to="/this-week" state={{fromApp:true, weekSlide:i}} draggable={false}
                  tabIndex={active === i ? 0 : -1} aria-hidden={active !== i}>
                  {hasCover && i === 0 ? <VinylCover>{image}</VinylCover> : image}
                </Link>
            })}
          </motion.div>
        </motion.div>
      </div>
      {full ? controls : <div className="week-info">
        <Link to="/this-week" state={{fromApp:true}}>
          <span>{range}</span>
          <strong>DJ <em>Lineup</em></strong>
          <span>{t('라인업 보기','View lineup')} <ArrowUpRight size={16}/></span>
        </Link>
        {controls}
      </div>}
    </div>
  </section>
}
