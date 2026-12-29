import type { Text } from './events'
import './footer.css'

const registration = '522-86-03011'
const lookup = 'https://www.ftc.go.kr/bizCommPop.do?wrkr_no=' + registration.replaceAll('-', '')

export function Footer({ t }: { t: Text }) {
  return <footer className="site-footer">
    <nav aria-label={t('약관 및 사업자 정보', 'Policies and business information')}>
      <a href="https://orgasmvalley.com/?mode=policy" target="_blank" rel="noreferrer">
        {t('이용약관', 'Terms')}
      </a>
      <a className="privacy" href="https://orgasmvalley.com/?mode=privacy" target="_blank" rel="noreferrer">
        {t('개인정보처리방침', 'Privacy Policy')}
      </a>
      <a href={lookup} target="_blank" rel="noreferrer">{t('사업자정보확인', 'Business Info')}</a>
    </nav>
    <p>{t('(주) 오알지에스브이엘', 'ORGSVL INC.')} · {t('대표 이준기', 'CEO Lee Jun-ki')}</p>
    <p className="registration">
      <span>{t('사업자번호', 'Business ID')} {registration}</span>
      <span>{t('통신판매', 'Sales ID')} 2023-서울강남-02970</span>
    </p>
    <address>
      <a href="tel:+827088334705">070-8833-4705</a>
      <a href="mailto:orgasmvalleyseoul@gmail.com">orgasmvalleyseoul@gmail.com</a>
    </address>
    <small lang="en">© {new Date().getFullYear()} ORGASM VALLEY</small>
  </footer>
}
