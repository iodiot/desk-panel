/** Once an hour, for a minute: a quote, a formula or a piece of code, in turn. A touch closes it; an important alert lies on top. */
const QUOTES=[
["I have made this longer than usual because I have not had time to make it shorter.","Blaise Pascal, 1657"],
["If I have seen further it is by standing on the shoulders of giants.","Isaac Newton, 1675"],
["Simplicity is prerequisite for reliability.","Edsger Dijkstra, 1975"],
["Premature optimization is the root of all evil.","Donald Knuth, 1974"],
["The purpose of computing is insight, not numbers.","Richard Hamming, 1962"],
["The unexamined life is not worth living.","Socrates, in Plato's Apology"],
["We suffer more often in imagination than in reality.","Seneca, Letters to Lucilius"],
["Caminante, no hay camino, se hace camino al andar.","Antonio Machado, 1912 · Walker, there is no path, the path is made by walking"],
["El sueño de la razón produce monstruos.","Francisco de Goya, 1799 · The sleep of reason produces monsters"],
["What I cannot create, I do not understand.","Richard Feynman, on his blackboard, 1988"],
["The Analytical Engine weaves algebraical patterns just as the Jacquard loom weaves flowers and leaves.","Ada Lovelace, 1843"],
["We can only see a short distance ahead, but we can see plenty there that needs to be done.","Alan Turing, 1950"],
["Борітеся — поборете!","Тарас Шевченко, 1845 · Keep fighting and you will win"]];
const FORMULAS=[
["<i>e</i><sup><i>iπ</i></sup> + 1 = 0","Euler's identity: five famous constants in one line"],
["1 + <b>1/4</b> + <b>1/9</b> + <b>1/16</b> + … = <b>π²/6</b>","The Basel problem, solved by Euler in 1734"],
["1 − <b>1/3</b> + <b>1/5</b> − <b>1/7</b> + … = <b>π/4</b>","The odd numbers know about the circle"],
["<i>φ</i> = 1 + <b>1/φ</b>","The golden ratio, 1.618…, defined through itself"],
["<i>V</i> − <i>E</i> + <i>F</i> = 2","Corners, edges and faces of any convex solid. A cube: 8 − 12 + 6"],
["<i>E</i>² = (<i>mc</i>²)² + (<i>pc</i>)²","The full version of E = mc², for things that move"],
["<i>H</i> = −Σ <i>p</i> log<sub>2</sub> <i>p</i>","Shannon's entropy: how many bits of surprise a message holds"],
["<i>P</i>(<i>A</i>|<i>B</i>) = <b>P(B|A) · P(A)/P(B)</b>","Bayes: how to change your mind by exactly the right amount"],
["<i>iħ</i> <b>∂ψ/∂t</b> = <i>Ĥψ</i>","The Schrödinger equation: how the quantum world moves"],
["<i>x</i><sub>n+1</sub> = <i>r x</i><sub>n</sub>(1 − <i>x</i><sub>n</sub>)","The logistic map: past r ≈ 3.57 this simple rule turns into chaos"],
["1 + 2 + 3 + … + <i>n</i> = <b>n(n + 1)/2</b>","From 1 to 100 that makes 5050"],
["<i>S</i> = <i>k</i> log <i>W</i>","Boltzmann's entropy, carved on his gravestone"],
["0.999… = 1","Not almost. Exactly"],
["<i>t′</i> = <b>t/√(1 − v²/c²)</b>","A moving clock runs slow. GPS has to correct for it"]];
const CODE=[
["def gcd(a, b):\n    while b:\n        a, b = b, a % b\n    return a","Euclid, about 300 BC. Still in every computer"],
["bool isPowerOfTwo(unsigned n) {\n    return n && !(n & (n - 1));\n}","Subtracting one flips the lowest set bit and all below it"],
["alive = n == 3 || (alive && n == 2);","Conway's Game of Life. This line can run any computer program"],
["qsort []     = []\nqsort (p:xs) = qsort [x | x <- xs, x < p]\n            ++ [p] ++\n               qsort [x | x <- xs, x >= p]","Quicksort in Haskell: it reads like its own definition"],
["for (let i = a.length - 1; i > 0; i--) {\n  const j = Math.floor(Math.random() * (i + 1));\n  [a[i], a[j]] = [a[j], a[i]];\n}","Fisher–Yates: a fair shuffle in one pass"],
["int mid = lo + (hi - lo) / 2;","Not (lo + hi) / 2: that one overflows. Java had the bug for nine years"],
["a ^= b;\nb ^= a;\na ^= b;","Swaps two numbers without a third variable"],
["def fib():\n    a, b = 0, 1\n    while True:\n        yield a\n        a, b = b, a + b","Endless Fibonacci in five lines"],
["while (fast && fast->next) {\n    slow = slow->next;\n    fast = fast->next->next;\n    if (slow == fast) return true;\n}","The tortoise and the hare find a loop in a list"],
["const Y = f => (x => x(x))(x => f(y => x(x)(y)));","The Y combinator: recursion where nothing has a name"],
["i = 0x5f3759df - (i >> 1);","1/√x without dividing, from Quake III. The magic number is the trick"],
["let evens = (1...10).filter { $0.isMultiple(of: 2) }","Swift: the closure needs neither a name nor a return"]];
const TINT={Quote:['#7a3550','#5b3a1e'],Formula:['#1d5f6b','#2b3f7a'],Code:['#2c6a3c','#4b3f7f']};
/** Just enough colour for a few lines of any language. */
function paint(code){const out=document.createElement('pre'),K=/^(def|while|return|yield|for|let|const|int|bool|unsigned|if|True|true|true)$/;
  for(const m of code.matchAll(/[A-Za-z_]\w*|0x[\da-f]+|\d+|[^\w\s]+|\s+/g)){const s=document.createElement('span'),t=m[0];s.textContent=t;
    s.className=K.test(t)?'k':/^\d/.test(t)?'n':/^[A-Za-z_]/.test(t)?(code[m.index+t.length]==='('?'f':''):/\S/.test(t)?'o':'';out.append(s)}return out}
function fraction(html){return html.replace(/<b>(.*?)<\/b>/g,(_,f)=>{const i=f.lastIndexOf('/',f.includes('√')?f.indexOf('√'):f.length),up=f.slice(0,i),down=f.slice(i+1);
  return `<span class="frac"><span>${up}</span><span>${down}</span></span>`})}
let pauseEnd;
function pause(kind,n,quiet){
  const box=$('pause'),[a,b]=TINT[kind],list={Quote:QUOTES,Formula:FORMULAS,Code:CODE}[kind],[body,note]=list[n%list.length],main=el('body '+kind);
  if(kind==='Code')main.append(paint(body));else if(kind==='Formula')main.innerHTML=fraction(body);else main.textContent=body;
  box.style.setProperty('--a',a);box.style.setProperty('--b',b);box.replaceChildren(el('kind',time(Date.now())+' · '+kind),main,el('note',note));box.className='on';
  // As large as fits: from across the room size matters more than anything.
  let size={Quote:56,Formula:84,Code:40}[kind];do main.style.fontSize=size+'px';while((main.scrollWidth>main.clientWidth||box.lastChild.getBoundingClientRect().bottom-box.firstChild.getBoundingClientRect().top>box.clientHeight-50)&&(size-=2)>18);
  if(!quiet&&!showing)bell();clearTimeout(pauseEnd);pauseEnd=setTimeout(()=>box.className='',60000);
}
let lastHour=null;
function hourly(){const t=time(Date.now()),h=+t.slice(0,2);if(lastHour===null)lastHour=t.slice(3)==='00'?-1:h;if(h===lastHour)return;lastHour=h;
  if(t.slice(3)>'01'||h<7||h>21||document.hidden)return;
  const days=Math.floor(Date.parse(iso(Date.now()))/864e5);pause(['Quote','Formula','Code'][(h-7)%3],days*5+Math.floor((h-7)/3))}
