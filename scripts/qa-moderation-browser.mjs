import assert from 'node:assert/strict';
import {mkdirSync,writeFileSync} from 'node:fs';
const {chromium}=await import(process.env.PLAYWRIGHT_MODULE||'playwright');
const base=process.env.BASE_URL||'http://localhost:3000',api=process.env.BATTLE_API_URL||'http://localhost:8080';
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH||'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
const report=[],errors=[];mkdirSync('artifacts/moderation',{recursive:true});
async function shot(page,name){await page.evaluate(()=>document.fonts.ready);assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false,'Horizontal overflow');await page.screenshot({path:`artifacts/moderation/${name}.png`,fullPage:true});}
try{for(const [game,namespace,joinButton,startButton] of [['bhajan-battle','bhajan','JOIN THE CIRCLE','START THE BATTLE'],['maths-mayhem','maths','JOIN THE MAYHEM','START THE MAYHEM'],['dots-and-boxes','dots','JOIN YOUR FRIEND','START THE GAME']]){
  const contexts=await Promise.all([1440,390,1024].map(width=>browser.newContext({viewport:{width,height:1000}}))),pages=await Promise.all(contexts.map(c=>c.newPage())),[a,b,c]=pages;
  for(const p of pages){p.setDefaultTimeout(18000);p.on('pageerror',e=>errors.push(e.message));}
  const guest=p=>p.evaluate(ns=>JSON.parse(sessionStorage.getItem(Object.keys(sessionStorage).find(k=>k.startsWith(ns+':')))),namespace);
  await a.goto(`${base}/games/${game}`);await a.getByRole('button',{name:'CREATE A ROOM',exact:true}).click();await a.getByLabel('YOUR NAME',{exact:true}).fill('Aarav');await a.getByRole('button',{name:'CREATE YOUR ROOM',exact:true}).click();await a.waitForURL('**/room/*');await a.getByText('Connected',{exact:true}).first().waitFor();const ga=await guest(a),url=a.url();
  for(const [p,name] of [[b,'Meera'],...(game==='dots-and-boxes'?[]:[[c,'Kabir']])]){await p.goto(url);await p.getByLabel('YOUR NAME',{exact:true}).fill(name);await p.getByRole('button',{name:joinButton,exact:true}).click();await p.getByText('Connected',{exact:true}).first().waitFor();}
  const gb=await guest(b),identity=await b.evaluate(()=>localStorage.getItem('khelo:guest'));assert.ok(identity);
  await a.getByRole('button',{name:'Kick player Meera',exact:true}).waitFor();assert.equal(await a.getByRole('button',{name:'Kick player Aarav',exact:true}).count(),0);assert.equal(await b.locator('.room-kick-action').count(),0);
  if(game!=='dots-and-boxes')assert.equal(await c.locator('.room-kick-action').count(),0);
  for(const width of [1440,1024,768,390]){await a.setViewportSize({width,height:1000});await shot(a,`${game}-lobby-${width}`);await a.getByRole('button',{name:'Kick player Meera',exact:true}).click();await a.getByRole('dialog').waitFor();await shot(a,`${game}-confirm-${width}`);await a.getByRole('button',{name:'Cancel',exact:true}).click();assert.equal(await a.getByRole('dialog').count(),0);}
  await a.setViewportSize({width:1440,height:1000});const endpoint=`${api}/api/v1/rooms/${ga.roomCode}/players/${gb.playerId}`;
  await a.route(endpoint,route=>route.fulfill({status:409,contentType:'application/json',body:JSON.stringify({code:'NOT_IN_LOBBY',message:'The room is no longer in the lobby.'})}));
  await a.getByRole('button',{name:'Kick player Meera',exact:true}).click();await a.getByRole('button',{name:'Kick Player',exact:true}).click();await a.getByRole('alert').getByText('The room is no longer in the lobby.').waitFor();assert.ok(b.url().includes('/room/'));await shot(a,`${game}-failed`);await a.unroute(endpoint);
  await a.getByRole('button',{name:'Kick Player',exact:true}).click();await b.waitForURL(`${base}/games/${game}`);await b.getByText('You have been removed from the room by the host.',{exact:true}).waitFor();await shot(b,`${game}-removed-390`);
  await a.getByText('Meera has been removed from the room.',{exact:true}).waitFor();await a.getByRole('button',{name:'Kick player Meera',exact:true}).waitFor({state:'detached'});assert.equal(await b.evaluate(({ns,code})=>sessionStorage.getItem(`${ns}:${code}`),{ns:namespace,code:ga.roomCode}),null);assert.equal(await b.evaluate(()=>localStorage.getItem('khelo:guest')),identity);
  if(game!=='dots-and-boxes'){await c.getByRole('heading',{name:'Meera',exact:true}).waitFor({state:'detached'});await c.getByRole('button',{name:'MARK ME READY'}).click();await a.getByRole('button',{name:startButton,exact:true}).waitFor();await a.waitForFunction(()=>!Array.from(document.querySelectorAll('button')).find(b=>b.textContent.startsWith('START THE '))?.disabled);}
  else assert.equal(await a.getByRole('button',{name:startButton,exact:true}).isDisabled(),true);
  // Refreshing an old room URL with stale credentials must use the removal flow too.
  await b.evaluate(({ns,g})=>sessionStorage.setItem(`${ns}:${g.roomCode}`,JSON.stringify(g)),{ns:namespace,g:gb});await b.goto(url);await b.waitForURL(`${base}/games/${game}`);await b.getByText('You have been removed from the room by the host.',{exact:true}).waitFor();
  await b.goto(url);await b.getByLabel('YOUR NAME',{exact:true}).fill('Meera');await b.getByRole('button',{name:joinButton,exact:true}).click();await b.getByText('You have been removed from this room by the host.',{exact:true}).waitFor();
  // The same guest can create another room through the normal UI.
  await b.goto(`${base}/games/${game}`);await b.getByRole('button',{name:'CREATE A ROOM',exact:true}).click();await b.getByLabel('YOUR NAME',{exact:true}).fill('Meera');await b.getByRole('button',{name:'CREATE YOUR ROOM',exact:true}).click();await b.waitForURL('**/room/*');await b.getByText('Connected',{exact:true}).first().waitFor();assert.equal(await b.evaluate(()=>localStorage.getItem('khelo:guest')),identity);
  report.push({game,browsers:game==='dots-and-boxes'?2:3,viewports:[1440,1024,768,390],hostOnly:true,cancel:true,failure:true,removal:true,rosterSync:true,redirect:true,refreshRevoked:true,identityPreserved:true,rejoinBlocked:true,otherRoomAllowed:true});
  await Promise.all(contexts.map(c=>c.close()));
}assert.deepEqual(errors,[]);writeFileSync('artifacts/moderation/browser-report.json',JSON.stringify({report,errors},null,2));console.log(JSON.stringify(report));}
catch(error){for(const context of browser.contexts())for(const page of context.pages()){console.error(page.url(),(await page.locator('body').innerText()).slice(0,1800));await page.screenshot({path:`artifacts/moderation/failure-${browser.contexts().indexOf(context)}.png`,fullPage:true});}throw error;}
finally{await browser.close();}
