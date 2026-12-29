import { createRoot } from 'react-dom/client'
import { MotionConfig } from 'motion/react'
import 'pretendard/dist/web/variable/pretendardvariable-dynamic-subset.css'
import '@fontsource/barlow-condensed/latin-500.css'
import '@fontsource/barlow-condensed/latin-600.css'
import '@fontsource-variable/space-grotesk/index.css'
import './style.css'
import { RouterProvider } from 'react-router/dom'
import { router } from './App'

createRoot(document.getElementById('root')!).render(<MotionConfig reducedMotion="user"><RouterProvider router={router}/></MotionConfig>)

// Keep the development server and hot reload free of service workers.
if (import.meta.env.PROD && window.isSecureContext && 'serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').catch(error => {
    console.warn('OGV 서비스 워커 등록 실패', error)
  })
}
