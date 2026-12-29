import { useRef, useState, type PointerEvent } from 'react'
import { Gift, House, Martini, Sofa, UserRound } from 'lucide-react'
import { Link, useLocation, useNavigate } from 'react-router'
import type { Text } from './events'
import './dock.css'

const tabs = [
  ['Home', House, '/'], ['Events', Gift, '/events'], ['Reserve', Sofa, '/book'],
  ['Menu', Martini, '/drinks'], ['My', UserRound, '/my'],
] as const

type Gesture = { id: number, startX: number, left: number, width: number, moved: boolean }

function position(x: number, gesture: Gesture) {
  const slots = (x - gesture.left) / gesture.width * tabs.length
  return Math.max(0, Math.min(slots - .5, tabs.length - 1))
}

export function Dock({ t }: { t: Text }) {
  const { pathname } = useLocation()
  const navigate = useNavigate()
  const active = Math.max(0, tabs.findIndex(([, , path]) =>
    pathname === path || pathname.startsWith(path + '/') || (path === '/events' && pathname === '/music')))
  const gesture = useRef<Gesture | null>(null)
  const suppressClick = useRef(false)
  const [preview, setPreview] = useState<number | null>(null)
  const selected = Math.round(preview ?? active)

  function start(event: PointerEvent<HTMLDivElement>) {
    if (!event.isPrimary || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
    const link = (event.target as Element).closest('a')
    if (!link) return
    const { left, width } = event.currentTarget.getBoundingClientRect()
    gesture.current = { id: event.pointerId, startX: event.clientX, left, width, moved: false }
    suppressClick.current = false
    // Keep normal link clicks intact when a press never becomes a drag.
    link.setPointerCapture(event.pointerId)
    setPreview(Math.round(position(event.clientX, gesture.current)))
  }

  function move(event: PointerEvent<HTMLDivElement>) {
    const drag = gesture.current
    if (!drag || drag.id !== event.pointerId) return
    if (!drag.moved && Math.abs(event.clientX - drag.startX) < 5) return
    drag.moved = true
    setPreview(position(event.clientX, drag))
  }

  function finish(event: PointerEvent<HTMLDivElement>) {
    const drag = gesture.current
    if (!drag || drag.id !== event.pointerId) return
    gesture.current = null
    setPreview(null)
    suppressClick.current = drag.moved
    if (!drag.moved || event.type !== 'pointerup') return
    const { top, bottom } = event.currentTarget.getBoundingClientRect()
    if (event.clientY < top - 24 || event.clientY > bottom + 24) return
    const path = tabs[Math.round(position(event.clientX, drag))][2]
    if (path !== pathname) navigate(path, {state: {fromApp:true}})
  }

  return <nav className="dock" aria-label={t('하단 메뉴','Main navigation')}>
    <div className="dock-track" data-pressed={preview !== null}
      onPointerDown={start} onPointerMove={move} onPointerUp={finish}
      onPointerCancel={finish} onLostPointerCapture={finish}
      onClickCapture={event => {
        if (event.detail && suppressClick.current) {
          event.preventDefault()
          event.stopPropagation()
        }
        suppressClick.current = false
      }}>
      <span className="dock-lens" aria-hidden="true"
        style={{width: 100 / tabs.length + '%', transform: 'translate3d(' + (preview ?? active) * 100 + '%,0,0)'}}/>
      {tabs.map(([label, Icon, path], i) =>
        <Link key={path} to={path} state={{fromApp:true}} draggable={false}
          data-selected={selected === i} aria-current={pathname === path ? 'page' : undefined}
          onClick={event => {
            if (pathname === path && !event.metaKey && !event.ctrlKey && !event.shiftKey && !event.altKey) {
              event.preventDefault()
              window.scrollTo(0, 0)
            }
          }}>
          <Icon size={21} strokeWidth={selected === i ? 2 : 1.7} aria-hidden="true"/>
          {label}
        </Link>)}
    </div>
  </nav>
}
