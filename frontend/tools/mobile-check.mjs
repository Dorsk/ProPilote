import { chromium } from 'playwright-core';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const executablePath = process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE_PATH || 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const browser = await chromium.launch({ executablePath, headless: true });
const flags = ['QUOTES','PRE_DIAGNOSTICS','APPOINTMENTS','FOLLOW_UPS','MISSED_CALLS','MATERIAL_RECEIPTS','INVENTORY','DOCUMENT_SUMMARIES','HANDOVER_REPORTS','MAINTENANCE_REMINDERS','PAYMENT_REMINDERS'];
const session = { accessToken:'mobile-test-token', userId:'00000000-0000-0000-0000-000000000001', organizationId:'00000000-0000-0000-0000-000000000002', role:'OWNER' };
const quoteId='00000000-0000-0000-0000-000000000003';
const quote={id:quoteId,number:1,title:'Réparation',sourceText:'Fuite évier',customerId:null,jobId:null,status:'DRAFT',totalAmount:25,vatRate:10,vatAmount:2.5,totalIncl:27.5,items:[{description:'Réparation',quantity:1,unitPrice:25}]};
try {
  for (const width of [360,390]) {
    const context = await browser.newContext({ viewport:{width,height:800},deviceScaleFactor:1,isMobile:true,hasTouch:true });
    const page = await context.newPage();
    await page.route('**/api/**', async route => {
      const path = new URL(route.request().url()).pathname;
      if (path.endsWith('/auth/refresh') && new URL(page.url()).pathname === '/') return route.fulfill({status:401});
      const data = path.endsWith('/auth/refresh') ? session : path.endsWith('/public/booking/demo') ? {name:'Entreprise test',trades:['Plombier'],city:'Lyon',rating:4.5,reviewCount:2,reviews:[{author:'Camille',rating:5,comment:'Bien',createdAt:'2027-01-01T10:00:00Z'}],slotMinutes:60,slots:[{startsAt:'2027-01-14T15:00:00+01:00',endsAt:'2027-01-14T16:00:00+01:00'}]} : path.endsWith('/public/bookings/demo') ? {artisan:'Entreprise test',artisanPhone:'0600000000',startsAt:'2027-01-14T15:00:00+01:00',status:'PENDING',address:'12 rue Exemple, 69003 Lyon',artisanSlug:'demo',photoCount:0,canReview:false,rating:null} : path.endsWith('/client/bookings') ? [{id:'b1',artisan:'Entreprise test',startsAt:'2027-01-14T15:00:00+01:00',status:'PENDING',address:'12 rue Exemple'}] : path.endsWith('/bookings') ? [{id:'b1',startsAt:'2027-01-14T15:00:00+01:00',endsAt:'2027-01-14T16:00:00+01:00',status:'ACCEPTED',name:'Camille',postcode:'69003',city:'Lyon',description:'Fuite',expiresAt:'2027-01-13T15:00:00+01:00',address:'12 rue Exemple',accessNotes:'2e étage',phone:'06 00 00 00 00',email:'camille@example.test',photoCount:1}] : path.endsWith('/alerts') ? {preferences:{email:true,push:true,sms:false,clientSms:false,smsPhone:null},emailConfigured:false,smsConfigured:false,pushPublicKey:'AA',feedUrl:null,calendars:[{provider:'google',configured:false,connected:false,error:null}]} : path.endsWith('/public/trades') ? ['Plombier','Électricien','Maçon'] : path.endsWith('/client/me') ? {email:'camille@example.test',name:'Camille',phone:null,address:null,postcode:null,city:null} : path.endsWith('/dashboard') ? {pendingBookings:2,visits:[{startsAt:'2027-01-14T15:00:00+01:00',customer:'Camille Durand-Lefebvre de la Fontaine',place:'12 rue Exemple, 69003 Lyon'}],draftQuotes:1,sentQuotes:{count:3,total:12500},unpaid:{count:1,total:480},followUpsDue:0,lowStock:2,setup:[{code:'COMPANY',done:true},{code:'LOGO',done:false},{code:'QUOTE',done:false},{code:'PLANNING',done:false},{code:'BOOKING',done:false}]} : path.endsWith('/admin/log') ? {total:60,pageSize:50,platform:true,features:[{code:'BOOKING',label:'Réservation en ligne'}],entries:[{at:'2027-01-14T15:00:00+01:00',actorType:'CLIENT',actor:'Camille Durand-Lefebvre de la Fontaine',feature:'BOOKING',featureLabel:'Réservation en ligne',label:'Demande de rendez-vous',organization:null}]} : path.endsWith('/billing') ? {configured:true,status:null,periodEnd:null,manageable:false} : path.endsWith('/admin/activity') ? {emailConfigured:false,smsConfigured:false,googleConfigured:false,microsoftConfigured:false,deliveries:[],reviews:[]} : path.endsWith('/availability') ? {slug:'demo',enabled:true,trades:['Plombier'],availableTrades:['Plombier','Maçon'],listed:false,baseAddress:null,latitude:null,longitude:null,radiusKm:20,siretFilled:false,slotMinutes:60,minNoticeHours:24,rules:[{weekday:1,start:'09:00:00',end:'12:00:00'}],closedDays:['2027-01-20']} : path.endsWith('/features') ? flags.map(feature=>({feature,enabled:true})) : path.endsWith('/admin') ? {organizationName:'Entreprise test',aiMonthlyQuota:100,aiUsed:0,members:[],modules:[]} : path.endsWith('/quotes/'+quoteId) ? quote : [];
      await route.fulfill({status:200,contentType:'application/json',body:JSON.stringify(data)});
    });
    for (const path of ['/','/login','/dashboard','/quotes/new',`/quotes/${quoteId}/edit`,'/appointments','/customers','/jobs','/inventory','/receipts','/settings','/settings?tab=team','/settings?tab=modules','/settings?tab=billing','/settings?tab=activity','/bookings','/availability','/r/demo','/rdv/demo','/recherche','/compte','/alerts']) {
      await page.goto('http://localhost:4200'+path,{waitUntil:'networkidle'});
      const metrics = await page.evaluate(() => ({viewport:innerWidth,scrollWidth:document.documentElement.scrollWidth}));
      if(metrics.scrollWidth>metrics.viewport)throw new Error(`${width}px ${path}: horizontal overflow ${metrics.scrollWidth}px`);
      if(path==='/'){
        if(!(await page.getByRole('heading',{level:1}).isVisible()))throw new Error(`${width}px: home page did not load`);
        await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-home.png`),fullPage:true});
      }
      if(path==='/quotes/new'){
        if(await page.getByRole('button',{name:'Ouvrir les actions rapides'}).count())throw new Error(`${width}px: floating action covers the quote form`);
        await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-quote.png`),fullPage:true});
      }
      if(path.endsWith('/edit') && !(await page.getByRole('heading',{name:'Modifier le devis'}).isVisible()))throw new Error(`${width}px: quote editing did not load`);
      if(path==='/settings?tab=activity') await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-settings.png`),fullPage:true});
      if(path==='/r/demo'||path==='/bookings') await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-${path==='/bookings'?'bookings':'public'}.png`),fullPage:true});
      if(path==='/dashboard') {
        const home = page.locator('nav[aria-label="Navigation mobile"] a[aria-label="Accueil"]');
        const color = await home.evaluate(element=>getComputedStyle(element).color);
        if(color!=='rgb(37, 99, 235)')throw new Error(`${width}px: active navigation color is ${color}`);
        if(await home.locator('span').isVisible())throw new Error(`${width}px: narrow navigation label should be hidden`);
        await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-dashboard.png`)});
        await page.getByRole('button',{name:'Toutes les rubriques'}).click();
        await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-menu.png`)});
        await page.getByRole('button',{name:'Fermer'}).click();
        await page.getByRole('button',{name:'Ouvrir les actions rapides'}).click();
        await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-actions.png`)});
      }
    }
    await context.close();
    process.stdout.write(`${width}px: login, dashboard, quote creation/editing, planning, customers, jobs, stock, receipts, admin, online booking, search, account, alerts and sheets OK\n`);
  }
} finally { await browser.close(); }
