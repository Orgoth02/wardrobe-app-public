/* Rule-based stylist: color theory, dress codes and seasons. No network, no DOM. */
(function(root){
/* Hue on the color wheel. Colors not listed here are neutrals and go with anything. */
const HUE={Burgundy:345,Maroon:0,Red:357,Coral:9,Pink:343,"Hot pink":333,Rust:20,Orange:27,Mustard:44,Gold:46,Yellow:51,Olive:62,Sage:95,Green:135,"Forest green":146,Mint:148,Teal:184,Turquoise:178,"Light blue":211,Blue:217,"Royal blue":227,Lavender:258,Purple:279,Plum:312};
const MUTED=["Burgundy","Maroon","Pink","Rust","Mustard","Olive","Sage","Forest green","Mint","Light blue","Lavender","Plum"];
const EARTH=["Rust","Mustard","Olive","Sage","Forest green","Brown","Dark brown","Tan","Camel","Beige","Cream"];
const LIGHT=["White","Cream","Beige","Light gray","Silver","Light blue","Mint","Yellow","Lavender","Pink","Tan"];
const DARK=["Black","Charcoal","Navy","Dark brown","Burgundy","Maroon","Forest green","Plum"];
const apart=(a,b)=>{const d=Math.abs(a-b)%360;return d>180?360-d:d};
const list=a=>a.length<2?a.join(""):a.slice(0,-1).join(", ")+" and "+a[a.length-1];
const PATTERN=/strip|plaid|floral|camo|tie.?dye|polka|splatter|flannel|animal print|paisley/i;
const patterned=p=>p.color==="Multi"||PATTERN.test((p.name||"")+" "+(p.type||""));
const main=p=>p.cat!=="Accessory"&&p.cat!=="Shoes";

/* score: higher is better, below 0 is a clash. why: one plain sentence. */
function color(pieces){
  const cols=pieces.map(p=>p.color).filter(Boolean),hues=[...new Set(cols.filter(c=>c in HUE))];
  const neutrals=[...new Set(cols.filter(c=>!(c in HUE)&&c!=="Multi"))];
  let score,why;
  if(!hues.length){score=3;why=neutrals.length===1?"All "+neutrals[0].toLowerCase()+", a one-color look":neutrals.length?"Neutrals only ("+list(neutrals).toLowerCase()+")":"Simple colors"}
  else if(hues.length===1){score=4.5;why=neutrals.length?hues[0]+" is the one accent on "+list(neutrals).toLowerCase():"One color head to toe"}
  else{
    const gaps=[];hues.forEach((a,i)=>hues.slice(i+1).forEach(b=>gaps.push(apart(HUE[a],HUE[b]))));
    const max=Math.max(...gaps),min=Math.min(...gaps),names=list(hues),soft=hues.filter(c=>MUTED.includes(c)).length;
    if(max<=18){score=3.5;why="Tonal: shades of one color ("+names.toLowerCase()+")"}
    else if(max<=62){score=3;why=names+" sit side by side on the color wheel (analogous)"}
    else if(hues.length===2&&min>=145){score=2+Math.min(soft,1);why=names+" are opposites on the color wheel (complementary)"}
    else if(hues.length===3&&min>=95){score=soft>=2?1:-1;why=names+" are evenly spaced on the color wheel (triadic)"}
    else if(hues.every(c=>EARTH.includes(c))){score=2.5;why="Earth tones ("+names.toLowerCase()+")"}
    else if(soft===hues.length){score=.5;why="Soft "+names.toLowerCase()+" together"}
    else{score=-4;why=names+" clash"}
    if(hues.length>3)score-=4;
  }
  const loud=pieces.filter(patterned).length;
  if(loud>1)score-=3*(loud-1);
  if(loud===1&&hues.filter(c=>!MUTED.includes(c)).length>1)score-=2;
  /* light against dark between the main pieces keeps an outfit from looking flat */
  const big=pieces.filter(main).map(p=>p.color);
  if(big.some(c=>LIGHT.includes(c))&&big.some(c=>DARK.includes(c)))score+=1;
  /* leather goods read best when they match */
  const belt=pieces.find(p=>p.type==="Belt"),shoe=pieces.find(p=>p.cat==="Shoes");
  if(belt&&shoe){const brown=c=>["Brown","Dark brown","Tan","Camel"].includes(c);
    if(belt.color===shoe.color||(brown(belt.color)&&brown(shoe.color)))score+=1;
    else if((belt.color==="Black"&&brown(shoe.color))||(shoe.color==="Black"&&brown(belt.color)))score-=1.5}
  return {score,why};
}

/* How dressed up each type is: 1 gym or couch, 3 smart casual, 5 black tie. */
const LEVEL={"T-shirt":2,"Long-sleeve T-shirt":2,"Tank top":1.5,"Crop top":2,"Polo shirt":3,"Button-up shirt":3.5,"Flannel shirt":2.3,"Blouse":3.5,"Sweater":3,"Turtleneck":3.3,"Sweater vest":3.3,"Hoodie":1.5,"Sweatshirt":1.7,"Sports jersey":1.3,
"Cardigan":3,"Zip-up hoodie":1.5,"Bomber jacket":2.5,"Denim jacket":2.3,"Leather jacket":2.7,"Puffer jacket":2.2,"Puffer vest":2.3,"Windbreaker":1.7,"Fleece jacket":1.8,"Varsity jacket":2,"Blazer":4,"Trench coat":4,"Wool coat":4,"Parka":2.3,"Rain jacket":2,
"Jeans":2.3,"Chinos":3.2,"Dress pants":4.3,"Cargo pants":2,"Sweatpants":1,"Leggings":1.4,"Shorts":2,"Denim shorts":1.9,"Athletic shorts":1,"Mini skirt":2.7,"Midi skirt":3.2,"Maxi skirt":2.8,
"Casual dress":2.8,"Cocktail dress":4.3,"Maxi dress":3,"Sundress":2.5,"Formal gown":5,"Jumpsuit":3,"Romper":2.2,"Overalls":1.9,"Suit":4.8,
"Sneakers":2.2,"Running shoes":1.2,"High-top sneakers":2,"Ankle boots":3,"Tall boots":3,"Work boots":2,"Loafers":3.8,"Dress shoes":4.7,"High heels":4.3,"Flats":3,"Sandals":2,"Flip-flops":1,"Slippers":.5,
"Baseball cap":1.6,"Beanie":1.7,"Sun hat":2,"Scarf":3,"Belt":3,"Necktie":4.5,"Sunglasses":2.5,"Watch":3,"Necklace":3,"Earrings":3,"Bracelet":2.8,"Ring":3,"Backpack":1.8,"Handbag":3.2,"Tote bag":2.5,"Gloves":2.7,"Socks":2};

/* Each style: [lowest level, highest level, signature types, signature colors]. */
const S=(lo,hi,types,colors="")=>({lo,hi,types:types.split("|"),colors:colors?colors.split("|"):[]});
const LOOK={
"Smart casual":S(2.3,4,"Polo shirt|Button-up shirt|Sweater|Chinos|Jeans|Loafers|Blazer|Sneakers|Watch","Navy|White|Tan|Gray|Denim"),
"Business":S(3,4.8,"Button-up shirt|Blouse|Dress pants|Chinos|Blazer|Suit|Dress shoes|Loafers|Belt|Necktie|Midi skirt|Watch|High heels|Flats","Navy|Charcoal|White|Gray|Black|Light blue"),
"Formal":S(4,5,"Suit|Formal gown|Cocktail dress|Dress pants|Button-up shirt|Dress shoes|High heels|Necktie|Blazer|Wool coat","Black|Navy|Charcoal|White|Burgundy"),
"Preppy":S(2.2,4,"Polo shirt|Button-up shirt|Sweater vest|Sweater|Chinos|Shorts|Loafers|Cardigan|Belt|Midi skirt|Mini skirt","Navy|White|Light blue|Forest green|Red|Pink|Tan"),
"Old money":S(2.8,4.5,"Polo shirt|Button-up shirt|Sweater|Sweater vest|Turtleneck|Chinos|Dress pants|Loafers|Blazer|Trench coat|Wool coat|Watch","Cream|Camel|Navy|White|Beige|Forest green|Burgundy|Tan"),
"Minimalist":S(1.8,4.2,"T-shirt|Turtleneck|Sweater|Jeans|Dress pants|Sneakers|Wool coat|Tote bag","Black|White|Gray|Charcoal|Beige|Cream"),
"Date night":S(2.5,4.6,"Button-up shirt|Blouse|Turtleneck|Jeans|Chinos|Cocktail dress|Leather jacket|Ankle boots|High heels|Loafers|Mini skirt","Black|Burgundy|Red|Navy|White"),
"Party":S(2,4.5,"Crop top|Cocktail dress|Mini skirt|High heels|Ankle boots|Leather jacket|Button-up shirt|Jumpsuit|Romper|Earrings|Necklace","Black|Red|Gold|Silver|Hot pink|Royal blue"),
"Casual":S(1.4,3.3,"T-shirt|Long-sleeve T-shirt|Polo shirt|Jeans|Chinos|Shorts|Denim shorts|Sneakers|Hoodie|Sweatshirt|Denim jacket|Casual dress"),
"Streetwear":S(1,2.8,"Hoodie|Sweatshirt|T-shirt|Sports jersey|Cargo pants|Jeans|Sweatpants|High-top sneakers|Sneakers|Bomber jacket|Varsity jacket|Puffer jacket|Beanie|Baseball cap","Black|White|Gray|Olive"),
"Vintage":S(1.6,3.5,"Sweater|Flannel shirt|Denim jacket|Jeans|Cardigan|Loafers|Sweater vest|Midi skirt","Mustard|Rust|Cream|Brown|Burgundy|Olive|Denim"),
"Y2K":S(1.4,3.2,"Crop top|Tank top|Mini skirt|Cargo pants|Jeans|Tall boots|Sunglasses|Zip-up hoodie","Hot pink|Pink|Silver|Lavender|Turquoise|Light blue|Denim"),
"Boho":S(1.6,3.4,"Blouse|Maxi skirt|Maxi dress|Sundress|Sandals|Cardigan|Sun hat|Necklace","Rust|Mustard|Sage|Cream|Tan|Brown|Teal"),
"Grunge":S(1.4,3,"Flannel shirt|T-shirt|Jeans|Work boots|Ankle boots|Leather jacket|Beanie|Denim jacket","Black|Charcoal|Maroon|Olive|Forest green"),
"Punk":S(1.4,3.2,"T-shirt|Tank top|Leather jacket|Jeans|Work boots|Tall boots|Belt","Black|Red|White"),
"Goth":S(1.6,4.5,"T-shirt|Turtleneck|Blouse|Maxi skirt|Tall boots|Ankle boots|Leather jacket|Maxi dress|Necklace|Ring","Black|Charcoal|Plum|Burgundy"),
"Western":S(1.8,3.6,"Flannel shirt|Button-up shirt|Jeans|Tall boots|Ankle boots|Denim jacket|Belt","Denim|Brown|Tan|Camel|Rust|White"),
"Skater":S(1.2,2.6,"T-shirt|Long-sleeve T-shirt|Hoodie|Jeans|Cargo pants|Shorts|Sneakers|High-top sneakers|Beanie|Flannel shirt","Black|Gray|White"),
"Beach":S(1,2.6,"Tank top|T-shirt|Shorts|Denim shorts|Sundress|Romper|Sandals|Flip-flops|Sun hat|Sunglasses|Tote bag","White|Light blue|Turquoise|Coral|Yellow|Tan|Mint"),
"Outdoor":S(1.2,2.8,"Fleece jacket|Flannel shirt|Windbreaker|Parka|Rain jacket|Puffer vest|Cargo pants|Work boots|Beanie|Backpack","Olive|Forest green|Rust|Tan|Navy|Charcoal"),
"Workwear":S(1.7,3,"Flannel shirt|T-shirt|Overalls|Jeans|Cargo pants|Work boots|Denim jacket|Beanie","Tan|Brown|Camel|Olive|Denim|Navy"),
"Sport":S(1,2.2,"Sports jersey|Athletic shorts|Leggings|Tank top|T-shirt|Running shoes|Sweatpants|Windbreaker|Baseball cap|Backpack|Socks"),
"Athleisure":S(1,2.4,"Hoodie|Zip-up hoodie|Sweatshirt|Sweatpants|Leggings|Sneakers|Running shoes|T-shirt|Baseball cap","Black|Gray|White|Navy"),
"Lounge":S(.5,1.6,"Sweatpants|Sweatshirt|Hoodie|T-shirt|Tank top|Leggings|Slippers|Socks|Athletic shorts")};

const level=p=>LEVEL[p.type]??2.5;
/* Can this piece be worn for this style at all? Something you tagged yourself always can. */
function suits(p,style){
  const l=LOOK[style];if(!l||p.style===style)return true;
  const v=level(p),slack=p.cat==="Accessory"?1:.6;
  return l.types.includes(p.type)?v>=l.lo-1&&v<=l.hi+1:v>=l.lo-slack&&v<=l.hi+slack;
}
function styleScore(pieces,style){
  const core=pieces.filter(p=>p.cat!=="Accessory"),levels=core.map(level);
  const spread=levels.length?Math.max(...levels)-Math.min(...levels):0;
  let score=-Math.max(0,spread-1.3)*3.5,hits=0;
  const l=LOOK[style];
  if(l){let sum=0;for(const p of pieces){if(p.style===style||l.types.includes(p.type)){sum+=1.2;hits++}if(l.colors.includes(p.color))sum+=.6}score+=sum*3/pieces.length}
  const avg=levels.reduce((a,b)=>a+b,0)/(levels.length||1);
  const vibe=avg>=4?"Dressed up":avg>=2.8?"Smart casual":avg>=1.7?"Casual":"Sporty and relaxed";
  return {score,spread,why:l?(hits>1?"Built on "+style.toLowerCase()+" staples":"Works for "+style.toLowerCase()):vibe};
}

const WARM=["Tank top","Crop top","Shorts","Denim shorts","Athletic shorts","Sandals","Flip-flops","Sundress","Romper","Sun hat"];
const COLD=["Sweater","Turtleneck","Puffer jacket","Puffer vest","Parka","Wool coat","Beanie","Scarf","Gloves","Fleece jacket","Tall boots"];
const season=p=>p.season&&p.season!=="Any"?p.season:WARM.includes(p.type)?"Warm":COLD.includes(p.type)?"Cold":"Any";
const clash=(a,b)=>{const x=season(a),y=season(b);return x!=="Any"&&y!=="Any"&&x!==y};
const inSeason=(p,want)=>want==="Any"||season(p)==="Any"||season(p)===want;

/* Some accessories only make sense with certain pieces. */
const NEEDS={Belt:["Jeans","Chinos","Dress pants","Cargo pants","Shorts","Denim shorts"],Necktie:["Button-up shirt","Suit"]};
const wearable=pieces=>pieces.every(p=>!NEEDS[p.type]||pieces.some(o=>NEEDS[p.type].includes(o.type)));

/* Color and style together. ok is false for outfits that should never be suggested. */
function judge(pieces,style="Any"){
  const c=color(pieces),s=styleScore(pieces,style);
  return {score:c.score+s.score,ok:c.score>=0&&s.spread<=2.4&&wearable(pieces)&&!pieces.some((a,i)=>pieces.slice(i+1).some(b=>clash(a,b))),why:c.why+". "+s.why+"."};
}

/* What the user liked and disliked, as a nudge per color pair and type pair. */
const pairs=(values)=>values.flatMap((a,i)=>values.slice(i+1).map(b=>[a,b].sort().join("+")));
const idKey=ids=>[...ids].sort().join();
function taste(ratings){
  const color={},type={},banned=new Set();
  for(const r of ratings){
    for(const k of pairs(r.colors||[]))color[k]=(color[k]||0)+r.vote;
    for(const k of pairs(r.types||[]))type[k]=(type[k]||0)+r.vote;
    if(r.vote<0)banned.add(idKey(r.items||[]));
  }
  return {color,type,banned};
}
function liking(pieces,t){
  /* starred pieces get picked more often */
  const starred=Math.min(2,pieces.filter(p=>p.fav).length*.9);
  if(!t)return starred;
  const sum=(map,key)=>pairs(pieces.map(p=>p[key])).reduce((n,k)=>n+(map[k]||0),0);
  return starred+Math.max(-2.5,Math.min(2.5,sum(t.color,"color")*.4+sum(t.type,"type")*.3));
}

/* Best outfits from a wardrobe. random sets how much repeated taps vary.
   must: a piece every outfit has to include. Anything marked dirty is left out. */
function suggest(items,{style="Any",weather="Any",skip=new Set(),most=3,random=1.5,must=null,likes=null}={}){
  const pool=items.filter(i=>i.id!==must?.id&&!i.dirty&&inSeason(i,weather)&&suits(i,style));
  const of=c=>must?.cat===c?[]:pool.filter(i=>i.cat===c);
  const jitter=()=>Math.random()*random,key=a=>idKey(a.map(p=>p.id));
  const bases=[],mine=c=>must?.cat===c?[must]:of(c);
  if(must?.cat!=="Dress")mine("Top").forEach(t=>mine("Bottom").forEach(b=>bases.push([t,b])));
  if(must?.cat!=="Top"&&must?.cat!=="Bottom")mine("Dress").forEach(d=>bases.push([d]));
  if(must&&!["Top","Bottom","Dress"].includes(must.cat))bases.forEach(b=>b.push(must));
  const ranked=bases.map(b=>({b,s:judge(b,style).score+liking(b,likes)+jitter()})).sort((a,b)=>b.s-a.s).slice(0,150);
  const all=[];
  for(const {b} of ranked){
    const set=[...b];
    const add=(cat,need)=>{
      let best=null,top=-Infinity;
      for(const i of of(cat)){const j=judge([...set,i],style);const s=j.score+liking([...set,i],likes)+jitter()/2;if(j.ok&&s>top){top=s;best=i}}
      /* optional pieces must earn their place */
      if(best&&(need||judge([...set,best],style).score>=judge(set,style).score-.5))set.push(best);
    };
    add("Shoes",true);
    const layered=LOOK[style]&&LOOK[style].lo>=3;
    if(weather!=="Warm")add("Outerwear",weather==="Cold"||(!layered&&Math.random()<.2));
    add("Accessory",false);
    const j=judge(set,style);
    const k=key(set);
    if(j.ok&&!skip.has(k)&&!likes?.banned.has(k)&&!all.some(o=>o.k===k))all.push({p:set,k,why:j.why,s:j.score+liking(set,likes)+jitter(),base:key(b)});
  }
  /* show different pieces rather than three versions of one outfit */
  const out=[],used=new Map();
  while(out.length<most&&all.length){
    const value=o=>o.s-o.p.reduce((n,p)=>n+(p.id===must?.id?0:(used.get(p.id)||0)*(p.cat==="Accessory"?.5:1.5)),0);
    all.sort((a,b)=>value(b)-value(a));
    const next=all.shift();next.p.forEach(p=>used.set(p.id,(used.get(p.id)||0)+1));out.push(next);
  }
  return out;
}
/* Plain advice about pieces the user is putting together themselves. */
function advise(pieces){
  if(pieces.length<2)return [];
  const out=[],loud=pieces.filter(patterned);
  const c=color(pieces.map(p=>({...p,name:"",type:p.type==="Flannel shirt"?"":p.type,color:p.color==="Multi"?undefined:p.color})));
  out.push({good:c.score>=0,text:(c.score>=0?"Colors work. ":"Colors clash. ")+c.why+"."});
  if(loud.length>1)out.push({good:false,text:"Bold patterns compete: "+list(loud.map(p=>p.name))+". Keep one."});
  const core=pieces.filter(p=>p.cat!=="Accessory").sort((a,b)=>level(a)-level(b));
  if(core.length>1&&level(core[core.length-1])-level(core[0])>2.4)out.push({good:false,text:"Dressiness is far apart: "+core[0].name+" and "+core[core.length-1].name+"."});
  const pair=pieces.flatMap((a,i)=>pieces.slice(i+1).map(b=>[a,b])).find(([a,b])=>clash(a,b));
  if(pair)out.push({good:false,text:"Different weather: "+pair[0].name+" and "+pair[1].name+"."});
  for(const p of pieces)if(NEEDS[p.type]&&!pieces.some(o=>NEEDS[p.type].includes(o.type)))out.push({good:false,text:"The "+p.type.toLowerCase()+" has nothing to go with yet."});
  return out;
}

/* Temperatures are in Fahrenheit. rain is the chance in percent. */
const forecast=(high,rain)=>({weather:high>=70?"Warm":high<=55?"Cold":"Any",rainy:rain>=50});
const forRain=items=>items.filter(i=>!["Sandals","Flip-flops","Slippers"].includes(i.type)&&i.material!=="Suede");

/* A small set of pieces that mixes into one outfit per day. */
function pack(items,{days=3,style="Any",weather="Any"}={}){
  const pool=items.filter(i=>inSeason(i,weather)&&suits(i,style)),of=c=>pool.filter(i=>i.cat===c);
  const bases=[];
  of("Top").forEach(t=>of("Bottom").forEach(b=>bases.push([t,b])));of("Dress").forEach(d=>bases.push([d]));
  const good=bases.map(b=>({b,j:judge(b,style)})).filter(x=>x.j.ok).sort((a,b)=>b.j.score-a.j.score);
  if(!good.length)return null;
  const want={Top:Math.ceil(days*.7),Bottom:Math.max(1,Math.ceil(days/3))};
  const taken=new Map(),count=c=>[...taken.values()].filter(p=>p.cat===c).length;
  const combos=()=>good.filter(x=>x.b.every(p=>taken.has(p.id)));
  good[0].b.forEach(p=>taken.set(p.id,p));
  while(combos().length<days){
    /* the addition that unlocks the most outfits for each piece carried */
    let best=null,worth=0;
    for(const x of good){
      const add=x.b.filter(p=>!taken.has(p.id));if(!add.length)continue;
      if(add.some(p=>count(p.cat==="Dress"?"Top":p.cat)>=want[p.cat==="Dress"?"Top":p.cat]))continue;
      add.forEach(p=>taken.set(p.id,p));const gain=combos().length;add.forEach(p=>taken.delete(p.id));
      const value=(gain-combos().length)/add.length+x.j.score/100;
      if(value>worth){worth=value;best=add}
    }
    if(!best)break;
    best.forEach(p=>taken.set(p.id,p));
  }
  const looks=combos(),works=(i,b)=>judge([...b,i],style).ok;
  const pick=(cat,n)=>{
    const left=[...of(cat)],out=[];let open=looks.map(x=>x.b);
    while(out.length<n&&left.length){
      left.sort((a,b)=>open.filter(s=>works(b,s)).length-open.filter(s=>works(a,s)).length);
      const next=left.shift();if(!looks.some(x=>works(next,x.b)))continue;
      out.push(next);const rest=open.filter(s=>!works(next,s));open=rest.length?rest:looks.map(x=>x.b);
    }
    return out;
  };
  const shoes=pick("Shoes",days>=4?2:1),coats=weather==="Warm"?[]:pick("Outerwear",1);
  const used=new Map(),uses=p=>used.get(p.id)||0,plan=[];
  for(let d=0;d<days;d++){
    const cost=x=>x.b.reduce((n,p)=>n+uses(p)*(p.cat==="Bottom"?1:3),0)+plan.filter(day=>x.b.every(p=>day.includes(p))).length*5;
    const set=[...[...looks].sort((a,b)=>cost(a)-cost(b))[0].b];
    set.forEach(p=>used.set(p.id,uses(p)+1));
    const shoe=[...shoes].sort((a,b)=>uses(a)-uses(b)).find(i=>works(i,set));
    if(shoe){set.push(shoe);used.set(shoe.id,uses(shoe)+1)}
    if(coats[0]&&works(coats[0],set))set.push(coats[0]);
    plan.push(set);
  }
  const packed=new Map();plan.flat().forEach(p=>packed.set(p.id,p));
  return {pieces:[...packed.values()],days:plan,repeats:looks.length<days};
}
root.Stylist={advise,forecast,forRain,pack,color,styleScore,judge,suggest,taste,liking,suits,season,clash,HUE,LOOK,LEVEL};
})(typeof window==="undefined"?globalThis:window);
