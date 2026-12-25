import {chromium} from 'playwright-core'; import fs from 'fs';
fs.mkdirSync('dev',{recursive:true}); const b=await chromium.launch({channel:'chrome'}); const err=[];
for(const [n,w,h] of [['phone',390,844],['wide',1100,900]]){
 const p=await b.newPage({viewport:{width:w,height:h},deviceScaleFactor:n=='phone'?2:1}); p.on('pageerror',e=>err.push(n+': '+e.message)); p.on('console',m=>m.type()=='error'&&err.push(n+' console: '+m.text()));
 await p.goto('file://'+process.cwd()+'/index.html'); await p.waitForTimeout(1500);
 await p.screenshot({path:`dev/${n}-full.png`,fullPage:true});
 const ph=p.locator('#ph'); await ph.scrollIntoViewIfNeeded(); await ph.screenshot({path:`dev/${n}-closed.png`});
 const r=await ph.boundingBox(); const drag=async(x,y0,y1,hold)=>{await p.mouse.move(x,y0);await p.mouse.down();for(let i=1;i<=12;i++){await p.mouse.move(x,y0+(y1-y0)*i/12);await p.waitForTimeout(16)}if(!hold)await p.mouse.up()};
 await drag(r.x+r.width/2,r.y+r.height-14,r.y+r.height-330,true); await ph.screenshot({path:`dev/${n}-mid.png`}); await p.mouse.up(); await p.waitForTimeout(500); await ph.screenshot({path:`dev/${n}-open.png`});
 await p.locator('.t').nth(1).click(); await p.locator('.t').nth(5).click(); await p.waitForTimeout(300); await ph.screenshot({path:`dev/${n}-press.png`});
 await p.waitForTimeout(1900); await p.mouse.move(r.x+110,r.y+400); await p.mouse.down(); for(let i=1;i<9;i++)await p.mouse.move(r.x+110+i*15,r.y+400); await p.mouse.up(); await p.waitForTimeout(300); await ph.screenshot({path:`dev/${n}-notes.png`});
 await drag(r.x+r.width/2,r.y+200,r.y+700); await p.waitForTimeout(500); await p.locator('#nav button').nth(1).click(); await ph.scrollIntoViewIfNeeded(); await ph.screenshot({path:`dev/${n}-gest.png`});
 err.push(n+' sideways '+await p.evaluate(()=>document.documentElement.scrollWidth+' of '+innerWidth));
}
fs.writeFileSync('dev/errors.txt',err.join('\n')); console.log(err.join('\n')); await b.close();
