/* Settings, outfit editing and folders, multi-select, stats, the fit board, recreate-a-look and the widget.
   Loaded after the main script and uses its helpers. */
const setting=(k,fallback)=>{try{return localStorage.getItem(k)??fallback}catch(e){return fallback}};
const keep=(k,v)=>{try{v===null?localStorage.removeItem(k):localStorage.setItem(k,v)}catch(e){}};

/* ---------- multi-select in the closet ---------- */
let selecting=false;const picked=new Set();
function closetCard(it){
  if(!selecting)return itemCard(it,viewItem);
  const c=itemCard(it,(i,b)=>{picked.has(i.id)?picked.delete(i.id):picked.add(i.id);b.setAttribute("aria-pressed",picked.has(i.id));countPicked()});
  c.setAttribute("aria-pressed",picked.has(it.id));return c;
}
function countPicked(){
  $("selectCount").textContent=picked.size+" selected";$("selDelete").textContent="Delete";
  $("selFav").textContent=picked.size&&items.filter(i=>picked.has(i.id)).every(i=>i.fav)?"Unfavorite":"Favorite";
}
function select(on){
  selecting=on;picked.clear();$("selectBar").hidden=!on;$("selectGo").textContent=on?"Cancel":"Select";countPicked();renderCloset();
}
$("selectGo").onclick=()=>{if(ready)select(!selecting)};
$("selDone").onclick=()=>select(false);
document.querySelectorAll("nav button").forEach(b=>b.addEventListener("click",()=>{if(selecting&&b.dataset.tab!=="closet")select(false)}));
$("selFav").onclick=async()=>{
  const list=items.filter(i=>picked.has(i.id));if(!list.length)return;
  const on=!list.every(i=>i.fav);
  for(const it of list){const old=it.fav;it.fav=on;try{await store.put(it)}catch(e){it.fav=old}}
  select(false);
};
$("selDelete").onclick=async()=>{
  const b=$("selDelete"),list=items.filter(i=>picked.has(i.id));if(!list.length)return;
  if(!b.textContent.startsWith("Tap again")){b.textContent="Tap again: delete "+list.length;return}
  for(const it of list){try{await store.remove(it);items=items.filter(x=>x!==it)}catch(e){}}
  $("ideas").replaceChildren();select(false);render();
};

/* ---------- edit outfits and folders ---------- */
const FOLDERS=["Work","Date night","Vacation","Weekend"];
let folder="All",changing=null;
const folders=()=>[...new Set(outfits.map(o=>o.folder).filter(Boolean))].sort();
function folderChips(){
  const list=folders();if(folder!=="All"&&!list.includes(folder))folder="All";
  $("folderChips").hidden=!list.length;chips($("folderChips"),["All",...list],folder,v=>{folder=v;renderOutfits()});
}
function pickFolder(){
  const now=$("oFolder").value.trim();
  chips($("folderPick"),[...new Set([...folders(),...FOLDERS])],now,v=>{$("oFolder").value=v===now?"":v;pickFolder()});
}
$("oFolder").oninput=pickFolder;
function openOutfit(outfit){
  if(!ready)return;
  changing=outfit;chosen=new Set(outfit?outfit.items.filter(id=>items.some(i=>i.id===id)):[]);
  $("outfitTitle").textContent=outfit?"Edit outfit":"Make an outfit";
  $("oName").value=outfit?.name||"";$("oFolder").value=outfit?.folder||(folder==="All"?"":folder);
  $("saveOutfit").textContent=outfit?"Save changes":"Save outfit";$("saveOutfit").disabled=false;
  /* the pieces already in the outfit come first, so they're easy to swap */
  const list=[...items].sort((a,b)=>chosen.has(b.id)-chosen.has(a.id));
  $("builder").replaceChildren(...(list.length?list.map(it=>{const c=itemCard(it,(i,b)=>{chosen.has(i.id)?chosen.delete(i.id):chosen.add(i.id);b.setAttribute("aria-pressed",chosen.has(i.id));paintAdvice()});c.setAttribute("aria-pressed",chosen.has(it.id));return c}):[el("p","meta","Add some clothes to your closet first.")]));
  pickFolder();paintAdvice();$("outfitDlg").showModal();$("outfitDlg").scrollTop=0;
}
$("newOutfit").onclick=()=>openOutfit(null);
$("saveOutfit").onclick=async()=>{
  const dressOnly=chosen.size===1&&items.some(i=>chosen.has(i.id)&&i.cat==="Dress");
  if(chosen.size<2&&!dressOnly){$("saveOutfit").textContent="Pick at least 2";return}
  const name=$("oName").value.trim(),into=$("oFolder").value.trim();
  const rec=changing?{...changing,name:name||changing.name,items:[...chosen]}:{id:uid(),kind:"outfit",name:name||"Outfit "+(outfits.length+1),items:[...chosen]};
  if(into)rec.folder=into;else delete rec.folder;
  $("saveOutfit").disabled=true;
  try{await store.put(rec);outfits=changing?outfits.map(o=>o.id===rec.id?rec:o):[rec,...outfits];$("outfitDlg").close();renderOutfits()}
  catch(e){$("saveOutfit").disabled=false;$("saveOutfit").textContent="Couldn't save, retry"}
};

/* ---------- fit board: themes and drag to arrange ---------- */
const THEMES={
  Cream:{top:"#f7f3ee",bottom:"#efe8df",ink:"#2b2622",soft:"#8a8078",line:"#cdc2b6"},
  White:{top:"#ffffff",bottom:"#ffffff",ink:"#1d1d1f",soft:"#77777c",line:"#dddddd"},
  Dark:{top:"#262422",bottom:"#131211",ink:"#f4efe8",soft:"#a89f95",line:"#514a43",dark:true},
  Sage:{top:"#dde3d5",bottom:"#c9d2bf",ink:"#263022",soft:"#5d6955",line:"#9dab90"},
  Blush:{top:"#f7e5e1",bottom:"#efd3ce",ink:"#3b2624",soft:"#8f6a66",line:"#d6aca5"},
  Sky:{top:"#e4eef6",bottom:"#d0e0ee",ink:"#1f2c3a",soft:"#5f7388",line:"#a7bed3"}};
const boardTheme=()=>THEMES[setting("boardTheme","Cream")]?setting("boardTheme","Cream"):"Cream";
const TILT=[-2.2,1.6,-1.2,2];
/* Where everything starts: tops left, bottoms right, shoes underneath. */
async function layoutBoard(title,pieces){
  const set=[...pieces].sort((a,b)=>ORDER.indexOf(a.cat)-ORDER.indexOf(b.cat));
  const used=boardColumns(set),top=215,height=1190,gap=28,layers=[];
  const wide=used.length>1?[566,426]:[760],starts=used.length>1?[32,622]:[160];
  for(let n=0;n<used.length;n++){
    const total=used[n].reduce((t,p)=>t+(ROOM[p.cat]||1),0),space=height-gap*(used[n].length-1);
    let y=top;
    for(const p of used[n]){
      const slot=space*(ROOM[p.cat]||1)/total,id=p.id,t=trimmed(await loaded(store.src(p)));
      const small=p.cat==="Accessory"?.6:p.cat==="Shoes"?.82:1;
      const k=Math.min(wide[n]*small/t.w,slot*(used[n].length===1?.82:1)/t.h);
      layers.push({id,t,x:starts[n]+wide[n]/2,y:y+slot/2,w:t.w*k,h:t.h*k,turn:TILT[layers.length%4]*Math.PI/180});
      y+=slot+gap;
    }
  }
  return {title,set,layers};
}
/* the paper and the writing: everything that stays put while pieces move */
function drawPaper(canvas,board,name){
  const th=THEMES[name],W=canvas.width,H=canvas.height,x=canvas.getContext("2d");
  const paper=x.createLinearGradient(0,0,0,H);paper.addColorStop(0,th.top);paper.addColorStop(1,th.bottom);
  x.fillStyle=paper;x.fillRect(0,0,W,H);
  x.textAlign="center";x.textBaseline="alphabetic";x.fillStyle=th.ink;
  x.font="italic 500 76px Georgia, serif";x.fillText(board.title,W/2,132,W-160);
  x.strokeStyle=th.line;x.lineWidth=2;x.beginPath();x.moveTo(W/2-60,172);x.lineTo(W/2+60,172);x.stroke();
  const colors=[...new Set(board.set.map(p=>p.color).filter(v=>SWATCH[v]&&v!=="Multi"))].slice(0,6);
  colors.forEach((v,i)=>{x.beginPath();x.arc(W/2+(i-(colors.length-1)/2)*72,1462,26,0,Math.PI*2);x.fillStyle=SWATCH[v];x.fill();x.lineWidth=3;x.strokeStyle="#fff";x.stroke()});
  x.font="28px Georgia, serif";x.fillStyle=th.soft;
  const lines=[""];
  for(const p of board.set){const last=lines[lines.length-1],next=last?last+"  ·  "+p.name:p.name;
    if(last&&x.measureText(next).width>W-140)lines.push(p.name);else lines[lines.length-1]=next}
  if(lines.length>3){lines.length=3;lines[2]+="  …"}
  lines.forEach((t,i)=>x.fillText(t,W/2,1528+i*38,W-100));
}
const PAD=60;
/* A piece with its shadow, drawn once. Blurring the shadow on every frame is what made dragging slow. */
function sprite(l,th,moving){
  const s=l.sprite;
  if(s&&s.th===th&&(moving||Math.abs(s.w-l.w)<l.w*.02))return s;
  const c=el("canvas"),{t}=l;c.width=Math.ceil(l.w)+PAD*2;c.height=Math.ceil(l.h)+PAD*2;
  const x=c.getContext("2d");
  if(t.clear){x.shadowColor=th.dark?"rgba(255,255,255,.22)":"rgba(60,45,30,.24)";x.shadowBlur=28;x.shadowOffsetY=th.dark?0:16}
  x.drawImage(t.art,t.x,t.y,t.w,t.h,PAD,PAD,l.w,l.h);
  return l.sprite={c,th,w:l.w,h:l.h};
}
function drawPiece(x,l,th,moving){
  const s=sprite(l,th,moving),kx=l.w/s.w,ky=l.h/s.h;
  x.save();x.translate(l.x,l.y);x.rotate(l.turn);
  if(!l.t.clear&&!th.dark)x.globalCompositeOperation="multiply"; /* a white backdrop melts into the paper */
  x.drawImage(s.c,-l.w/2-PAD*kx,-l.h/2-PAD*ky,s.c.width*kx,s.c.height*ky);
  x.restore();
}
function drawBoard(canvas,board,name){
  drawPaper(canvas,board,name);
  for(const l of board.layers)drawPiece(canvas.getContext("2d"),l,THEMES[name]);
}
/* Put pieces back where they were left. Anything new since then keeps its place on top. */
function arrange(made,saved){
  if(!Array.isArray(saved?.pos))return made;
  const left=new Map(made.layers.map(l=>[l.id,l])),placed=[];
  for(const v of saved.pos){
    const l=left.get(v?.id);if(!l||![v.x,v.y,v.s,v.turn].every(Number.isFinite))continue;
    const k=clamp(v.s,90,1300)/Math.max(l.w,l.h);
    Object.assign(l,{x:clamp(v.x,0,1080),y:clamp(v.y,0,1620),w:l.w*k,h:l.h*k,turn:v.turn});
    left.delete(v.id);placed.push(l);
  }
  made.layers=[...placed,...left.values()];return made;
}
const themeFor=o=>THEMES[o?.board?.theme]?o.board.theme:boardTheme();
async function outfitPicture(title,pieces,outfit,width=1080){
  const c=el("canvas");c.width=1080;c.height=1620;drawBoard(c,arrange(await layoutBoard(title,pieces),outfit?.board),themeFor(outfit));
  if(width===1080)return c.toDataURL("image/jpeg",.92);
  const small=el("canvas");small.width=width;small.height=width*1.5;small.getContext("2d").drawImage(c,0,0,small.width,small.height);
  return small.toDataURL("image/jpeg",.88);
}
let board=null,boardName="Cream",held=null,boardSource=null,boardId=null,boardRun=0,under=null,frame=0,unsaved=null;
function paintBoard(){under=null;if(board)drawBoard($("board"),board,boardName)}
/* While a finger is down, everything else is one flat picture and only the held piece is redrawn. */
function paintMove(){
  if(frame)return;
  frame=requestAnimationFrame(()=>{
    frame=0;if(!board||!held||!pointers.size)return;
    if(!under){under=el("canvas");under.width=1080;under.height=1620;drawPaper(under,board,boardName);
      for(const l of board.layers)if(l!==held)drawPiece(under.getContext("2d"),l,THEMES[boardName])}
    const x=$("board").getContext("2d");x.drawImage(under,0,0);drawPiece(x,held,THEMES[boardName],true);
  });
}
/* Changes to a saved outfit's board are kept, so the Outfits tab shows the same picture that gets shared. */
function remember(reset){
  if(!boardId)return;
  unsaved={id:boardId,board:reset?null:{theme:boardName,pos:board.layers.map(l=>({id:l.id,x:Math.round(l.x),y:Math.round(l.y),s:Math.round(Math.max(l.w,l.h)),turn:+l.turn.toFixed(3)}))}};
  clearTimeout(remember.timer);remember.timer=setTimeout(saveBoard,600);
}
async function saveBoard(){
  clearTimeout(remember.timer);const change=unsaved;unsaved=null;
  const o=change&&outfits.find(x=>x.id===change.id);if(!o)return;
  const rec={...o};if(change.board)rec.board=change.board;else delete rec.board;
  try{await store.put(rec);outfits=outfits.map(x=>x.id===rec.id?rec:x);renderOutfits()}
  catch(e){$("boardNote").textContent="Couldn't save this arrangement."}
}
function themeChips(){chips($("boardThemes"),Object.keys(THEMES),boardName,v=>{boardName=v;themeChips();paintBoard();if(board)remember()})}
async function openBoard(title,pieces,outfit){
  const run=++boardRun;
  boardSource=[title,pieces];boardId=outfit?.id||null;boardName=themeFor(outfit);themeChips();board=null;held=null;under=null;pointers.clear();$("boardNote").textContent="Laying out your board…";
  const c=$("board");c.getContext("2d").clearRect(0,0,c.width,c.height);$("boardDlg").showModal();
  try{const made=await layoutBoard(title,pieces);if(run!==boardRun)return;board=arrange(made,outfit?.board);paintBoard();$("boardNote").textContent=""}
  catch(e){$("boardNote").textContent="Couldn't draw the board. Close it and try again."}
}
$("boardDlg").addEventListener("close",()=>{pointers.clear();saveBoard()});
function shareButton(title,pieces,outfit){
  const b=el("button","chip","Share");b.onclick=()=>openBoard(title,pieces,outfit);return b;
}
/* the piece under a finger, top one first */
function hit(px,py){
  for(let n=board.layers.length-1;n>=0;n--){
    const l=board.layers[n],dx=px-l.x,dy=py-l.y,cos=Math.cos(-l.turn),sin=Math.sin(-l.turn);
    if(Math.abs(dx*cos-dy*sin)<=l.w/2&&Math.abs(dx*sin+dy*cos)<=l.h/2)return l;
  }
  return null;
}
const pointers=new Map();
const at=e=>{const r=$("board").getBoundingClientRect();return {x:(e.clientX-r.left)*1080/r.width,y:(e.clientY-r.top)*1620/r.height}};
const apart=()=>{const [a,b]=[...pointers.values()];return Math.hypot(a.x-b.x,a.y-b.y)};
const clamp=(v,lo,hi)=>Math.min(hi,Math.max(lo,v));
function resize(l,k){const side=Math.max(l.w,l.h),to=clamp(side*k,90,1300)/side;l.w*=to;l.h*=to}
$("board").onpointerdown=e=>{
  if(!board)return;const p=at(e);pointers.set(e.pointerId,p);$("board").setPointerCapture?.(e.pointerId);
  if(pointers.size===1){held=hit(p.x,p.y);under=null;if(held){board.layers=[...board.layers.filter(l=>l!==held),held];paintMove()}}
};
$("board").onpointermove=e=>{
  const was=pointers.get(e.pointerId);if(!was||!held)return;
  const before=pointers.size===2?apart():0,now=at(e);pointers.set(e.pointerId,now);
  if(pointers.size===2&&before>0)resize(held,apart()/before);
  else if(pointers.size===1){held.x=clamp(held.x+now.x-was.x,0,1080);held.y=clamp(held.y+now.y-was.y,0,1620)}
  held.moved=true;paintMove();
};
$("board").onpointerup=$("board").onpointercancel=e=>{
  if(!pointers.delete(e.pointerId)||pointers.size||!held)return;
  paintBoard();if(held.moved){held.moved=false;remember()}
};
const change=fn=>()=>{if(!held){$("boardNote").textContent="Tap a piece first.";return}$("boardNote").textContent="";fn(held);paintBoard();remember()};
$("bBig").onclick=change(l=>resize(l,1.12));$("bSmall").onclick=change(l=>resize(l,1/1.12));$("bTurn").onclick=change(l=>l.turn+=Math.PI/18);
$("bReset").onclick=async()=>{if(!boardSource)return;held=null;boardName=boardTheme();themeChips();board=await layoutBoard(...boardSource);paintBoard();remember(true)};
$("boardClose").onclick=()=>$("boardDlg").close();
$("boardShare").onclick=()=>{
  if(!board)return;let ok=true;
  const data=$("board").toDataURL("image/jpeg",.92);
  if(window.AndroidShare)ok=AndroidShare.image(data.split(",")[1]);
  else{const a=el("a");a.href=data;a.download="outfit.jpg";a.click()}
  $("boardNote").textContent=ok?"":"Couldn't share. Try again.";
};

/* ---------- recreate a look ---------- */
const PARTS=[{key:"Top half",cats:["Top","Outerwear","Dress"],from:.14,to:.52},
  {key:"Bottom half",cats:["Bottom"],from:.52,to:.9},
  {key:"Shoes",cats:["Shoes"],from:.88,to:1}];
let lookRun=0,found=[];
const rgbOf=hex=>[1,3,5].map(i=>parseInt(hex.slice(i,i+2),16));
/* how alike two named colors are, 1 the same, 0 nothing alike */
const colorLikeness=(a,b)=>a===b?1:!SWATCH[a]||!SWATCH[b]||a==="Multi"||b==="Multi"?0:Math.max(0,.85-dist(lab(rgbOf(SWATCH[a])),lab(rgbOf(SWATCH[b])))/80);
function closest(part){
  const cat=part.type?CATOF[part.type]:null,level=t=>Stylist.LEVEL[t]??2.5;
  return items.filter(i=>cat?i.cat===cat:part.cats.includes(i.cat))
    .map(i=>({i,score:colorLikeness(part.color,i.color)*2+(part.type?(i.type===part.type?1.5:Math.max(0,1-Math.abs(level(i.type)-level(part.type))/2)):0)}))
    .sort((a,b)=>b.score-a.score).slice(0,4);
}
async function readPart(art,box,part){
  const h=box.h*(part.to-part.from),crop=el("canvas");
  crop.width=Math.max(8,Math.round(box.w));crop.height=Math.max(8,Math.round(h));
  const x=crop.getContext("2d",{willReadFrequently:true});
  x.drawImage(art,box.x,box.y+box.h*part.from,box.w,h,0,0,crop.width,crop.height);
  /* color from the middle, away from arms and background */
  const d=x.getImageData(Math.round(crop.width*.25),0,Math.max(1,Math.round(crop.width*.5)),crop.height).data,counts=new Map();
  for(let n=0;n<d.length;n+=12){if(d[n+3]<128)continue;const k=(d[n]>>3)+","+(d[n+1]>>3)+","+(d[n+2]>>3);counts.set(k,(counts.get(k)||0)+1)}
  if(!counts.size)return null;
  let type="";
  if(window.AndroidScan&&window.EMB){
    x.globalCompositeOperation="destination-over";x.fillStyle="#fff";x.fillRect(0,0,crop.width,crop.height);
    const vector=await native("scan",crop.toDataURL("image/jpeg",.9).split(",")[1]);
    if(vector.length)type=rank(vector,EMB.types).map(t=>t[0]).find(t=>part.cats.includes(CATOF[t]))||"";
  }
  return {...part,type,color:colorOfPixels(counts),skip:false,choice:null};
}
function paintLook(){
  const body=$("lookBody");body.replaceChildren();
  const dress=found.some(p=>!p.skip&&CATOF[p.type]==="Dress");
  for(const part of found){
    if(dress&&part.key==="Bottom half")continue;
    const box=el("div","part"),pickers=el("div","pickers"),type=el("select"),color=el("select"),row=el("div","matches");
    type.setAttribute("aria-label",part.key+" type");color.setAttribute("aria-label",part.key+" color");
    type.append(new Option("Any type",""),new Option("Not in the picture","-"),...part.cats.flatMap(c=>TYPES[c]).map(t=>new Option(t,t)));
    type.value=part.skip?"-":part.type;color.append(...COLORS.map(c=>new Option(c,c)));color.value=part.color;
    type.onchange=()=>{part.skip=type.value==="-";part.type=part.skip?"":type.value;part.choice=null;paintLook()};
    color.onchange=()=>{part.color=color.value;part.choice=null;paintLook()};
    pickers.append(type,color);box.append(el("h3",null,part.key),pickers);
    if(!part.skip){
      const list=closest(part);
      if(!list.length){
        const find=el("button","chip","Nothing like this in your closet. Search online");
        find.onclick=()=>browse(part.color+" "+(part.type||part.cats[0]));row.append(find);part.choice=null;
      }else{
        if(part.choice!=="none"&&!list.some(m=>m.i.id===part.choice))part.choice=list[0].i.id;
        for(const {i,score} of list){
          const b=el("button"),alike=score>=(part.type?2.8:1.6);b.type="button";b.append(photo(i),el("div",null,i.name),el("div","meta",alike?"Close match":"Nearest you have"));
          b.setAttribute("aria-pressed",part.choice===i.id);b.onclick=()=>{part.choice=part.choice===i.id?"none":i.id;paintLook()};row.append(b);
        }
      }
      box.append(row);
    }
    body.append(box);
  }
  $("lookSave").hidden=!chosenLook().length;$("lookSave").textContent="Save as outfit";$("lookSave").disabled=false;
}
const chosenLook=()=>{const dress=found.some(p=>!p.skip&&CATOF[p.type]==="Dress");return [...new Set(found.filter(p=>!p.skip&&!(dress&&p.key==="Bottom half")&&items.some(i=>i.id===p.choice)).map(p=>p.choice))]};
async function readLook(file){
  const run=++lookRun,note=$("lookNote");found=[];$("lookBody").replaceChildren();$("lookSave").hidden=true;note.textContent="Looking at the picture…";
  try{
    const small=await shrink(file),url=URL.createObjectURL(small.blob);
    $("lookPhoto").src=url;$("lookPhoto").hidden=false;
    const cut=await cutout(small.blob),img=await loaded(cut?URL.createObjectURL(cut.clear):url),box=trimmed(img);
    const parts=[];for(const part of PARTS){const r=await readPart(box.art,box,part);if(run!==lookRun)return;if(r)parts.push(r)}
    found=parts;paintLook();
    note.textContent=items.length?"This is my best guess. Change any type or color that's wrong.":"Add some clothes to your closet first.";
  }catch(e){if(run===lookRun)note.textContent="That picture couldn't be read. Try another."}
}
$("lookGo").onclick=()=>{if(ready){$("lookDlg").showModal()}};
$("lookPick").onchange=e=>{const f=e.target.files[0];e.target.value="";if(f)readLook(f)};
$("lookClose").onclick=()=>$("lookDlg").close();
$("lookSave").onclick=async()=>{
  const ids=chosenLook();if(!ids.length)return;$("lookSave").disabled=true;
  try{await saveOutfit("Recreated look "+(outfits.length+1),ids);$("lookSave").textContent="Saved to Outfits"}
  catch(e){$("lookSave").disabled=false;$("lookSave").textContent="Couldn't save, retry"}
};

/* ---------- closet stats ---------- */
$("statsGo").onclick=()=>{
  const body=$("statsBody");body.replaceChildren();
  const tally=f=>{const m=new Map();for(const i of items){const k=f(i);if(k)m.set(k,(m.get(k)||0)+1)}return [...m].sort((a,b)=>b[1]-a[1])};
  const section=(title,rows,color)=>{
    if(!rows.length)return;body.append(el("h3",null,title));const most=rows[0][1];
    for(const [name,n] of rows){const row=el("div","bar"),label=el("span",null,name),fill=el("i");fill.style.width=Math.max(8,150*n/most)+"px";
      if(color){fill.style.background=SWATCH[name]||"#888";fill.style.border="1px solid rgba(128,128,128,.5)"}
      row.append(label,fill,el("span",null,String(n)));body.append(row)}
  };
  const n=(count,word)=>count+" "+word+(count===1?"":"s");
  body.append(el("p",null,n(items.length,"piece")+", "+n(outfits.length,"saved outfit")+", "+n(items.filter(i=>i.fav).length,"favorite")+"."));
  if(items.length){
    section("By category",tally(i=>i.cat));section("Top colors",tally(i=>i.color).slice(0,6),true);
    section("Most common types",tally(i=>i.type).slice(0,6));section("Brands",tally(i=>i.brand).slice(0,5));
    const missing=shopIdeas(items,shopFor).slice(0,3).map(x=>x.title);
    if(missing.length)body.append(el("h3",null,"What you're missing"),...missing.map(t=>el("p",null,t)));
  }
  $("statsDlg").showModal();$("statsDlg").scrollTop=0;
};
$("statsClose").onclick=()=>$("statsDlg").close();

/* ---------- settings ---------- */
function paintSettings(){
  const row=(box,values,current,pick)=>chips($(box),values,current,v=>{pick(v);paintSettings()});
  row("sTheme",["Auto","Light","Dark"],saved?saved[0].toUpperCase()+saved.slice(1):"Auto",v=>{saved=v==="Auto"?null:v.toLowerCase();keep("theme",saved);paint()});
  row("sBoard",Object.keys(THEMES),boardTheme(),v=>{keep("boardTheme",v);refreshWidget()});
  row("sUnits",["Auto","°F","°C"],{F:"°F",C:"°C"}[setting("units","")]||"Auto",v=>keep("units",v==="Auto"?null:v.slice(1)));
  const place=savedPlace();$("sPlace").textContent=place?place.name:"Uses your location when you ask for today's outfit.";$("sForgetPlace").hidden=!place;
  $("widgetBox").hidden=!window.AndroidWidget;
}
$("gear").onclick=()=>{paintSettings();$("wipe").textContent="Delete everything";$("backupNote").textContent="";$("widgetNote").textContent="";$("settingsDlg").showModal();$("settingsDlg").scrollTop=0};
$("settingsClose").onclick=()=>$("settingsDlg").close();
$("sForgetPlace").onclick=()=>{keep("place",null);$("placeChange").hidden=true;$("weatherNote").textContent="";paintSettings()};
$("wipe").onclick=async()=>{
  if(!ready)return;const b=$("wipe");
  if(b.textContent!=="Tap again to delete everything"){b.textContent="Tap again to delete everything";return}
  b.textContent="Deleting…";
  try{for(const r of await store.load())await store.remove(r);keep("place",null);keep("widget",null);await loadAll();render();$("ideas").replaceChildren();$("shop").replaceChildren();$("haveBox").hidden=true;b.textContent="Everything was deleted";refreshWidget()}
  catch(e){b.textContent="Couldn't delete everything. Try again."}
};

/* ---------- home screen widget ---------- */
let widgetBusy=false;
/* The widget can't run the app, so pictures for the next week are drawn ahead of time. */
async function refreshWidget(force){
  if(!window.AndroidWidget||!ready||widgetBusy||(!force&&!AndroidWidget.placed()))return;
  widgetBusy=true;
  try{
    const looks=outfits.map(o=>({title:o.name,o,p:o.items.map(id=>items.find(i=>i.id===id)).filter(Boolean)})).filter(o=>o.p.length).slice(0,4);
    for(const o of Stylist.suggest(items,{most:7-looks.length,likes:Stylist.taste(ratings)}))looks.push({title:"Outfit idea",p:o.p});
    const basis=JSON.stringify([boardTheme(),items.map(i=>[i.id,i.name,i.color]),outfits.map(o=>[o.id,o.name,o.items,o.board])]);
    if(force||setting("widget","")!==basis){
      let n=0;for(const o of looks){AndroidWidget.put(n,(await outfitPicture(o.title,o.p,o.o)).split(",")[1]);n++}
      AndroidWidget.done(n);keep("widget",basis);
    }
  }catch(e){}finally{widgetBusy=false}
}
$("widgetAdd").onclick=async()=>{
  $("widgetNote").textContent="Drawing outfits…";await refreshWidget(true);
  $("widgetNote").textContent=AndroidWidget.add()?"Confirm on the next screen.":"Long-press your home screen, choose Widgets, then My Wardrobe.";
};
window.onLoaded=()=>refreshWidget();
document.addEventListener("visibilitychange",()=>{if(document.hidden)refreshWidget()});

/* ---------- outfits tab, with folders and editing ---------- */
const pictures=new Map();let drawing=Promise.resolve();
const seen=new IntersectionObserver(list=>{for(const e of list)if(e.isIntersecting){seen.unobserve(e.target);e.target.draw()}},{rootMargin:"300px"});
/* drawn only when it scrolls into view, one at a time, and kept until the outfit changes */
function boardImage(o,pieces){
  const b=el("button","board-pic"),img=el("img");b.type="button";img.alt=o.name;b.append(img);b.onclick=()=>openBoard(o.name,pieces,o);
  const mark=JSON.stringify([o.id,o.name,themeFor(o),o.board,pieces.map(p=>[p.id,p.name,p.color,p.image?.length,p.asset])]);
  if(pictures.has(mark))img.src=pictures.get(mark);
  else{b.draw=()=>{drawing=drawing.then(async()=>{
      if(!b.isConnected)return;
      const data=pictures.get(mark)||await outfitPicture(o.name,pieces,o,540);
      for(const k of pictures.keys())if(k.startsWith('["'+o.id+'"')&&k!==mark)pictures.delete(k);
      pictures.set(mark,data);img.src=data;
    }).catch(()=>{img.alt="Couldn't draw this outfit. Tap to try again."})};seen.observe(b)}
  return b;
}
function renderOutfits(){
  folderChips();
  const cards=outfits.filter(o=>folder==="All"||o.folder===folder).map(o=>{
    const pieces=o.items.map(id=>items.find(i=>i.id===id)).filter(Boolean);
    const del=el("button","btn link","Delete");
    del.onclick=async()=>{if(del.textContent!=="Tap again to delete"){del.textContent="Tap again to delete";return}
      try{await store.remove(o);outfits=outfits.filter(x=>x!==o);renderOutfits()}catch(e){del.textContent="Couldn't delete"}};
    const card=outfitCard(o.name,pieces.map(p=>p.name).join(", "),pieces,del);
    if(pieces.length)card.querySelector(".strip").replaceWith(boardImage(o,pieces));
    if(o.folder)card.append(el("p","meta","Folder: "+o.folder));
    const edit=el("button","chip","Edit"),rename=el("button","chip","Rename");
    edit.onclick=()=>openOutfit(o);rename.onclick=()=>openRename(o);
    card.append(actionRow(edit,rename,...(pieces.length?[shareButton(o.name,pieces,o)]:[])));
    return card;
  });
  $("outfits").replaceChildren(...(cards.length?cards:[el("p","empty","No saved outfits yet.")]));
}
if(ready){render();refreshWidget()}
