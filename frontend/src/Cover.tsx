import { useLayoutEffect, useRef, type ReactNode, type Ref } from 'react'
import { animate, AnimatePresence, motion, useInView, useMotionValue, useReducedMotion, useTransform, type MotionValue } from 'motion/react'
import { ChevronRight } from 'lucide-react'
import type { Text } from './events'
import { ContentImage } from './ContentImage'

const coverTransition = { duration: .47, ease: [.24, .68, .25, 1] } as const

// Keep each photo mounted and wrap it only when it is out of view.
function Slide({ position, target, count, active, children }: {
  position: MotionValue<number>, target: number, count: number, active: boolean, children: ReactNode
}) {
  const offset = useTransform(position, value => {
    const distance = target - value
    return distance - Math.round(distance / count) * count
  })
  const transform = useTransform(offset, steps =>
    'translate3d(calc(' + steps * 100 + '% + ' + steps * 6 + 'px),0,0)')
  const opacity = useTransform(offset, [-1, 0, 1], [.62, 1, .62])
  return <motion.div className="slide" aria-hidden={!active} style={{ transform, opacity }}>{children}</motion.div>
}

type Props = {
  flash: Ref<HTMLSpanElement>
  captions: string[]
  follow: () => void
  items: { id: string, title: string, image: string }[]
  t: Text
  index: number
  select: (index: number) => void
  open: () => void
}

export function Cover({ items, flash, t, index, select, open, captions, follow }: Props) {
  const count = items.length
  const wrap = (n: number) => (n + count) % count
  const frame = useRef<HTMLDivElement>(null)
  const visible = useInView(frame, { initial: true })
  const swiped = useRef(false)
  const reduce = useReducedMotion()
  const position = useMotionValue(index)
  const origin = useRef(index)

  function settle(target: number) {
    const value = position.get()
    const destination = target + Math.round((value - target) / count) * count
    if (reduce || value === destination) position.jump(destination)
    else animate(position, destination, coverTransition)
  }

  useLayoutEffect(() => {
    settle(index)
    if (frame.current?.querySelector('.slide[aria-hidden=true] :focus')) {
      frame.current.querySelector<HTMLButtonElement>('.slide[aria-hidden=false] .poster')?.focus({preventScroll:true})
    }
    return () => position.stop()
  }, [index, position, reduce])

  function shift(by: number) {
    if (by === 0) return settle(index)
    select(wrap(index + by))
  }

  return <section id="cover-gallery" className="cover" aria-label={t('OGV 매장 사진', 'OGV photos')}
    aria-roledescription={t('슬라이드', 'Carousel')}
    onKeyDown={e => {
      if (e.key === 'ArrowRight') shift(1)
      if (e.key === 'ArrowLeft') shift(-1)
    }}>
    <div className="cover-light" aria-hidden="true">
      <AnimatePresence initial={false}>
        <motion.img key={items[index].id} src={'/art/' + items[index].image} alt=""
          initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}
          transition={reduce ? { duration: 0 } : coverTransition}/>
      </AnimatePresence>
    </div>
    <motion.div className="frame" ref={frame} data-visible={visible}
      onPointerDown={() => { swiped.current = false }}
      onPanStart={() => {
        position.stop()
        origin.current = position.get()
      }}
      onPan={(_, { offset }) => {
        if (!frame.current) return
        if (Math.abs(offset.x) > 5) swiped.current = true
        const distance = offset.x / (frame.current.clientWidth + 6)
        position.set(origin.current - Math.max(-1, Math.min(1, distance)))
      }}
      onPanEnd={(event, { velocity, offset }) => {
        const dx = offset.x / ((frame.current?.clientWidth ?? 0) + 6)
        const commit = Math.abs(dx) > .17 || (Math.abs(dx) > .03 && Math.abs(velocity.x) > 410)
        shift(event.type !== 'pointercancel' && commit ? -Math.sign(dx) : 0)
      }}>
      <div className="track">
        {items.map((item, target) => {
          const active = target === index
          const caption = captions[target]
          const action = item.id === 'Tables' ? t('테이블 예약 혜택 보기', 'View table booking offer')
            : item.id === 'Events' ? t('회원 혜택 보기', 'View member perks') : undefined
          const posterAction = item.id === 'Tables' ? action
            : item.id === 'Events' ? t('이벤트 보기', 'View events') : t('매장 사진 보기', 'Venue photos')
          return <Slide key={item.id} position={position} target={target} count={count} active={active}>
            <button tabIndex={active ? 0 : -1} className="poster"
              aria-label={`${item.title} · ${posterAction}`} onClick={e => {
              if (position.isAnimating() || (e.detail && swiped.current)) return
              if (!active) select(target)
              else if (item.id === 'Tables') follow()
              else open()
            }}>
              <ContentImage className="art" src={'/art/' + item.image} alt="" draggable={false}
                data-campaign={item.id} fetchPriority={active ? 'high' : 'low'}/>
            </button>
            <button className="cover-caption" data-layout={item.id} tabIndex={active ? 0 : -1}
              aria-label={action && `${caption} · ${action}`} onClick={e => {
              if (position.isAnimating() || (e.detail && swiped.current)) return
              if (!active) select(target)
              else follow()
            }}>
              {item.id === 'Menu' && <strong lang="en">{item.title}</strong>}
              <span>{caption}<ChevronRight size={15} aria-hidden="true"/></span>
            </button>
          </Slide>
        })}
      </div>
      <span className="film-flash" ref={flash} aria-hidden="true"/>
      <span className="counter" aria-live="polite" aria-atomic="true">{index + 1}/{count}</span>
    </motion.div>
  </section>
}
