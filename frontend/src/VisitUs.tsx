import { ArrowUpRight, MapPin } from 'lucide-react'
import type { Text } from './events'
import './visit-us.css'

const street = '서울 강남구 도산대로51길 36'
const destination = encodeURIComponent(street)
const naver = 'https://map.naver.com/p/search/' + destination
const directions = 'https://www.google.com/maps/dir/?api=1&destination=' + destination

export function VisitUs({ t }: { t: Text }) {
  return <section className="visit-us" aria-labelledby="visit-title">
    <h2 id="visit-title" lang="en">VISIT US</h2>
    <strong lang="en">ORGASM VALLEY</strong>
    <address>{t(street + ' 지하 1층', 'B1, 36 Dosan-daero 51-gil, Gangnam-gu, Seoul')}</address>
    <dl lang="en">
      <dt>SUN – THU</dt><dd>21:00 – 04:00</dd>
      <dt>FRI – SAT</dt><dd>21:00 – 05:00</dd>
    </dl>
    <a className="directions" href={directions} target="_blank" rel="noreferrer" lang="en">
      Get Directions <ArrowUpRight size={15} aria-hidden="true"/>
    </a>
    <div className="visit-links">
      <a href={naver} target="_blank" rel="noreferrer" aria-label={t('네이버 지도', 'Naver Map')}>
        <MapPin size={21} strokeWidth={1.7} aria-hidden="true"/>
      </a>
      <a href="https://www.instagram.com/orgasmvalley/" target="_blank" rel="noreferrer">
        <img src="/icons/instagram.webp" width="20" height="20" alt="Instagram"/>
      </a>
      <a href="https://pf.kakao.com/_qxfCkG" target="_blank" rel="noreferrer"
        aria-label={t('카카오톡 채널', 'KakaoTalk Channel')}>
        <svg width="23" height="23" viewBox="0 0 24 24" aria-hidden="true">
          <path fill="currentColor" d="M12 2C6 2 1 6 1 11c0 3 2 5.7 5.2 7.4L5.1 22l5.1-2.3 1.8.1C18 19.8 23 16 23 11S18 2 12 2Z"/>
          <text x="12" y="14.5" textAnchor="middle" fontFamily="Arial,sans-serif" fontSize="10.5" fontWeight="bold">Ch</text>
        </svg>
      </a>
    </div>
  </section>
}
