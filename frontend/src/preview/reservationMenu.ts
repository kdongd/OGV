import type { MenuOption } from '../reservationData'

// The three menu boards displayed on the booking page. Shared prices apply to
// every item in a bracket. Only the current sale price counts toward the minimum.
type Entry = [id:number, nameKo:string, nameEn:string, price:number, detailKo?:string, detailEn?:string]
const sets:Entry[] = [
  [101,'Set A','Set A',300000,'샹동 브뤼 2+1','Chandon Brut 2+1'],
  [102,'Set B','Set B',300000,'하드보틀 1 + 스파클링 와인 1','Hard bottle 1 + sparkling wine 1'],
  [103,'Set C','Set C',500000,'오페라 프리마 브뤼 6+1','Opera Prima Brut 6+1'],
  [104,'Set D','Set D',500000,'프리미엄 하드보틀 1 + 모엣샹동 NIR 1','Premium hard bottle 1 + Moët Chandon N.I.R 1'],
  [105,'Set E','Set E',800000,'프리미엄 하드보틀 1 + 모엣샹동 NIR 2 + 스파클링 와인 2','Premium hard bottle 1 + Moët Chandon N.I.R 2 + sparkling wine 2'],
]
const champagne:Entry[] = [
  [201,'오페라 프리마 브뤼','Opera Prima Brut',100000],
  [202,'샹동 브뤼','Chandon Brut',150000],
  [203,'샹동 가든 스프리츠','Chandon Garden Spritz',150000],
  [204,'모엣샹동 브뤼','Moët Chandon Brut',200000],
  [205,'모엣샹동 NIR','Moët Chandon N.I.R',250000],
  [206,'돔 페리뇽 루미너스','Dom Perignon Luminous',850000],
  [207,'아르망 드 브리냑','Armand De Brignac',1500000],
]
const bottles:Entry[] = [
  [301,'호세 쿠엘보','Jose Cuervo',200000],
  [302,'봄베이 사파이어','Bombay Sapphire',200000],
  [303,'예거마이스터','Jagermeister',200000],
  [304,'잭 다니엘','Jack Daniel’s',200000],
  [305,'잭 다니엘 허니','Jack Daniel’s Honey',200000],
  [306,'잭 다니엘 애플','Jack Daniel’s Apple',200000],
  [307,'제임슨','Jameson',200000],
  [308,'짐빔','Jim Beam',200000],
  [309,'조니워커 블랙 루비','Johnnie Walker Black Ruby',300000],
  [310,'그레이 구스','Grey Goose',300000],
  [311,'탱커레이 넘버 텐','Tanqueray No.Ten',300000],
  [312,'패트론 실버','Patron Silver',300000],
  [313,'메이커스 마크','Maker’s Mark',300000],
  [314,'헨드릭스 진','Hendricks Gin',300000],
  [315,'돈 훌리오 1942','Don Julio 1942',800000],
  [316,'클라세 아줄','Classe Azul',800000],
]
const whisky:Entry[] = [
  [401,'발베니 12년','Balvenie 12y',350000],
  [402,'글렌피딕 12년','Glenfiddich 12y',350000],
  [403,'발베니 14년','Balvenie 14y',550000],
  [404,'조니워커 블루 라벨','Johnnie Walker Blue Label',900000],
]
const vip:Entry[] = [
  [501,'VIP A Set','VIP A Set',1000000,'모엣샹동 브뤼 5+1','Moët Chandon Brut 5+1'],
  [502,'VIP B Set','VIP B Set',2000000,'돔 페리뇽 루미너스 3','Dom Perignon Luminous 3'],
  [503,'VIP C Set','VIP C Set',3000000,'아르망 드 브리냑 1 + 돔 페리뇽 루미너스 2 + 모엣샹동 NIR 2','Armand De Brignac 1 + Dom Perignon Luminous 2 + Moët Chandon N.I.R 2'],
]

const premiumItems=new Set([104,105,206,207,315,316,403,404,501,502,503])

// Only the two groups marked "SET Available" on the hard bottles sheet.
const setTiers:Partial<Record<number,'hard'|'premium'>> = {102:'hard',104:'premium',105:'premium'}
const includedBottles = {
  hard:[301,302,303,304,305,306,307,308],
  premium:[309,310,311,312,313,314]
}

export function reservationMenu(english:boolean):MenuOption[] {
  function bottleChoice(id:number) {
    const tier=setTiers[id]
    if (!tier) return
    const options=bottles.filter(([id])=>includedBottles[tier].includes(id))
      .map(([menuId,ko,en])=>({menuId,name:english ? en : ko}))
    return {tier,options}
  }
  return Object.entries({sets,champagne,bottles,whisky,vip}).flatMap(([section, entries])=>
    entries.map(([menuId,nameKo,nameEn,priceKrw,detailKo,detailEn])=>({
      menuId, name:english ? nameEn : nameKo, priceKrw, section, detail:english ? detailEn : detailKo,
      category:'ALCOHOL', availability:'ON_SALE', bottleChoice:bottleChoice(menuId),
      accent:menuId===102 ? 'popular' : premiumItems.has(menuId) ? 'premium' : undefined
    })))
}
