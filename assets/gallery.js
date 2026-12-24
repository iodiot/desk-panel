/** The statistics, four pages: the week, the room, the half-hours, the ridges. A swipe or a touch turns them; the cross closes, or the ring around it once it is full. */
let heat={},page=0,shut,turner;
function setHeat(json){heat=JSON.parse(json);if($('week').className&&page)drawPage()}
const rgb=c=>[1,3,5].map(i=>parseInt(c.slice(i,i+2),16)),mixed=(a,b,t)=>{const p=rgb(a),q=rgb(b);return`rgb(${p.map((v,i)=>Math.round(v+(q[i]-v)*t))})`};
const glow=t=>t<.35?mixed('#2a2621','#6f97c9',t/.35):t<.7?mixed('#6f97c9','#e3a857',(t-.35)/.35):mixed('#e3a857','#fff0d2',Math.min(1,(t-.7)/.3));
const head=(title,side)=>{const e=el('title');e.append(el('',title),el('',side));return e};
const sum=l=>l.reduce((a,b)=>a+b,0),slots=t=>(heat[iso(t)]||{}).slots||[],dayName=(t,n)=>`<text x="44" y="Y" class="${n===6?'now':''}">${weekday(t)}</text>`;
/** Movement between six and ten in the evening, n values. The level that counts as a lot comes from the busiest tenth, so one wild moment doesn't dim the rest. */
function series(t,n){const s=slots(t),per=192/n;return[...Array(n)].map((_,i)=>{let v=0;for(let k=Math.round(i*per);k<Math.round((i+1)*per);k++)v+=s[72+k]||0;return v})}
function level(all){const l=all.filter(v=>v>0).sort((a,b)=>a-b);return l.length?l[Math.floor(l.length*.92)]:1}
const clockOf=(i,n)=>{const m=360+i*960/n;return Math.floor(m/60)+':'+String(m%60).padStart(2,'0')};
const picture=(title,side,svg)=>{const box=document.createElement('div');box.className='picture';box.innerHTML=`<svg viewBox="0 0 915 412">${svg}</svg>`;put(head(title,side),box)};
const hoursBelow=(x0,step)=>[6,10,14,18,22].map((h,i)=>`<text x="${x0+i*step}" y="398" class="now" text-anchor="middle">${h}</text>`).join('');
/** Across is the room, from left to right as in a mirror; time is the line below. The map goes through the parts of the day one by one. */
const CELLS=768,SPANS=['6–10','10–14','14–18','18–22'];let part=-1,film;
function roomNow(){
  let title='The room today',days=[iso(Date.now())];const of=d=>(heat[d]||{}).parts||[];
  // A day that has barely begun says little: then the whole week.
  if(sum(of(days[0]))<600){const all=Object.keys(heat).sort().slice(-7).filter(d=>of(d).length);if(all.length>1){days=all;title='The room this week'}}
  const parts=[0,1,2,3].map(k=>[...Array(CELLS)].map((_,i)=>sum(days.map(d=>of(d)[k*CELLS+i]||0))));return{title,parts,whole:parts[0].map((_,i)=>sum(parts.map(p=>p[i])))}}
function drawRoom(){
  const {title,parts,whole}=roomNow(),cells=part<0?whole:parts[part],top=Math.max(1,level(cells)*1.25),total=sum(cells);let o='',cx=0;
  for(let y=0;y<24;y++)for(let x=0;x<32;x++){const n=cells[y*32+x]||0,v=Math.min(1,Math.sqrt(n/top));cx+=n*x;
    o+=`<circle cx="${44+25.8*(x+.5)}" cy="${76+11.4*(y+.5)}" r="${v<.12?1.2:(1.4+v*5.5).toFixed(1)}" fill="${v<.12?'#3d372f':glow(v)}"/>`}
  const X=k=>70+k*193;
  for(let k=0;k<4;k++){const on=(part<0||part===k)&&sum(parts[k]),any=sum(parts[k]);
    o+=`<path d="M${X(k)+(on?8:5)} 367H${X(k+1)-(on?8:5)}" stroke="${on?'#e3a857':'#6b6153'}" stroke-width="${on?14:5}" stroke-linecap="round" ${any||on?'':'stroke-dasharray="0.1 10"'}/>`}
  [6,10,14,18,22].forEach((h,k)=>o+=`<text x="${X(k)}" y="402" class="now" text-anchor="middle">${h}</text>`);
  const side=cx/total/31;picture(title,!total?'':part>=0?SPANS[part]:side<.38?'mostly on the left':side>.62?'mostly on the right':'mostly in the middle',o)}
function play(){clearInterval(film);part=-1;if(page!==1)return;
  film=setInterval(()=>{const {parts}=roomNow(),some=[0,1,2,3].filter(k=>sum(parts[k]));if(some.length<2)return;part=part<0?some[0]:some.find(k=>k>part)??-1;drawPage(0)},1900)}
function drawHalves(){
  const days=lastDays(0),rows=days.map(t=>series(t,32)),top=level(rows.flat()),by=[...Array(32)].map((_,i)=>sum(rows.map(r=>r[i]))),best=by.indexOf(Math.max(...by)),liveliest=rows.map(sum),n=liveliest.indexOf(Math.max(...liveliest)),some=sum(by)>0;let o='';
  days.forEach((t,d)=>{const y=108+d*38;o+=dayName(t,d).replace('Y',y+9);rows[d].forEach((v,i)=>{const w=Math.min(1,Math.sqrt(v/top));o+=`<circle cx="${132+i*23.400}" cy="${y}" r="${v?(2+w*9.500).toFixed(1):1.600}" fill="${v?glow(w*.95):'#4d463c'}"/>`})});
  picture(some?'Liveliest at '+clockOf(best,32):'When you move',some?weekday(days[n],'long')+' most of all':'',o+hoursBelow(120.300,187.200))}
function drawRidges(){
  const days=lastDays(0),raw=days.map(t=>series(t,96)),rows=raw.map(r=>r.map((_,i)=>(r[i-1]||0)*.25+r[i]*.5+(r[i+1]||0)*.25)),top=level(rows.flat()),all=sum(raw.flat());let o='';
  days.forEach((t,d)=>{const y=152+d*35,p=rows[d].map((v,i)=>[132+i*7.810,y-Math.min(1.150,Math.sqrt(v/top))*58]);let l='M'+p[0].map(v=>v.toFixed(1));
    for(let i=1;i<p.length;i++)l+=`Q${p[i-1].map(v=>v.toFixed(1))} ${((p[i-1][0]+p[i][0])/2).toFixed(1)} ${((p[i-1][1]+p[i][1])/2).toFixed(1)}`;
    o+=`<path d="${l}V${y+5}H132z" fill="#000"/><path d="${l}" fill="none" stroke="${d===6?'#e3a857':'#b98a4c'}" stroke-width="${d===6?6:4}" stroke-linejoin="round" stroke-linecap="round"/>`+dayName(t,d).replace('Y',y+7)});
  picture('Seven days',all?'every day a skyline':'',o+hoursBelow(132,186))}
const PAGES=[drawWeek,drawRoom,drawHalves,drawRidges];
let sheet,fresh;
function put(...nodes){fresh=el('sheet');fresh.append(...nodes)}
const SOFT='cubic-bezier(.22,.8,.3,1)',trim=e=>{if(!e.querySelector('.close')){const x=document.createElement('button');x.className='close';x.setAttribute('aria-label','Close');x.innerHTML='<svg viewBox="0 0 64 64"><circle cx="32" cy="32" r="28" class="rim"/><circle cx="32" cy="32" r="28" class="ring" pathLength="100"/><path d="M23 23l18 18M41 23L23 41"/></svg>';e.append(el('pages'),x)}
  e.querySelector('.pages').replaceChildren(...PAGES.map((_,i)=>el(i===page?'on':'')))};
/** by: 1 the next page comes from the right, -1 from the left, 0 the new picture grows out of the old one, nothing: at once. */
function drawPage(by){
  const w=$('week'),old=sheet;PAGES[page]();sheet=fresh;w.prepend(sheet);trim(w);
  w.querySelectorAll('.sheet').forEach(s=>{if(s!==sheet&&(s!==old||by===undefined))s.remove()});if(!old||by===undefined)return;
  const from=drag;drag=0;
  old.animate([{transform:`translateX(${from}px)`,opacity:1},{transform:`translateX(${from-by*300}px)`,opacity:0}],{duration:by?420:700,easing:SOFT,fill:'forwards'}).onfinish=()=>old.remove();
  sheet.animate([{transform:`translateX(${by*300+from}px)`,opacity:0},{transform:'none',opacity:1}],{duration:by?520:700,easing:SOFT})}
let drag=0;
function closeWeek(){clearInterval(film);rest();clearInterval(turner);$('week').className=''}
/** The ring fills in the time that is left. */
let filling;
function stay(ms=10000){clearTimeout(shut);shut=setTimeout(closeWeek,ms);if(filling)filling.cancel();filling=$('week').querySelector('.ring').animate([{strokeDashoffset:100},{strokeDashoffset:0}],{duration:ms,fill:'forwards'})}
function rest(){clearTimeout(shut);if(filling)filling.cancel()}
function turn(by){page=(page+by+PAGES.length)%PAGES.length;play();drawPage(by)}
function week(){page=0;play();clearInterval(turner);$('week').className='on';drawPage();stay()}
/** In the evening nobody touches it: the pages turn by themselves, nine seconds each, and it closes after the last. */
function show(){week();stay(PAGES.length*9000);let n=0;turner=setInterval(()=>{if(++n<PAGES.length)turn(1)},9000)}
/** The page follows the finger; a short pull lets it spring back, a touch without a pull goes on to the next. */
{let from=null;const w=$('week');
  w.addEventListener('pointerdown',e=>{if(e.target.closest('.close'))return closeWeek();from=[e.clientX,e.clientY];drag=0;clearInterval(turner);clearInterval(film);rest()});
  w.addEventListener('pointermove',e=>{if(!from)return;drag=(e.clientX-from[0])*.8;if(Math.abs(drag)>6)sheet.style.transform=`translateX(${drag}px)`});
  const up=e=>{if(!from)return;const dx=e.type==='pointerup'?e.clientX-from[0]:0;from=null;stay();
    if(Math.abs(dx)>=45)turn(dx>0?-1:1);else if(e.type==='pointerup'&&Math.abs(dx)<12)turn(1);
    else{sheet.animate([{transform:`translateX(${drag}px)`},{transform:'none'}],{duration:300,easing:SOFT});sheet.style.transform='';drag=0;play()}};
  w.addEventListener('pointerup',up);w.addEventListener('pointercancel',up)}
