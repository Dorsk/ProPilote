import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { Api, ActivityLogPage, Company } from './api';

const ORIGINS:Record<string,string>={PRO:'Pro',CLIENT:'Client',SYSTEM:'Automatique'};

@Component({selector:'app-admin-log',standalone:true,imports:[DatePipe,ReactiveFormsModule],template:`
<section class="panel space-y-4"><h2 class="text-lg font-semibold">Journal d’activité</h2>
  <form [formGroup]="form" class="grid gap-3 sm:grid-cols-2">
    <label class="block text-sm font-semibold">Qui<select class="field mt-2" formControlName="actor"><option value="">Tout le monde</option><option value="PRO">Actions des pros</option><option value="CLIENT">Actions des clients</option><option value="SYSTEM">Actions automatiques</option></select></label>
    <label class="block text-sm font-semibold">Fonctionnalité<select class="field mt-2" formControlName="feature"><option value="">Toutes</option>@for(f of data()?.features??[];track f.code){<option [value]="f.code">{{f.label}}</option>}</select></label>
    <label class="block text-sm font-semibold">Du<input class="field mt-2" type="date" formControlName="from"></label>
    <label class="block text-sm font-semibold">Au<input class="field mt-2" type="date" formControlName="to"></label>
    @if(data()?.platform){<label class="flex min-h-14 items-center gap-3 text-sm font-semibold sm:col-span-2"><input type="checkbox" class="h-6 w-6" formControlName="all">Toutes les entreprises (exploitant)</label>}
  </form>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(data();as d){
    <div class="flex flex-wrap items-center justify-between gap-3"><p class="text-sm text-mute">{{d.total}} action(s)</p><button type="button" class="secondary" (click)="download()">Télécharger (CSV)</button></div>
    <ul class="divide-y divide-line">
      @for(e of d.entries;track $index){<li class="py-3"><div class="font-semibold">{{e.label}}</div>
        <div class="text-sm text-mute">{{e.at|date:'dd/MM/yyyy HH:mm'}} · {{origins[e.actorType]}} · {{e.actor}} · {{e.featureLabel}}@if(e.organization){ · {{e.organization}}}</div></li>}
      @empty{<li class="py-3 text-mute">Aucune action pour ces filtres.</li>}
    </ul>
    @if(d.total>d.pageSize){<div class="flex items-center justify-between gap-3">
      <button type="button" class="secondary" (click)="go(page()-1)" [disabled]="page()===0">Précédent</button>
      <span class="text-sm text-mute">Page {{page()+1}}</span>
      <button type="button" class="secondary" (click)="go(page()+1)" [disabled]="(page()+1)*d.pageSize>=d.total">Suivant</button>
    </div>}
  }
</section>
@if(form.controls.all.value&&companies().length){<section class="panel space-y-2"><h2 class="text-lg font-semibold">Entreprises et abonnements</h2>
  @for(c of companies();track $index){<p class="text-sm"><span class="font-semibold">{{c.name}}</span> · {{c.users}} compte(s) · {{c.status||'sans abonnement'}}@if(c.periodEnd){ · jusqu’au {{c.periodEnd|date:'dd/MM/yyyy'}}}</p>}
</section>}`})
export class AdminLogPanel implements OnInit {
  private api=inject(Api);private fb=inject(FormBuilder);
  form=this.fb.nonNullable.group({actor:[''],feature:[''],from:[''],to:[''],all:[false]});
  data=signal<ActivityLogPage|null>(null);companies=signal<Company[]>([]);page=signal(0);error=signal('');origins=ORIGINS;
  private request=0;
  ngOnInit(){this.form.valueChanges.subscribe(()=>this.go(0));this.form.controls.all.valueChanges.subscribe(all=>{if(all)this.api.companies().subscribe({next:c=>this.companies.set(c)});});this.go(0);}
  go(page:number){
    this.page.set(page);const request=++this.request;
    // Une réponse arrivée en retard ne doit pas remplacer celle du filtre courant.
    this.api.activityLog(this.filters(),page).subscribe({next:d=>{if(request===this.request){this.data.set(d);this.error.set('');}},error:()=>{if(request===this.request)this.error.set('Impossible de charger le journal.');}});
  }
  download(){this.api.exportActivityLog(this.filters()).subscribe({next:blob=>{const url=URL.createObjectURL(blob),a=document.createElement('a');a.href=url;a.download='journal.csv';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);},error:()=>this.error.set('Téléchargement impossible.')});}
  private filters(){const v=this.form.getRawValue();return Object.fromEntries(Object.entries(v).filter(([,value])=>value).map(([key,value])=>[key,String(value)]));}
}
