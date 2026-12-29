import { useLayoutEffect, useRef, useState, type PointerEvent, type RefObject } from 'react'
import { animate, motion, useMotionValue, useReducedMotion, useTransform, type MotionValue } from 'motion/react'
import { Link } from 'react-router'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import { rooms, type Text } from './events'
import { ContentImage, MotionImage } from './ContentImage'

const count = rooms.length
const wrap = (index: number) => ((index % count) + count) % count

function usePhotoOffset(index:number, position:MotionValue<number>) {
  return useTransform(position, value => {
    const delta = index - value
    return delta - Math.round(delta / count) * count
  })
}

function RecordPhoto({ index, position }: { index: number, position: MotionValue<number> }) {
  const photo = rooms[index]
  const offset = usePhotoOffset(index,position)
  const distance = useTransform(offset, Math.abs)
  const x = useTransform(offset, [-2.5, -2, -1, 0, 1, 2, 2.5], ['-156.25%', '-125%', '-71.875%', '0%', '71.875%', '125%', '156.25%'])
  const scale = useTransform(distance, [0, 1, 2, 2.5], [1, .75, .625, .45])
  const opacity = useTransform(distance, [2, 2.5], [1, 0])
  const zIndex = useTransform(distance, d => Math.round(100 - d * 30))
  const imageScale = useTransform(distance, [0, 1], [.86, 1])

  return <motion.div className="record" style={{ x, scale, opacity, zIndex }}>
    <Link to={'/inside/' + photo.id} state={{fromApp:true}} preventScrollReset draggable={false}>
      <MotionImage src={'/art/' + photo.image} alt={photo.title} draggable={false}
        style={{objectPosition: photo.position, scale: imageScale}}/>
    </Link>
  </motion.div>
}

export function InsideGallery({ centre }: { centre: RefObject<number> }) {
  const position = useMotionValue(centre.current)
  const reduced = useReducedMotion()
  const drag = useRef<{id:number, x:number, origin:number, step:number} | null>(null)
  const moved = useRef(false)

  function settle(target: number) {
    centre.current = wrap(target)
    if (reduced) position.jump(target)
    else animate(position, target, { duration: .34, ease: [.2, .78, .24, 1] })
  }

  function bringToCentre(index: number) {
    settle(index + Math.round((position.get() - index) / count) * count)
  }

  function start(event: PointerEvent<HTMLDivElement>) {
    if (!event.isPrimary || event.button !== 0) return
    moved.current = false
    drag.current = { id:event.pointerId, x:event.clientX, origin:position.get(), step:event.currentTarget.clientWidth * .23 }
    const link = (event.target as Element).closest('a')
    const target = link ?? event.currentTarget
    target.setPointerCapture(event.pointerId)
  }

  function move(event: PointerEvent<HTMLDivElement>) {
    const gesture = drag.current
    if (!gesture || gesture.id !== event.pointerId) return
    const dx = event.clientX - gesture.x
    if (!moved.current && Math.abs(dx) < 6) return
    if (!moved.current) position.stop()
    moved.current = true
    position.set(gesture.origin - dx / gesture.step)
  }

  function end(event: PointerEvent<HTMLDivElement>) {
    const gesture = drag.current
    if (!gesture || gesture.id !== event.pointerId) return
    drag.current = null
    if (!moved.current) return
    const steps = (gesture.x - event.clientX) / gesture.step
    const target = event.type === 'pointerup'
      ? Math.round(gesture.origin + steps + Math.sign(steps) * .16)
      : Math.round(gesture.origin)
    settle(target)
  }

  return <div className="rooms" onPointerDown={start} onPointerMove={move} onPointerUp={end}
    onPointerCancel={end} onLostPointerCapture={end}
    onClickCapture={event => {
      if (event.detail && moved.current) {
        event.preventDefault()
        event.stopPropagation()
        return
      }
      if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
      const link = (event.target as Element).closest('a')
      if (!link) return
      const index = Array.from(event.currentTarget.querySelectorAll('a')).indexOf(link)
      if (index !== centre.current || position.isAnimating()) {
        event.preventDefault()
        bringToCentre(index)
      }
    }}
    onKeyDown={event => {
      if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return
      event.preventDefault()
      const links = event.currentTarget.querySelectorAll('a')
      const index = Array.from(links).indexOf(event.target as HTMLAnchorElement)
      const next = wrap(index + (event.key === 'ArrowRight' ? 1 : -1))
      bringToCentre(next)
      links[next].focus({preventScroll:true})
    }}>
    {rooms.map((item, index) => <RecordPhoto key={item.id} index={index} position={position}/>)}
  </div>
}

type Swipe = {
  id:number, x:number, y:number, width:number, origin:number,
  axis:'x'|'y'|null, samples:{x:number,y:number,time:number}[]
}

type ViewerProps = { t:Text, index:number, shift:(step:number)=>void, close:()=>void }

export function InsideViewer({t,index,shift,close}:ViewerProps) {
  const root = useRef<HTMLDialogElement>(null)
  const viewer = useRef<HTMLDivElement>(null)
  const strip = useRef<HTMLDivElement>(null)
  const position = useMotionValue(index)
  const destination = useRef(index)
  const [activeSlot,setActiveSlot] = useState(index)
  const swipe = useRef<Swipe | null>(null)
  const activeIndex = wrap(activeSlot)
  const reduced = useReducedMotion()
  const x = useMotionValue(0)
  const y = useMotionValue(0)
  const scale = useMotionValue(1)
  const exit = useMotionValue(0)
  const veil = useTransform(exit,[0,.86],[1,0])
  const opacity = useTransform(exit,[.58,1],[1,0])
  const corners = useTransform(scale,[.82,1],[24,0])
  const crop = useMotionValue(0)
  const clipPath = useTransform(crop,progress=>{
    const dialog = root.current
    if (!dialog || !progress) return 'none'
    const w=dialog.clientWidth, h=dialog.clientHeight
    const radius=Math.min(w,h)/2
    return 'inset('+(h/2-radius)*progress+'px '+(w/2-radius)*progress+'px round '+radius*progress+'px)'
  })
  const grab = useRef<{x:number,y:number,scale:number} | null>(null)
  const closing = useRef(false)
  const dragged = useRef(false)
  useLayoutEffect(()=>{
    const previous = document.title
    document.title = 'Inside OGV'
    const dialog = root.current!
    dialog.showModal()
    // Keep initial focus off the full-height previous-photo button.
    viewer.current?.focus({preventScroll:true})
    return ()=>{
      dialog.close()
      for (const value of [x,y,scale,exit,crop,position]) value.stop()
      document.title = previous
    }
  },[x,y,scale,exit,crop,position])

  // Only the strip moves under the finger. Keep all five decoded photos mounted.
  useLayoutEffect(()=>{
    let nearest = Math.round(position.get())
    function draw(value:number) {
      strip.current!.style.transform = 'translate3d('+(-value*100)+'%,0,0)'
      const slot = Math.round(value)
      if (nearest!==slot) {
        nearest = slot
        setActiveSlot(slot)
      }
    }
    draw(position.get())
    return position.on('change',draw)
  },[position])

  function finishPull(cancelled:boolean) {
    const dialog = root.current!
    grab.current = null
    if (cancelled) {
      const spring = {type:'spring',stiffness:420,damping:38} as const
      for (const [value,target] of [[x,0],[y,0],[scale,1]] as const) {
        if (reduced) value.jump(target)
        else animate(value,target,spring)
      }
      return
    }
    closing.current = true
    if (reduced) return close()
    const thumb = document.querySelector('.rooms a[href="/inside/'+rooms[activeIndex].id+'"]')?.getBoundingClientRect()
    const width = dialog.clientWidth, height = dialog.clientHeight
    const target = thumb && thumb.top>=0 && thumb.bottom<=height && thumb.left>=0 && thumb.right<=width ? thumb : null
    const transition = {duration:.3,ease:[.23,.72,.24,1]} as const
    if (target) {
      animate(x,target.left+target.width/2-width/2,transition)
      animate(y,target.top+target.height/2-height/2,transition)
      animate(scale,target.width/Math.min(width,height),transition)
      animate(crop,1,transition)
    } else {
      animate(y,y.get()+height*.25,transition)
      animate(scale,.64,transition)
    }
    animate(exit,1,{duration:.3,onComplete:()=>{ if (root.current) close() }})
  }

  function settle(target:number, velocity=0) {
    position.stop()
    destination.current=target
    const distance = target-position.get()
    function commit() {
      const next = wrap(target)
      if (!closing.current && next!==index) shift(next-index)
    }
    if (reduced || Math.abs(distance)<.001) {
      position.jump(target)
      commit()
      return
    }
    // Match the release speed, without carrying the strip past its destination.
    const speed = Math.min(28*Math.abs(distance),Math.max(0,velocity*Math.sign(distance)))
    animate(position,target,{
      type:'spring', stiffness:784, damping:56, velocity:Math.sign(distance)*speed,
      restDelta:.001, restSpeed:.025, onComplete:commit
    })
  }

  function move(step:number) {
    settle(Math.round(position.get())+step)
  }

  function startSwipe(event:PointerEvent<HTMLDivElement>) {
    if (closing.current || !event.isPrimary || event.button!==0 || (window.visualViewport?.scale ?? 1)>1.01) return
    position.stop()
    dragged.current=false
    const {clientX:x,clientY:y,timeStamp:time} = event
    swipe.current={id:event.pointerId,x,y,width:event.currentTarget.clientWidth,
      origin:position.get(),axis:null,samples:[{x,y,time}]}
    const target = (event.target as Element).closest('button') ?? event.currentTarget
    target.setPointerCapture(event.pointerId)
  }

  function trackSwipe(event:PointerEvent<HTMLDivElement>) {
    const drag=swipe.current
    if (!drag || drag.id!==event.pointerId || closing.current) return
    const dx=event.clientX-drag.x, dy=event.clientY-drag.y
    if (!drag.axis) {
      if (Math.max(Math.abs(dx),Math.abs(dy))<3) return
      dragged.current=true
      drag.axis=Math.abs(dx)>=Math.abs(dy) ? 'x' : 'y'
      if (drag.axis==='y') {
        if (drag.origin!==Math.round(drag.origin)) settle(Math.round(drag.origin))
        x.stop()
        y.stop()
        scale.stop()
        const dialog=root.current!
        grab.current={
          x:(drag.x-dialog.clientWidth/2-x.get())/scale.get(),
          y:(drag.y-dialog.clientHeight/2-y.get())/scale.get(),
          scale:scale.get()
        }
      }
    }
    const samples=drag.samples
    samples.push({x:event.clientX,y:event.clientY,time:event.timeStamp})
    while (samples.length>2 && event.timeStamp-samples[1].time>70) samples.shift()
    if (drag.axis==='x') {
      position.set(drag.origin-dx/drag.width)
      return
    }
    const anchor=grab.current!
    const dialog=root.current!
    const size=reduced ? 1 : Math.min(1,Math.max(.68,anchor.scale-dy/dialog.clientHeight*.88))
    scale.set(size)
    x.set(event.clientX-dialog.clientWidth/2-anchor.x*size)
    y.set(event.clientY-dialog.clientHeight/2-anchor.y*size)
  }

  function endSwipe(event:PointerEvent<HTMLDivElement>) {
    const drag=swipe.current
    if (!drag || drag.id!==event.pointerId || closing.current) return
    const cancelled=event.type!=='pointerup' || (window.visualViewport?.scale ?? 1)>1.01
    if (!cancelled) trackSwipe(event)
    swipe.current=null
    const sample=drag.samples[0]
    const seconds=Math.max(8,event.timeStamp-sample.time)/1000
    if (drag.axis==='y') {
      const dy=event.clientY-drag.y
      const vy=(event.clientY-sample.y)/seconds
      const dismiss=vy > -350 && (dy>90 || (dy>45 && vy>650))
      finishPull(cancelled || !dismiss)
      return
    }
    const from=Math.round(drag.origin)
    if (cancelled || !drag.axis) {
      if (position.get()!==from || wrap(from)!==index) settle(from)
      return
    }
    // A second flick should not have to cover the unfinished part of the first.
    const velocity=(sample.x-event.clientX)/seconds/drag.width
    const travel=position.get()-drag.origin
    const projected=travel+velocity*.18
    const flick=Math.abs(velocity)>1 && Math.abs(travel)>.035 && velocity*travel>0
    const step=flick ? Math.sign(velocity) : Math.max(-1,Math.min(1,Math.round(projected)))
    const continuing=flick && step*(destination.current-from)>0 && Math.abs(destination.current-drag.origin)<.75
    settle((continuing ? destination.current : from)+step,velocity)
  }

  return <dialog className="inside-overlay" ref={root} aria-label="Inside OGV"
    onCancel={e=>{e.preventDefault(); if (!closing.current) close()}}
    onKeyDown={e=>{
      if (e.key==='ArrowLeft' || e.key==='ArrowRight') {
        e.preventDefault()
        move(e.key==='ArrowLeft' ? -1 : 1)
      }
    }}>
    <motion.div className="inside-veil" style={{opacity:veil}}/>
    <motion.div className="inside-viewer" ref={viewer} tabIndex={-1} style={{x,y,scale,opacity,clipPath,borderRadius:corners}}>
      <motion.div className="inside-stage"
        initial={reduced ? false : {opacity:0,scale:.98}} animate={{opacity:1,scale:1}}
        transition={{duration:.25}}
        onPointerDown={startSwipe} onPointerMove={trackSwipe}
        onPointerUp={endSwipe} onPointerCancel={endSwipe} onLostPointerCapture={endSwipe}
        onClickCapture={e=>{ if (e.detail && dragged.current) e.stopPropagation() }}>
        <div className="inside-strip" ref={strip}>
          {rooms.map((photo,i)=>{
            // Reposition only the offscreen photo that wraps around the far end.
            const slot=i+Math.round((activeSlot-i)/count)*count
            const src='/art/'+photo.image
            return <div className="inside-frame" key={photo.id} style={{left:slot*100+'%'}} aria-hidden={i!==activeIndex}>
              <img className="inside-light" src={src} alt="" draggable={false}/>
              <ContentImage className="inside-photo" src={src} alt={photo.title} draggable={false}/>
            </div>
          })}
        </div>
        <button className="inside-prev" onClick={()=>move(-1)} aria-label={t('이전 사진','Previous photo')}>
          <ChevronLeft size={28}/>
        </button>
        <button className="inside-next" onClick={()=>move(1)} aria-label={t('다음 사진','Next photo')}>
          <ChevronRight size={28}/>
        </button>
      </motion.div>
      <button className="inside-back" onClick={close} aria-label={t('뒤로','Back')}>
        <ChevronLeft size={27} strokeWidth={1.8}/>
      </button>
      <div className="inside-progress" role="status" aria-label={rooms[activeIndex].title+' '+(activeIndex+1)+' / '+count}>
        {rooms.map((photo,i)=><span key={photo.id} aria-current={activeIndex===i}/>)}
      </div>
    </motion.div>
  </dialog>
}
