import { ArrowUpRight } from 'lucide-react'
import { useState } from 'react'
import type { Text } from './events'
import { ContentImage } from './ContentImage'
import './bar-menu.css'

export const menuUrl = 'https://orgasmvalley.com/menu'

// Public menu sheets in the order published at menuUrl.
export const sheets = [
  ['7572a57aa60d0', '퀵 메뉴', 'Quick menu'],
  ['fab814f7cdf3e', '세트 메뉴', 'Sets'],
  ['cdbb451613302', '칵테일', 'Cocktails'],
  ['a7aaafd25f1fe', '맥주, 논알코올, 샷', 'Beer, non-alcoholic drinks and shots'],
  ['6d6554fa39cba', '샷 세트, 푸드', 'Shot sets and food'],
  ['afea5c800da55', '샴페인, 보틀', 'Champagne and bottles'],
  ['0a37ee8fc6224', '위스키, VIP 세트', 'Whisky and VIP sets'],
] as const

export const sheetImage = (id:string) => 'https://cdn.imweb.me/thumbnail/20260611/' + id + '.jpg'

export function DrinkList({ t }: { t: Text }) {
  const [failed, setFailed] = useState<string[]>([])
  return <div className="drink-list">
    <a href={menuUrl} target="_blank" rel="noopener noreferrer">
      {t('공식 메뉴판 보기', 'View official menu')} <ArrowUpRight size={15}/>
    </a>
    {sheets.map(([id, ko, en], i) => failed.includes(id)
      ? <a key={id} href={menuUrl} target="_blank" rel="noopener noreferrer">
          {t(ko + ' · 공식 메뉴판에서 보기', en + ' · View on official menu')} <ArrowUpRight size={15}/>
        </a>
      : <ContentImage key={id}
        src={sheetImage(id)}
        width="1000" height="2184" loading={i === 0 ? 'eager' : 'lazy'}
        alt={t(ko, en)} onError={() => setFailed(current => [...current, id])}/>)}
  </div>
}

export function BarMenu() {
  return <section className="bar-menu" lang="en" aria-labelledby="bar-menu-title">
    <div className="heading">
      <h2 id="bar-menu-title">MENU</h2>
      <a href={menuUrl} target="_blank" rel="noopener noreferrer">
        Full Menu <ArrowUpRight size={15}/>
      </a>
    </div>
    <a className="bar-feature" href={menuUrl} target="_blank" rel="noopener noreferrer">
      <ContentImage src="/art/ogv-orgasm.jpg" width="1440" height="1800" loading="lazy" alt=""
        draggable={false}/>
      <div className="bar-copy">
        <span>Signature Cocktail</span>
        <strong>Orgasm
          <svg viewBox="0 0 192 15" aria-hidden="true">
            <path d="M1 13Q78 -6 191 6Q85 1 1 14Z" fill="currentColor"/>
          </svg>
        </strong>
      </div>
    </a>
  </section>
}
