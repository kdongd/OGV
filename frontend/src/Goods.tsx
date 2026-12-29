import { ArrowUpRight } from 'lucide-react'
import './goods.css'

const store = 'https://orgasmvalley.com'
// Outline and framing use the original shop photo coordinates, including the tote handle opening.
const products = [
  {
    id: 23, name: 'Shopper Tote Bag', photo: 'shopper-tote', frame: '54 44 642 642',
    outline: 'M178 349L284 348Q283 202 329 106Q339 98 380 105L407 104Q442 118 460 347L573 345L573 621L179 625Z M314 347L435 347Q417 183 398 136L348 134Q323 205 314 347Z',
  },
  {
    id: 14, name: 'Ball Cap', photo: 'ball-cap', frame: '59 64 625 625',
    outline: 'M169 488Q177 454 237 414Q235 356 287 282Q332 238 429 237Q440 225 453 236Q544 245 560 340Q565 398 534 443L468 447Q430 522 350 515L283 466Q245 425 183 492Z',
  },
  {
    id: 15, name: 'Rain Coat', photo: 'rain-coat', frame: '53 42 650 650',
    outline: 'M177 341L331 193Q321 141 374 111Q421 113 434 183L591 327L549 394L582 463L564 604L532 597L513 625L472 614L340 601L247 625L195 594L209 570L188 568L207 503L190 406L209 386Z',
  },
  {
    id: 21, name: 'Graphic Artwork T-Shirt', photo: 'graphic-tee', frame: '26 2 698 698',
    outline: 'M93 317L229 146L311 111Q371 145 436 111L521 146L657 319L583 398L542 369L549 591L202 592L207 369L167 397Z',
  },
  {
    id: 10, name: 'Logo T-Shirt', photo: 'logo-tee', frame: '55 60 640 640',
    outline: 'M109 307L217 240L328 198Q368 227 415 197L543 241L641 286L605 378L532 354L539 581Q408 589 219 581L218 355L155 384Z',
  },
  {
    id: 20, name: 'Graphic Artwork Sweatshirt', photo: 'sweatshirt', frame: '27 3 696 696',
    outline: 'M117 557Q126 462 231 138Q241 107 321 87Q375 106 428 87Q506 99 520 139Q626 452 635 553L633 602L590 617L524 510L503 581Q375 565 248 581L228 510L161 615L117 601Z',
  },
]

export function Goods() {
  return <section className="goods" lang="en" aria-labelledby="goods-title">
    <div className="heading">
      <h2 id="goods-title">GOODS</h2>
      <a href={store + '/shop'} target="_blank" rel="noopener noreferrer">
        Shop All <ArrowUpRight size={15}/>
      </a>
    </div>
    <div className="goods-strip">
      {products.map(product => (
        <a key={product.id} href={store + '/shop_view/?idx=' + product.id}
          target="_blank" rel="noopener noreferrer">
          <svg className="goods-photo" viewBox={product.frame} aria-hidden="true">
            <clipPath id={'cut-' + product.id}>
              <path d={product.outline} clipRule="evenodd"/>
            </clipPath>
            <path d={product.outline} fill="none" stroke="#f4efe6" strokeWidth="24" strokeLinejoin="round"/>
            <image href={'/goods/' + product.photo + '.webp'} width="750" height="750"
              preserveAspectRatio="xMinYMin meet" clipPath={'url(#cut-' + product.id + ')'}/>
          </svg>
          <span>OGVCS</span>
          {product.name}
        </a>
      ))}
    </div>
  </section>
}
