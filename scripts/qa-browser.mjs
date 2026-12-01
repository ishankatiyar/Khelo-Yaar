const { chromium } = await import(process.env.PLAYWRIGHT_MODULE || 'playwright');
(async()=>{
const browser=await chromium.launch({executablePath:process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe',headless:true});
const page=await browser.newPage();
const errors=[];page.on('pageerror', e=>errors.push(e.message));
for(const width of [1440,1024,768,390]){
 await page.setViewportSize({width,height:1000});await page.goto(process.env.BASE_URL || 'http://localhost:3000',{waitUntil:'networkidle'});await page.evaluate(()=>document.fonts.ready);
 if(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth)) throw new Error('Horizontal overflow'); await page.screenshot({path:`artifacts/home-${width}.png`,fullPage:true});
 console.log(JSON.stringify({width,overflow:await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),title:await page.title()}));
}
await page.getByRole('button',{name:'CREATE A ROOM',exact:true}).click();await page.getByRole('button',{name:'CREATE DEMO ROOM'}).click();await page.locator('dialog .form-error').waitFor();await page.getByLabel('YOUR NICKNAME').fill('Pixel Pal');await page.getByRole('button',{name:'CREATE DEMO ROOM'}).click();await page.getByText('YOU’RE ON THE LIST!').waitFor();if(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth)) throw new Error('Horizontal overflow'); await page.screenshot({path:'artifacts/demo-room-mobile.png'});await page.keyboard.press('Escape');
await page.getByRole('button',{name:'JOIN ROOM',exact:true}).click();await page.getByLabel('ROOM CODE',{exact:true}).fill('AB!');await page.getByRole('button',{name:'JOIN DEMO ROOM'}).click();await page.locator('dialog .form-error').waitFor();await page.getByLabel('ROOM CODE',{exact:true}).fill('YAAR42');await page.getByRole('button',{name:'JOIN DEMO ROOM'}).click();await page.getByText('YOU’RE ON THE LIST!').waitFor();await page.keyboard.press('Escape');
await page.getByRole('button',{name:'Enable arcade sounds'}).click();await page.getByRole('button',{name:'Mute arcade sounds'}).waitFor();
await page.getByLabel('Room code',{exact:true}).fill('!');await page.getByRole('button',{name:'JOIN GAME',exact:true}).click();await page.locator('#quick-error').waitFor();
if(errors.length) throw new Error(errors.join('; ')); console.log(JSON.stringify({interactions:'passed',errors}));await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});



