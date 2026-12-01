import { mkdirSync, writeFileSync } from 'node:fs';
import assert from 'node:assert/strict';
const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright');
const base=process.env.BASE_URL||'http://localhost:3000', api=process.env.BATTLE_API_URL||'http://localhost:8080';
mkdirSync('artifacts/dots',{recursive:true});
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
const ca=await browser.newContext({viewport:{width:1440,height:1000}}),cb=await browser.newContext({viewport:{width:390,height:900}});
const a=await ca.newPage(),b=await cb.newPage();for(const p of [a,b])p.setDefaultTimeout(15000);
const errors=[];for(const p of [a,b])p.on('pageerror',e=>errors.push(e.message));
const guest=p=>p.evaluate(()=>JSON.parse(sessionStorage.getItem(Object.keys(sessionStorage).find(k=>k.startsWith('dots:')))));
async function state(g){const r=await fetch(`${api}/api/v1/dots-and-boxes/rooms/${g.roomCode}`,{headers:{Authorization:`Bearer ${g.token}`}});assert.equal(r.status,200);return r.json();}
async function wait(g,condition){const until=Date.now()+20000;while(Date.now()<until){const s=await state(g);if(condition(s))return s;await new Promise(r=>setTimeout(r,250));}throw new Error('Timed out waiting for server state');}
async function shot(page,name){await page.evaluate(()=>document.fonts.ready);assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'Horizontal overflow');await page.screenshot({path:`artifacts/dots/${name}.png`,fullPage:true});}
try{
  for(const width of [1440,1024,768,390]){await a.setViewportSize({width,height:1000});await a.goto(`${base}/games/dots-and-boxes`,{waitUntil:'networkidle'});await shot(a,`landing-${width}`);}
  await a.setViewportSize({width:1440,height:1000});await a.getByRole('button',{name:'Complete the demonstration box'}).click();await a.getByText('BOX CLAIMED. GO AGAIN!',{exact:true}).waitFor();
  await a.getByRole('button',{name:'CREATE A ROOM',exact:true}).click();await a.getByLabel('YOUR NAME',{exact:true}).fill('Aarav');await a.getByRole('button',{name:/SMALL.*4 × 4/}).click();await shot(a,'create-room');await a.getByRole('button',{name:'CREATE YOUR ROOM',exact:true}).click();await a.waitForURL('**/room/*');await a.getByText('Connected',{exact:true}).first().waitFor();const ga=await guest(a);
  await b.goto(a.url());await b.getByLabel('YOUR NAME',{exact:true}).fill('Meera');await b.getByRole('button',{name:'sun avatar',exact:true}).click();await b.getByRole('button',{name:'JOIN YOUR FRIEND',exact:true}).click();await b.locator('.db-room-top').getByText('Connected',{exact:true}).waitFor();const gb=await guest(b);
  await a.getByRole('heading',{name:'Meera',exact:true}).waitFor();await shot(a,'lobby-desktop');await shot(b,'lobby-mobile');assert.equal(await a.getByRole('button',{name:'START THE GAME'}).isDisabled(),true);
  await b.getByRole('button',{name:'MARK ME READY'}).click();await a.getByRole('button',{name:'START THE GAME'}).click();let s=await wait(ga,s=>s.status==='IN_PROGRESS');const starter=s.currentPlayerId;
  for(const width of [1440,1024,768]){await a.setViewportSize({width,height:1000});await a.locator('.db-board-frame').waitFor();await shot(a,`gameplay-${width}`);}await a.setViewportSize({width:1440,height:1000});await shot(b,'gameplay-390');
  // Navigating away closes the socket; reconnect must restore the same board and identity.
  await b.goto('about:blank');s=await wait(ga,s=>s.status==='PAUSED');assert.equal(s.moveCount,0);await shot(a,'paused');await b.goto(a.url());await b.locator('.db-room-top').getByText('Connected',{exact:true}).waitFor();s=await wait(ga,s=>s.status==='IN_PROGRESS');assert.equal(s.players.length,2);assert.equal(s.currentPlayerId,starter);
  const edges=[];for(let row=0;row<4;row++)for(let col=0;col<3;col++)edges.push(['H',row,col]);for(let row=0;row<3;row++)for(const col of [0,2,1,3])edges.push(['V',row,col]);
  let singles=0,doubles=0,extras=0;
  for(const [orientation,row,col] of edges){const player=s.currentPlayerId;const page=player===ga.playerId?a:b;const n=s.moveCount;
    const target=page.locator(`[data-edge="${orientation}-${row}-${col}"][aria-disabled="false"]`);await target.click();s=await wait(ga,s=>s.moveCount===n+1);
    const boxes=s.lastMove.boxes.length;singles+=boxes===1;doubles+=boxes===2;extras+=s.lastMove.extraTurn;
    assert.equal(s.players.reduce((total,p)=>total+p.score,0),s.claimedBoxes);
    if(s.status!=='COMPLETED')assert.equal(s.currentPlayerId===player,boxes>0);
    if(boxes===2&&doubles===1){await shot(a,'double-box-desktop');await shot(b,'double-box-mobile');}
  }
  assert.equal(s.status,'COMPLETED');assert.equal(s.claimedBoxes,9);assert.equal(s.moveCount,24);assert.equal(s.resultsSaved,true);assert.ok(singles>0&&doubles>0&&extras>0);
  await a.getByRole('button',{name:'PLAY AGAIN',exact:true}).waitFor();await shot(a,'results-desktop');await shot(b,'results-mobile');
  const saved=await fetch(`${api}/api/v1/dots-and-boxes/games/${s.gameId}/results`,{headers:{Authorization:`Bearer ${gb.token}`}});assert.equal(saved.status,200);assert.equal((await saved.json()).winnerId,s.winnerId);
  await a.getByRole('button',{name:'PLAY AGAIN',exact:true}).click();await a.getByRole('button',{name:'WAITING FOR YOUR FRIEND…',exact:true}).waitFor();await b.getByRole('button',{name:'PLAY AGAIN',exact:true}).click();s=await wait(ga,s=>s.status==='IN_PROGRESS');assert.notEqual(s.currentPlayerId,starter);assert.equal(s.moveCount,0);
  a.once('dialog',d=>d.accept());await a.getByRole('button',{name:'Resign match',exact:true}).click();s=await wait(ga,s=>s.status==='COMPLETED');assert.equal(s.completionReason,'RESIGNED');assert.equal(s.winnerId,gb.playerId);
  await a.getByRole('button',{name:'RETURN TO LOBBY',exact:true}).click();await b.getByRole('button',{name:'MARK ME READY'}).waitFor();s=await state(ga);assert.equal(s.gameId,null);
  // Largest board remains usable on a phone and at tablet/desktop widths.
  await a.getByText('CHANGE GAME SETTINGS',{exact:true}).click();await a.getByRole('button',{name:/LARGE.*8 × 8/}).click();await a.getByRole('button',{name:'SAVE SETTINGS',exact:true}).click();await wait(ga,s=>s.settings.rows===8);await b.getByRole('button',{name:'MARK ME READY'}).click();await a.getByRole('button',{name:'START THE GAME'}).click();await wait(ga,s=>s.status==='IN_PROGRESS');await shot(b,'large-board-mobile');
  assert.deepEqual(errors,[]);const report={viewports:[1440,1024,768,390],independentBrowsers:2,moves:24,boxes:9,singleBoxMoves:singles,doubleBoxMoves:doubles,extraTurns:extras,reconnect:true,rematchAlternatesStarter:true,resign:true,persisted:true,largeBoardMobile:true,errors};writeFileSync('artifacts/dots/browser-report.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));
}catch(error){await a.screenshot({path:'artifacts/dots/failure.png',fullPage:true});console.error((await a.locator('body').innerText()).slice(0,1800));throw error;}finally{await browser.close();}
