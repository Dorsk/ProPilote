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
      const data = path.endsWith('/auth/refresh') ? session : path.endsWith('/features') ? flags.map(feature=>({feature,enabled:true})) : path.endsWith('/admin') ? {organizationName:'Entreprise test',aiMonthlyQuota:100,aiUsed:0,members:[],modules:[]} : path.endsWith('/quotes/'+quoteId) ? quote : [];
      await route.fulfill({status:200,contentType:'application/json',body:JSON.stringify(data)});
    });
    for (const path of ['/login','/dashboard','/quotes/new',`/quotes/${quoteId}/edit`,'/appointments','/inventory','/receipts','/settings']) {
      await page.goto('http://localhost:4200'+path,{waitUntil:'networkidle'});
      const metrics = await page.evaluate(() => ({viewport:innerWidth,scrollWidth:document.documentElement.scrollWidth}));
      if(metrics.scrollWidth>metrics.viewport)throw new Error(`${width}px ${path}: horizontal overflow ${metrics.scrollWidth}px`);
      if(path==='/quotes/new'){
        if(await page.getByRole('button',{name:'Ouvrir les actions rapides'}).count())throw new Error(`${width}px: floating action covers the quote form`);
        await page.screenshot({path:join(tmpdir(),`propilote-mobile-${width}-quote.png`),fullPage:true});
      }
      if(path.endsWith('/edit') && !(await page.getByRole('heading',{name:'Modifier le devis'}).isVisible()))throw new Error(`${width}px: quote editing did not load`);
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
    process.stdout.write(`${width}px: login, dashboard, quote creation/editing, planning, stock, receipts, admin and sheets OK\n`);
  }
} finally { await browser.close(); }
