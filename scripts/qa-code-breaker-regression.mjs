import assert from 'node:assert/strict';
import {mkdirSync,writeFileSync} from 'node:fs';
const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'playwright');
const base=process.env.BASE_URL||'http://localhost:3000',api=process.env.BATTLE_API_URL||'http://localhost:8080';
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
const report=[],errors=[];mkdirSync('artifacts/code-breaker/regression',{recursive:true});
try{for(const slug of (process.env.REGRESSION_GAMES?.split(',')||['bhajan-battle','maths-mayhem','dots-and-boxes','rapid-fire','ultimate-tic-tac-toe'])){
  const contexts=await Promise.all([1440,390].map(width=>browser.newContext({viewport:{width,height:1000}}))),[a,b]=await Promise.all(contexts.map(c=>c.newPage()));
  for(const p of [a,b]){p.setDefaultTimeout(25000);p.on('pageerror',e=>errors.push(e.message));}
  await a.goto(`${base}/games/${slug}`,{waitUntil:'networkidle'});await a.getByRole('button',{name:'CREATE A ROOM',exact:true}).click();await a.getByLabel('YOUR NAME',{exact:true}).fill('Regression Host');await a.getByRole('button',{name:'CREATE YOUR ROOM',exact:true}).click();await a.waitForURL('**/room/*');await a.getByText('Connected',{exact:true}).first().waitFor();
  await b.goto(a.url());await b.getByLabel('YOUR NAME',{exact:true}).fill('Regression Guest');await b.getByRole('button',{name:/^JOIN/}).click();await b.getByText('Connected',{exact:true}).first().waitFor().catch(async e=>{console.error(await b.locator('body').innerText());await b.screenshot({path:'artifacts/code-breaker/regression-join-failure.png',fullPage:true});throw e;});
  const g=await a.evaluate(()=>JSON.parse(sessionStorage.getItem(Object.keys(sessionStorage).find(k=>/^(battle|bhajan|maths|dots|rapidfire|uttt):/.test(k)))));
  assert.ok(g,'Membership stored');await b.getByRole('button',{name:/MARK ME READY/}).click();await a.getByRole('button',{name:/^START/}).click();
  let state;const until=Date.now()+20000;while(Date.now()<until){const r=await fetch(`${api}/api/v1/${slug}/rooms/${g.roomCode}`,{headers:{Authorization:`Bearer ${g.token}`}});assert.equal(r.status,200);state=await r.json();if(['QUESTION_ACTIVE','IN_PROGRESS'].includes((state.state||state.status)))break;await new Promise(r=>setTimeout(r,700));}
  assert.ok(['QUESTION_ACTIVE','IN_PROGRESS'].includes((state.state||state.status)),`${slug}: ${(state.state||state.status)}`);
  for(const [p,width] of [[a,1440],[b,390]]){assert.equal(await p.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false);await p.screenshot({path:`artifacts/code-breaker/regression/${slug}-${width}.png`,fullPage:true});}
  report.push({game:slug,created:true,joined:true,started:true,state:(state.state||state.status)});console.log(slug,'passed');await Promise.all(contexts.map(c=>c.close()));
}assert.deepEqual(errors,[]);writeFileSync('artifacts/code-breaker/regression-report.json',JSON.stringify({games:report,errors},null,2));}finally{await browser.close();}
