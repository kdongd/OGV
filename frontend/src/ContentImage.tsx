import { useState, type ComponentProps } from 'react'
import { motion } from 'motion/react'
import './loading.css'

type ImageProps = ComponentProps<'img'> & { src: string, fallbackSrc?: string }

// Keep the original image box, including its aspect ratio and any gesture handlers.
export function ContentImage({ src, fallbackSrc, onError, ...props }: ImageProps) {
  const [finished, setFinished] = useState<string>()
  const [failed, setFailed] = useState<string>()
  const source = failed === src && fallbackSrc ? fallbackSrc : src
  return <img {...props} src={source} aria-busy={finished !== source}
    onLoad={() => setFinished(source)}
    onError={event => {
      if (fallbackSrc && source !== fallbackSrc) {
        setFailed(src)
        return
      }
      setFinished(source)
      onError?.(event)
    }}/>
}

export const MotionImage = motion.create(ContentImage)
