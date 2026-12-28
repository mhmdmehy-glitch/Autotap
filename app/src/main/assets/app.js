const $=id=>document.getElementById(id), vid=$('vid');
const CH={kab:{n:'الكبسولة',l:'Egyptian colloquial Arabic',med:true,c:'#22d3ee'},pk:{n:'Pflege Klar',l:'German',med:true,c:'#34d399'},ar:{n:'عربي عامة',l:'Egyptian colloquial Arabic',med:false,c:'#f472b6'},en:{n:'English',l:'English',med:false,c:'#fbbf24'}};
const CHECKS=[['hook','أول ٣ ثواني: الفيديو عن إيه وليه أكمل'],['truth','المعلومة صح والشرح مفهوم'],['solve','لو فيه مشكلة، حلها واضح (أو مفيش مشكلة)'],['match','كل لقطة بتشرح الكلام في نفس اللحظة'],['human','عنصر بشري وحركة حقيقية'],['fill','مالي الشاشة، والطويلة فيها المقدمة والخاتمة المعتمدين'],['voice','سمعت النطق: طبيعي ومفيش كلمة مقطوعة'],['music','الموسيقى بتوطى تحت الكلام، وحوار الممرض والمريض من غيرها'],['text','النص مقروء تحت وفي النص، من غير عنوان ثابت فوق'],['brand','اللوجو فوق شمال وبألوان القناة'],['spell','مفيش غلط ولا كتابة مقصوصة، والغلاف والكابشن مناسبين لو مطلوبين'],['rights','حقوق اللقطات والصوت والموسيقى'],['aimark','علامة الـAI موجودة لو مطلوبة'],['dup','دي النسخة الصح ومش مكررة'],['platform','فحص المنصة اتعمل']];
let V=null,S=fresh(),last=null;
function fresh(){return{checks:{},issues:[],seen:[],ai:false,claims:[],caption:'',srcok:false,source:''}}
const mmss=t=>String(Math.floor(t/60)).padStart(2,'0')+':'+String(Math.floor(t%60)).padStart(2,'0');
const secs=s=>String(s).split(':').reduce((a,b)=>a*60+(+b||0),0);
function el(tag,text,cls,fn){const e=document.createElement(tag);if(text!=null)e.textContent=text;if(cls)e.className=cls;if(fn)e.onclick=fn;return e}
function store(k,v){try{if(v===undefined)return JSON.parse(localStorage.getItem(k));localStorage.setItem(k,JSON.stringify(v))}catch(e){return null}}
function tab(n){for(let i=0;i<5;i++)$('t'+i).classList.toggle('show',i==n);if(n==2)history_();scrollTo(0,0)}
function status(t){$('status').textContent=t}
window.onStatus=t=>{document.body.classList.add('busy');status(t);$('info').textContent=t};
window.onError=t=>{document.body.classList.remove('busy');status(t);alert(t)};
window.onVideo=j=>{const o=JSON.parse(j);document.body.classList.remove('busy');V=o;last=null;
  const d=store('d:'+o.hash);S=d||fresh();S.seen=S.seen||[];
  $('kind').value=o.w>o.h?'long':'short';vid.src=o.url;$('player').hidden=false;$('source').value=S.source;
  const old=(store('log')||[]).filter(x=>x.hash==o.hash||x.name==o.name);
  let t=`${o.name} — ${o.w}×${o.h} — ${mmss(o.duration)}\nبصمة: ${o.hash.slice(0,12)}`;
  if(old.some(x=>x.hash==o.hash))t+='\n⚠️ نفس الملف ده اتراجع قبل كده (شوف السجل)';
  else if(old.length)t+='\n⚠️ نفس الاسم بس نسخة مختلفة: الحكم القديم ما يسريش';
  $('info').textContent=t;$('info').style.whiteSpace='pre-line';status('');render();
  const r=Native.saved(o.hash);if(r&&!S.ai)onAI(r)};
window.onLink=u=>{V={link:u,name:u,hash:'link:'+u};last=null;S=fresh();vid.removeAttribute('src');vid.load();$('player').hidden=true;
  $('info').textContent='لينك يوتيوب: ينفع فحص سريع بس. الـPASS محتاج تفتح ملف النسخة نفسه.';render()};
window.pauseVideo=()=>vid.pause();
/* watch gate: a second counts only when played continuously with sound */
vid.ontimeupdate=()=>{const t=vid.currentTime;
  if(last!=null&&!vid.paused&&!vid.seeking&&t>last&&t-last<1&&!vid.muted&&vid.volume>0&&Native.volume()>0&&vid.playbackRate<=1.5){
    for(let q=Math.floor(last*4);q<=Math.floor(t*4);q++)S.seen[q]=1;render(true)}
  last=t};
vid.onseeking=()=>last=null;vid.onpause=()=>{last=null;draft()};
vid.onended=()=>{if(last!=null&&vid.duration-last<1){for(let q=Math.floor(last*4);q<vid.duration*4;q++)S.seen[q]=1}render()};
function coverage(end){if(!V||!V.duration)return 0;const n=Math.max(1,Math.floor(Math.min(end||V.duration,V.duration)*4));let c=0;for(let i=0;i<n;i++)if(S.seen[i])c++;return c/n}
function hook(){vid.currentTime=0;vid.play();const stop=()=>{if(vid.currentTime>=3){vid.pause();vid.removeEventListener('timeupdate',stop)}};vid.addEventListener('timeupdate',stop)}
function guides(){document.querySelectorAll('.guide').forEach(g=>g.hidden=!g.hidden)}
function addIssue(sev){const t=vid.currentTime;vid.pause();const p=prompt('اكتب العيب عند '+mmss(t));if(!p)return;const f=prompt('المطلوب يتصلح؟')||'';
  S.issues.push({time:mmss(t),severity:sev,problem:p,fix:f,state:'yes'});render()}
function analyze(){if(!V)return alert('اختار فيديو الأول');const c=CH[$('ch').value];
  const p=`You are a strict pre-publish video QA reviewer. Watch AND listen to the whole video.
Channel: ${c.n}. Spoken language must be ${c.l}. Format: ${$('kind').value=='short'?'vertical short/reel 9:16':'long episode 16:9 with intro and outro'}.
Check: (1) first 3 seconds make the topic and reason to keep watching clear; facts, clarity, a clear solution if a problem is shown. (2) every shot matches what is said at that moment; a human element and real motion, not only static cards and zooms; fills the screen. (3) pronunciation (natural Egyptian colloquial for Arabic, correct German or English), cut words, audio out of sync, music not ducked under speech, any music under nurse-patient dialogue. (4) on-screen text readable on a phone, placed lower-middle, no fixed title at the top, logo top left, spelling mistakes, cropped text.
Report only what you actually observe, with the timestamp. If unsure, say so inside the problem text. Do not invent defects. "major" = affects understanding or breaks a rule above; "minor" = cosmetic.
List every medical or factual claim that needs a source. Write all text in ${$('lang').value}.
Reply with JSON only: {"issues":[{"time":"MM:SS","severity":"major|minor","problem":"","fix":""}],"claims":[{"time":"MM:SS","claim":""}],"caption":"suggested title and caption in ${c.l}"}`;
  vid.pause();onStatus('بنبدأ…');const rules=Native.rules();
  Native.analyze(p+(rules?'\nAlso check the video against these team rules and report every violation with its rule number:\n'+rules:''),$('model').value.trim(),V.hash)}
window.onAI=j=>{document.body.classList.remove('busy');const o=JSON.parse(j);if(!V||o.tag!=V.hash)return status('النتيجة كانت لفيديو تاني، افحص من جديد');
  let r;try{r=JSON.parse(o.text);if(!Array.isArray(r.issues))throw 0}catch(e){return onError('الرد مش مفهوم، جرّب تاني')}
  S.issues=S.issues.filter(i=>!i.byAI).concat(r.issues.map(i=>({time:String(i.time),severity:i.severity=='minor'?'minor':'major',problem:String(i.problem),fix:String(i.fix||''),byAI:true,state:'new'})));
  S.claims=r.claims||[];S.caption=String(r.caption||'');S.ai=true;status(`خلص: ${r.issues.length} ملاحظة. راجع كل واحدة وأكدها أو ارفضها.`);render()};
function sizeProblem(){if(!V||!V.w)return'';const a=$('kind').value=='short',W=a?1080:1920,H=a?1920:1080;
  return V.w<W||V.h<H||Math.abs(V.w/V.h-W/H)>.01?`المقاس ${V.w}×${V.h} والمطلوب ${W}×${H}`:''}
const hardProblems=()=>[sizeProblem(),V&&V.audio].filter(Boolean);
function judge(){const med=CH[$('ch').value].med;
  const bad=S.issues.filter(i=>i.severity=='major'&&i.state=='yes').map(i=>`${i.time} ${i.problem} ← ${i.fix}`);
  hardProblems().reverse().forEach(p=>bad.unshift('00:00 '+p));
  CHECKS.forEach(c=>{if(S.checks[c[0]]=='bad')bad.push('بند: '+c[1])});
  const miss=[];
  if(!V)miss.push('مفيش فيديو');else if(V.link)miss.push('ملف النسخة اللي هتتنشر');else{
    if(coverage()<.98)miss.push(`مشاهدة بالصوت (${Math.round(coverage()*100)}%)`);
    if(coverage(3)<.9)miss.push('أول ٣ ثواني بالصوت')}
  const n=S.issues.filter(i=>i.severity=='major'&&i.state=='new').length;if(n)miss.push(`${n} عيوب من الفحص لسه ما أكدتهاش`);
  const left=CHECKS.filter(c=>!S.checks[c[0]]);if(left.length)miss.push('بنود: '+left.map(c=>c[1]).join(' | '));
  if(med&&(!S.srcok||!S.source.trim()))miss.push('تأكيد المصدر الطبي');
  return bad.length?{k:0,t:'محتاج تعديل',l:bad,miss}:miss.length?{k:1,t:'المراجعة ناقصة',l:miss,miss}:{k:2,t:'PASS ✅',l:['للنسخة دي بس، ومش معناه إنها اتجدولت'],miss}}
function draft(){if(V&&!V.link)store('d:'+V.hash,S)}
function render(light){const c=CH[$('ch').value];document.documentElement.style.setProperty('--c',c.c);$('med').hidden=!c.med;
  const j=judge(),v=$('verdict');v.textContent=j.t;v.className='card v'+j.k;
  const bar=$('bar'),N=60;while(bar.children.length<N)bar.appendChild(el('i'));
  if(V&&V.duration)for(let i=0;i<N;i++){const a=Math.floor(i*V.duration*4/N),b=Math.max(a+1,Math.floor((i+1)*V.duration*4/N));let s=0;for(let q=a;q<b;q++)if(S.seen[q])s++;bar.children[i].style.background=s>=(b-a)*.9?'#22c55e':'#555'}
  $('cov').textContent='اتشاف بالصوت: '+Math.round(coverage()*100)+'%';if(light)return;
  $('srcok').className='sm'+(S.srcok?' on':'');
  const L=$('issues');L.textContent='';hardProblems().forEach(p=>L.appendChild(el('div','🔴 00:00 '+p,'item')));
  S.issues.slice().sort((a,b)=>secs(a.time)-secs(b.time)).forEach(i=>{const d=el('div',null,'item');
    d.appendChild(el('button','⏱ '+i.time,'sm',()=>{if(V&&!V.link){vid.currentTime=Math.max(0,secs(i.time)-1);vid.play();$('player').scrollIntoView()}}));
    d.appendChild(el('div',(i.severity=='major'?'🔴 ':'🟡 ')+i.problem+(i.byAI?' (من الفحص)':'')));if(i.fix)d.appendChild(el('small','المطلوب: '+i.fix));
    const r=el('div');r.appendChild(el('button','عيب فعلاً','sm'+(i.state=='yes'?' bad':''),()=>{i.state='yes';render()}));
    r.appendChild(el('button','مش عيب','sm'+(i.state=='no'?' on':''),()=>{i.state='no';render()}));d.appendChild(r);L.appendChild(d)});
  if(!L.children.length)L.appendChild(el('small',S.ai?'الفحص مالقاش عيوب. ده مش PASS لوحده.':'لسه مفيش فحص'));
  $('extra').hidden=!S.ai;const x=$('ai');x.textContent='';S.claims.forEach(q=>x.appendChild(el('div',`❓ ${q.time} ${q.claim}`,'item')));if(S.caption)x.appendChild(el('div','📝 '+S.caption,'item'));
  const C=$('checks');C.textContent='';CHECKS.forEach(k=>{const d=el('div',k[1],'item'),r=el('div');
    [['ok','تمام','on'],['bad','عيب','bad']].forEach(o=>r.appendChild(el('button',o[1],'sm'+(S.checks[k[0]]==o[0]?' '+o[2]:''),()=>{S.checks[k[0]]=S.checks[k[0]]==o[0]?'':o[0];render()})));d.appendChild(r);C.appendChild(d)});
  draft()}
function report(){const j=judge();return[j.t,V?V.name:'',V?'بصمة: '+V.hash.slice(0,16):'',CH[$('ch').value].n,new Date().toLocaleString('ar-EG'),'',...j.l,...(j.k==0&&j.miss.length?['','ناقص كمان:',...j.miss]:[]),...S.issues.filter(i=>i.severity=='minor'&&i.state!='no').map(i=>`ملاحظة ${i.time} ${i.problem}`),S.source?'المصدر: '+S.source:''].join('\n')}
function save(){if(!V)return;const l=store('log')||[];l.unshift({name:V.name,hash:V.hash,text:report()});store('log',l.slice(0,100));alert('اتحفظ')}
function history_(){const h=$('hist');h.textContent='';(store('log')||[]).forEach(x=>{const d=el('div',x.text,'item');d.style.whiteSpace='pre-line';h.appendChild(d)});if(!h.children.length)h.textContent='فاضي'}
$('ch').onchange=$('kind').onchange=()=>render();
$('source').oninput=()=>{S.source=$('source').value;S.srcok=false;render()};
['model','lang'].forEach(k=>{const v=store(k);if(v)$(k).value=v;$(k).onchange=()=>store(k,$(k).value)});
document.addEventListener('touchstart',e=>{const c=e.target.closest('.card');if(!c||c.id=='verdict'||c.id=='player'||c.offsetHeight>420)return;const r=c.getBoundingClientRect(),p=e.touches[0];
  c.style.transform=`perspective(700px) rotateY(${((p.clientX-r.left)/r.width-.5)*8}deg) rotateX(${(.5-(p.clientY-r.top)/r.height)*8}deg)`;setTimeout(()=>c.style.transform='',350)},{passive:true});
function rulesInfo(){const r=Native.rules();$('rulesinfo').textContent=r?`✅ متحمّل (${r.split('\n').length} سطر)`:'⚠️ لسه مفيش قواعد، والبوت مش هيدي حكم من غيرها'}
window.onRules=()=>{rulesInfo();alert('القواعد اتحفظت')};
function startBot(){const e=Native.startBot($('token').value,$('chan').value,$('botmodel').value,$('bots').checked);$('token').value='';if(e)alert(e);else{store('botmodel',$('botmodel').value);store('bots',$('bots').checked)}}
$('chan').value=Native.botChannel();if(store('botmodel'))$('botmodel').value=store('botmodel');$('bots').checked=!!store('bots');
rulesInfo();setInterval(()=>$('botst').textContent=Native.botStatus(),2000);
render();Native.ready();
