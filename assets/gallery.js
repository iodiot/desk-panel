/** The statistics, four pages: the week, the room, the half-hours, the ridges. A swipe or a touch turns them; the cross, or half a minute, closes. */
let heat={},page=0,shut,turner;
function setHeat(json){heat=JSON.parse(json);if($('week').className&&page)drawPage()}
const rgb=c=>[1,3,5].map(i=>parseInt(c.slice(i,i+2),16)),mixed=(a,b,t)=>{const p=rgb(a),q=rgb(b);return`rgb(${p.map((v,i)=>Math.round(v+(q[i]-v)*t))})`};
const glow=t=>t<.35?mixed('#2a2621','#6f97c9',t/.35):t<.7?mixed('#6f97c9','#e3a857',(t-.35)/.35):mixed('#e3a857','#fff0d2',Math.min(1,(t-.7)/.3));
const head=(title,side)=>{const e=el('title');e.append(el('',title),el('',side));return e};
const sum=l=>l.reduce((a,b)=>a+b,0),slots=t=>(heat[iso(t)]||{slots:[]}).slots,dayName=(t,n)=>`<text x="44" y="Y" class="${n===6?'now':''}">${weekday(t)}</text>`;
/** Movement between six and ten in the evening, n values. The level that counts as a lot comes from the busiest tenth, so one wild moment doesn't dim the rest. */
function series(t,n){const s=slots(t),per=192/n;return[...Array(n)].map((_,i)=>{let v=0;for(let k=Math.round(i*per);k<Math.round((i+1)*per);k++)v+=s[72+k]||0;return v})}
function level(all){const l=all.filter(v=>v>0).sort((a,b)=>a-b);return l.length?l[Math.floor(l.length*.92)]:1}
const clockOf=(i,n)=>{const m=360+i*960/n;return Math.floor(m/60)+':'+String(m%60).padStart(2,'0')};
const picture=(title,side,svg)=>{const box=document.createElement('div');box.className='picture';box.innerHTML=`<svg viewBox="0 0 915 412">${svg}</svg>`;$('week').replaceChildren(head(title,side),box)};
const hoursBelow=(x0,step)=>[6,10,14,18,22].map((h,i)=>`<text x="${x0+i*step}" y="398" class="now" text-anchor="middle">${h}</text>`).join('');
const soon='Collecting, come back later';
function drawRoom(){
  let title='The room today',cells=(heat[iso(Date.now())]||{}).cells||[];
  // A day that has barely begun says little: then the whole week.
  if(sum(cells)<600){const all=Object.keys(heat).sort().slice(-7).map(d=>heat[d].cells);if(all.length>1){cells=all[0].map((_,i)=>sum(all.map(c=>c[i])));title='The room this week'}}
  const top=Math.max(1,level(cells)*1.25);let o='',cx=0,total=sum(cells);
  for(let y=0;y<24;y++)for(let x=0;x<32;x++){const n=cells[y*32+x]||0,v=Math.min(1,Math.sqrt(n/top));cx+=n*x;
    o+=`<circle cx="${44+25.8*(x+.5)}" cy="${80+13.2*(y+.5)}" r="${v<.12?1.3:(1.5+v*6.3).toFixed(1)}" fill="${v<.12?'#3d372f':glow(v)}"/>`}
  const side=cx/total/31;picture(title,!total?soon:side<.38?'mostly on the left':side>.62?'mostly on the right':'mostly in the middle',o)}
function drawHalves(){
  const days=lastDays(0),rows=days.map(t=>series(t,32)),top=level(rows.flat()),by=[...Array(32)].map((_,i)=>sum(rows.map(r=>r[i]))),best=by.indexOf(Math.max(...by)),liveliest=rows.map(sum),n=liveliest.indexOf(Math.max(...liveliest)),some=sum(by)>0;let o='';
  days.forEach((t,d)=>{const y=108+d*38;o+=dayName(t,d).replace('Y',y+9);rows[d].forEach((v,i)=>{const w=Math.min(1,Math.sqrt(v/top));o+=`<circle cx="${132+i*23.400}" cy="${y}" r="${v?(2+w*9.500).toFixed(1):1.600}" fill="${v?glow(w*.95):'#4d463c'}"/>`})});
  picture(some?'Liveliest at '+clockOf(best,32):'When you move',some?weekday(days[n],'long')+' most of all':soon,o+hoursBelow(120.300,187.200))}
function drawRidges(){
  const days=lastDays(0),raw=days.map(t=>series(t,96)),rows=raw.map(r=>r.map((_,i)=>(r[i-1]||0)*.25+r[i]*.5+(r[i+1]||0)*.25)),top=level(rows.flat()),all=sum(raw.flat());let o='';
  days.forEach((t,d)=>{const y=152+d*35,p=rows[d].map((v,i)=>[132+i*7.810,y-Math.min(1.150,Math.sqrt(v/top))*58]);let l='M'+p[0].map(v=>v.toFixed(1));
    for(let i=1;i<p.length;i++)l+=`Q${p[i-1].map(v=>v.toFixed(1))} ${((p[i-1][0]+p[i][0])/2).toFixed(1)} ${((p[i-1][1]+p[i][1])/2).toFixed(1)}`;
    o+=`<path d="${l}V${y+5}H132z" fill="#000"/><path d="${l}" fill="none" stroke="${d===6?'#e3a857':'#b98a4c'}" stroke-width="${d===6?6:4}" stroke-linejoin="round" stroke-linecap="round"/>`+dayName(t,d).replace('Y',y+7)});
  picture('Seven days',all?'every day a skyline':soon,o+hoursBelow(132,186))}
const PAGES=[drawWeek,drawRoom,drawHalves,drawRidges];
function drawPage(){PAGES[page]();const x=document.createElement('button'),dots=el('pages');x.className='close';x.setAttribute('aria-label','Close');x.innerHTML='<svg viewBox="0 0 24 24"><path d="M5 5l14 14M19 5L5 19"/></svg>';
  PAGES.forEach((_,i)=>dots.append(el(i===page?'on':'')));$('week').append(dots,x)}
function closeWeek(){clearTimeout(shut);clearInterval(turner);$('week').className=''}
function stay(){clearTimeout(shut);shut=setTimeout(closeWeek,30000)}
function turn(by){page=(page+by+PAGES.length)%PAGES.length;drawPage()}
function week(){page=0;clearInterval(turner);$('week').className='on';drawPage();stay()}
/** In the evening nobody touches it: the pages turn by themselves, seven seconds each, and it closes after the last. */
function show(){week();let n=0;turner=setInterval(()=>{if(++n<PAGES.length)turn(1);else closeWeek()},7000)}
{let from=null;const w=$('week');
  w.addEventListener('pointerdown',e=>{from=[e.clientX,e.clientY]});
  w.addEventListener('pointerup',e=>{if(!from)return;const dx=e.clientX-from[0];from=null;clearInterval(turner);if(e.target.closest('.close'))return closeWeek();stay();turn(dx>45?-1:1)});
  w.addEventListener('pointercancel',()=>from=null)}
