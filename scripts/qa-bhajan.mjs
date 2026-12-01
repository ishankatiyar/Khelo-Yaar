import { readFileSync, mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright');
const base = process.env.BASE_URL || 'http://localhost:3000';
const api = process.env.BATTLE_API_URL || 'http://localhost:8080';
const seed = JSON.parse(readFileSync('backend/data/questions.json','utf8'));
const answers = new Map(seed.map(q => [q.id,q.options.find(o=>o.correct).id]));
mkdirSync('artifacts/bhajan',{recursive:true});
const browser = await chromium.launch({ executablePath:process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe', headless:true });
const errors=[];
const contextA=await browser.newContext({viewport:{width:1440,height:1000}});
const contextB=await browser.newContext({viewport:{width:390,height:900}});
const a=await contextA.newPage();const b=await contextB.newPage();a.setDefaultTimeout(15000);b.setDefaultTimeout(15000);
for(const p of [a,b])p.on('pageerror',error=>errors.push(error.message));
async function screenshot(page,name){await page.evaluate(()=>document.fonts.ready);assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'Horizontal overflow');await page.screenshot({path:`artifacts/bhajan/${name}.png`,fullPage:true});}
async function guest(page){return page.evaluate(()=>JSON.parse(sessionStorage.getItem(Object.keys(sessionStorage).find(k=>k.startsWith('bhajan:')))));}
async function state(g){const response=await fetch(`${api}/api/v1/bhajan-battle/rooms/${g.roomCode}`,{headers:{Authorization:`Bearer ${g.token}`}});assert.equal(response.status,200);return response.json();}
async function waitState(g,predicate){const end=Date.now()+45000;while(Date.now()<end){const s=await state(g);if(predicate(s))return s;await new Promise(r=>setTimeout(r,350));}throw new Error('Timed out waiting for game state');}
async function select(page,s,correct){const option=s.question.options.find(o=>correct?o.id===answers.get(s.question.id):o.id!==answers.get(s.question.id));await page.getByRole('button').filter({has:page.getByText(option.text,{exact:true})}).click();}
try {
  for(const width of [1440,1024,768,390]){await a.setViewportSize({width,height:1000});await a.goto(`${base}/games/bhajan-battle`,{waitUntil:'networkidle'});await screenshot(a,`landing-${width}`);}
  await a.setViewportSize({width:1440,height:1000});await a.getByRole('button',{name:'CREATE A ROOM',exact:true}).click();
  await a.getByLabel('YOUR NAME',{exact:true}).fill('Aarav');await a.locator('#bb-questions').selectOption('1');await a.locator('#bb-timer').selectOption('15');await screenshot(a,'create-room');
  await a.getByRole('button',{name:'CREATE YOUR ROOM',exact:true}).click();await a.waitForURL('**/room/*');const ga=await guest(a);await a.getByText('Connected',{exact:true}).waitFor();
  await b.goto(a.url());await b.getByLabel('YOUR NAME',{exact:true}).fill('Meera');await b.getByRole('button',{name:'feather avatar',exact:true}).click();await b.getByRole('button',{name:'JOIN THE CIRCLE',exact:true}).click();await b.getByText('Connected',{exact:true}).waitFor();const gb=await guest(b);
  await a.getByRole('heading',{name:'Meera',exact:true}).waitFor();await screenshot(a,'lobby-desktop');await screenshot(b,'lobby-mobile');
  assert.equal(await a.getByRole('button',{name:'START THE BATTLE'}).isDisabled(),true);
  await b.getByRole('button',{name:'MARK ME READY'}).click();await a.getByRole('button',{name:'START THE BATTLE'}).click();
  let s=await waitState(ga,s=>s.state==='QUESTION_ACTIVE'&&s.round===1);
  assert.equal(s.question.correctOptionId,null);assert.equal(s.question.explanation,null);assert.equal(s.question.sourceReference,null);
  await a.locator('.bb-option').first().waitFor();await screenshot(a,'gameplay-desktop');await screenshot(b,'gameplay-mobile');
  for(const width of [1024,768]){await a.setViewportSize({width,height:1000});await screenshot(a,`gameplay-${width}`);}await a.setViewportSize({width:1440,height:1000});
  await select(b,s,false);await select(a,s,true);s=await waitState(ga,s=>s.state==='QUESTION_REVEAL');assert.equal(s.players.find(p=>p.id===ga.playerId).score,100);assert.equal(s.players.find(p=>p.id===gb.playerId).score,0);await screenshot(a,'answer-reveal');
  await waitState(ga,s=>s.state==='ROUND_TRANSITION');await a.getByText('ROUND 1 COMPLETE',{exact:true}).waitFor();await screenshot(a,'round-transition');
  s=await waitState(ga,s=>s.state==='QUESTION_ACTIVE'&&s.round===2);
  // Reload reconnects with the same token, roster entry and score.
  await b.reload();await b.getByText('Connected',{exact:true}).waitFor();assert.equal((await state(ga)).players.length,2);
  await select(a,s,false);await select(b,s,true);
  s=await waitState(ga,s=>s.state==='QUESTION_ACTIVE'&&s.round===3);assert.equal(s.contenders.length,2);await select(a,s,true);
  s=await waitState(ga,s=>s.state==='GAME_COMPLETED');assert.deepEqual(s.winners,[ga.playerId]);assert.equal(s.players.find(p=>p.id===ga.playerId).score,200);assert.equal(s.players.find(p=>p.id===gb.playerId).score,100);assert.equal(s.resultsSaved,true);
  await a.getByRole('heading',{name:'BHAKTI CHAMPION!'}).waitFor();await screenshot(a,'results-desktop');await screenshot(b,'results-mobile');
  const result=await fetch(`${api}/api/v1/bhajan-battle/games/${s.gameId}/results`,{headers:{Authorization:`Bearer ${ga.token}`}});assert.equal(result.status,200);assert.deepEqual((await result.json()).winners,[ga.playerId]);
  await a.getByRole('button',{name:'RETURN TO LOBBY',exact:true}).click();await b.getByRole('button',{name:'MARK ME READY'}).waitFor();assert.equal((await state(ga)).players.every(p=>p.score===0),true);
  await a.locator('.bb-room-top > a').click();await a.getByRole('button',{name:'CREATE A ROOM',exact:true}).click();await a.getByLabel('YOUR NAME',{exact:true}).fill('Fresh Player');
  await a.locator('#bb-category:not(:disabled)').waitFor();assert.equal(await a.getByRole('button',{name:'CREATE YOUR ROOM',exact:true}).isDisabled(),false);await a.keyboard.press('Escape');
  assert.deepEqual(errors,[]);
  const report={viewports:[1440,1024,768,390],twoIndependentBrowserContexts:true,rounds:2,tieBreak:true,reloadReconnect:true,persistedResults:true,errors};
  writeFileSync('artifacts/bhajan/browser-report.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));
} catch(error) {console.error('Browser failure:',error.message);await a.screenshot({path:'artifacts/bhajan/failure.png',fullPage:true});console.error((await a.locator('body').innerText()).slice(0,2000));throw error;} finally {await browser.close();}


