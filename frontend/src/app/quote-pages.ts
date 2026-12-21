import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Api, Customer, Job, Quote, QuoteSummary } from './api';

@Component({standalone:true,imports:[RouterLink],template:`
<main class="p-4 max-w-4xl mx-auto space-y-5">
  <div><h1 class="text-2xl font-bold text-ink">Devis</h1><p class="text-sm text-mute">Brouillons et devis envoyés</p></div>
  @if(error()){<p role="alert" class="text-danger">{{error()}}</p>}
  @if(quotes().length===0){<div class="panel"><p class="text-mute">Aucun devis pour le moment.</p></div>}
  @else {@for(q of quotes();track q.id){<article class="panel space-y-3">
    <div><div class="font-semibold">N° {{number(q.number)}} · {{q.title}}</div><div class="text-sm text-mute">{{q.status}} · HT {{money(q.totalAmount)}} · TTC {{money(q.totalIncl)}}</div></div>
    <div class="flex flex-wrap gap-2"><button class="min-h-14 rounded-2xl border border-line bg-card px-4 text-brand font-semibold" (click)="download(q.id)">Télécharger PDF</button>
      @if(q.status==='DRAFT'){<a [routerLink]="['/quotes',q.id,'edit']" class="min-h-14 flex items-center rounded-2xl border border-line bg-card px-4 text-brand font-semibold">Modifier</a><button class="min-h-14 rounded-2xl border border-line bg-card px-4 text-brand font-semibold" (click)="change(q.id,'SENT')">Marquer envoyé</button>}
      @if(q.status==='SENT'){<button class="min-h-14 rounded-2xl border border-line bg-card px-4 text-brand font-semibold" (click)="change(q.id,'ACCEPTED')">Accepter</button><button class="min-h-14 rounded-2xl border border-line bg-card px-4 text-brand font-semibold" (click)="change(q.id,'REJECTED')">Refuser</button>}
    </div>
  </article>}}
  <a routerLink="/quotes/new" class="primary flex items-center justify-center">Créer un devis</a>
</main>`})
export class QuotesPage implements OnInit {
  private api=inject(Api);quotes=signal<QuoteSummary[]>([]);error=signal('');
  ngOnInit(){this.reload();}
  reload(){this.api.quotes().subscribe({next:q=>this.quotes.set(q),error:()=>this.error.set('Chargement impossible.')});}
  number(value:number){return String(value).padStart(6,'0');}
  money(value:number){return new Intl.NumberFormat('fr-FR',{style:'currency',currency:'EUR'}).format(value);}
  change(id:string,status:'SENT'|'ACCEPTED'|'REJECTED'){this.api.changeQuoteStatus(id,status).subscribe({next:()=>{this.error.set('');this.reload();},error:()=>this.error.set('Changement de statut impossible.')});}
  download(id:string){this.api.quotePdf(id).subscribe({next:blob=>{const url=URL.createObjectURL(blob);const link=document.createElement('a');link.href=url;link.download=`devis-${id}.pdf`;link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);},error:()=>this.error.set('Téléchargement impossible.')});}
}

@Component({standalone:true,imports:[ReactiveFormsModule,RouterLink],template:`
<main class="p-4 max-w-2xl mx-auto space-y-5">
  <div><h1 class="text-2xl font-bold text-ink">{{editing()?'Modifier le devis':'Nouveau devis'}}</h1><p class="text-sm text-mute">Dictez ou saisissez une note puis ajustez les lignes.</p></div>
  <form [formGroup]="form" (ngSubmit)="save()" class="space-y-4">
    <label class="block text-sm font-semibold">Titre<input class="field mt-2" formControlName="title"></label>
    @if(form.controls.title.touched && form.controls.title.invalid){<p class="text-danger text-sm">Indiquez un titre.</p>}
    <label class="block text-sm font-semibold">Client (facultatif)<select class="field mt-2" formControlName="customerId" (change)="customerChanged()"><option value="">Aucun client</option>@for(c of customers();track c.id){<option [value]="c.id">{{c.name}}{{c.followUpConsent?' · relances autorisées':''}}</option>}</select></label>
    <label class="block text-sm font-semibold">Chantier (facultatif)<select class="field mt-2" formControlName="jobId"><option value="">Aucun chantier</option>@for(j of availableJobs();track j.id){<option [value]="j.id">{{j.title}}</option>}</select></label>
    <label class="block text-sm font-semibold">Note chantier<textarea class="field mt-2 py-4" rows="4" formControlName="sourceText"></textarea></label>
    <button type="button" class="secondary" (click)="dictate()">Dicter la note</button>
    <button type="button" class="secondary" (click)="extract()">Proposer des lignes depuis la note</button>
    <div formArrayName="items" class="space-y-3">@for(item of items.controls;track $index){<div class="panel space-y-3" [formGroupName]="$index">
      <label class="block text-sm font-semibold">Description<input class="field mt-2" formControlName="description"></label>
      <div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Quantité<input class="field mt-2" type="number" min="0.01" step="0.01" formControlName="quantity"></label><label class="block text-sm font-semibold">Prix unitaire HT<input class="field mt-2" type="number" min="0" step="0.01" formControlName="unitPrice"></label></div>
      @if(items.length>1){<button type="button" class="min-h-14 text-danger font-semibold" (click)="removeItem($index)">Retirer cette ligne</button>}
    </div>}</div>
    <button type="button" class="secondary" (click)="addItem()">Ajouter une ligne</button>
    <label class="block text-sm font-semibold">TVA (%)<input class="field mt-2" type="number" min="0" max="100" step="0.01" formControlName="vatRate"></label>
    <div class="panel space-y-2"><div class="flex justify-between"><span>Total HT</span><strong>{{money(totals().excl)}}</strong></div><div class="flex justify-between"><span>TVA</span><strong>{{money(totals().vat)}}</strong></div><div class="flex justify-between border-t border-line pt-2"><span>Total TTC</span><strong>{{money(totals().incl)}}</strong></div></div>
    @if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}
    <button class="primary" [disabled]="busy()">{{busy()?'Enregistrement…':editing()?'Enregistrer les modifications':'Enregistrer le brouillon'}}</button>
    <a routerLink="/quotes" class="secondary flex items-center justify-center">Retour aux devis</a>
  </form>
</main>`})
export class NewQuotePage implements OnInit {
  private fb=inject(FormBuilder);private api=inject(Api);private router=inject(Router);private route=inject(ActivatedRoute);
  error=signal('');busy=signal(false);editing=signal(false);customers=signal<Customer[]>([]);jobs=signal<Job[]>([]);private id:string|null=null;
  form=this.fb.nonNullable.group({title:['',[Validators.required,Validators.maxLength(200)]],customerId:[''],jobId:[''],sourceText:[''],vatRate:[0,[Validators.min(0),Validators.max(100),Validators.pattern(/^\d+(\.\d{1,2})?$/)]],items:this.fb.array([this.item()])});
  get items(){return this.form.controls.items;}
  ngOnInit(){this.api.customers().subscribe({next:r=>this.customers.set(r)});this.api.jobs().subscribe({next:r=>this.jobs.set(r)});this.id=this.route.snapshot.paramMap.get('id');if(this.id){this.editing.set(true);this.api.quote(this.id).subscribe({next:q=>this.load(q),error:()=>this.error.set('Devis introuvable.')});}}
  private load(q:Quote){if(q.status!=='DRAFT'){this.error.set('Ce devis ne peut plus être modifié.');return;}this.form.patchValue({title:q.title,customerId:q.customerId??'',jobId:q.jobId??'',sourceText:q.sourceText??'',vatRate:q.vatRate});this.items.clear();for(const line of q.items)this.items.push(this.item(line));}
  item(line?:{description:string;quantity:number;unitPrice:number}){return this.fb.nonNullable.group({description:[line?.description??'',[Validators.required,Validators.maxLength(500)]],quantity:[line?.quantity??1,[Validators.required,Validators.min(0.01),Validators.pattern(/^\d+(\.\d{1,2})?$/)]],unitPrice:[line?.unitPrice??0,[Validators.required,Validators.min(0),Validators.pattern(/^\d+(\.\d{1,2})?$/)]]});}
  addItem(){this.items.push(this.item());}
  removeItem(index:number){if(this.items.length>1)this.items.removeAt(index);}
  availableJobs(){const customerId=this.form.controls.customerId.value;return this.jobs().filter(job=>!customerId||job.customerId===customerId);}
  customerChanged(){this.form.controls.jobId.setValue('');}
  money(value:number){return new Intl.NumberFormat('fr-FR',{style:'currency',currency:'EUR'}).format(value);}
  totals(){const v=this.form.getRawValue();const exclCents=v.items.reduce((sum,item)=>sum+Math.round(Math.round(item.quantity*100)*Math.round(item.unitPrice*100)/100),0);const vatCents=Math.round(exclCents*Math.round(v.vatRate*100)/10000);return {excl:exclCents/100,vat:vatCents/100,incl:(exclCents+vatCents)/100};}
  dictate(){type Result={results:ArrayLike<ArrayLike<{transcript:string}>>};type Recognition={lang:string;onresult:((event:Result)=>void)|null;onerror:(()=>void)|null;start:()=>void};const browser=window as unknown as {SpeechRecognition?:new()=>Recognition;webkitSpeechRecognition?:new()=>Recognition};const Engine=browser.SpeechRecognition||browser.webkitSpeechRecognition;if(!Engine){this.error.set('La dictée n’est pas disponible dans ce navigateur. Saisissez votre note.');return;}const recognition=new Engine();recognition.lang='fr-FR';recognition.onresult=e=>this.form.controls.sourceText.setValue((this.form.controls.sourceText.value+' '+e.results[0][0].transcript).trim());recognition.onerror=()=>this.error.set('Dictée interrompue. Vérifiez l’accès au microphone.');recognition.start();}
  extract(){const text=this.form.controls.sourceText.value.trim();if(!text){this.error.set('Saisissez une note avant de proposer des lignes.');return;}this.api.extractQuote(text).subscribe({next:result=>{this.items.clear();for(const line of result.items)this.items.push(this.item(line));this.error.set('');},error:()=>this.error.set('Extraction impossible. Réessayez.')});}
  save(){this.form.markAllAsTouched();if(this.form.invalid){this.error.set('Complétez le titre et chaque ligne, puis vérifiez la TVA.');return;}this.busy.set(true);const v=this.form.getRawValue();const body={...v,customerId:v.customerId||null,jobId:v.jobId||null};const request=this.id?this.api.updateQuote(this.id,body):this.api.createQuote(body);request.subscribe({next:()=>this.router.navigateByUrl('/quotes'),error:()=>{this.busy.set(false);this.error.set('Enregistrement impossible. Réessayez.');}});}
}
