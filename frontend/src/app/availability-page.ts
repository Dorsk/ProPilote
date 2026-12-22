import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Api } from './api';
import { Availability, BookingApi, Rule } from './booking-api';

const DAYS=['Lundi','Mardi','Mercredi','Jeudi','Vendredi','Samedi','Dimanche'];

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="mx-auto max-w-3xl space-y-5 p-4">
  <div><h1 class="text-2xl font-bold text-ink">Mes disponibilités</h1><p class="text-sm text-mute">Seuls ces créneaux sont proposés aux particuliers</p></div>
  @if(link()){<section class="panel space-y-3"><h2 class="text-lg font-semibold">Mon lien de réservation</h2><a class="block break-all text-brand" [href]="link()" target="_blank">{{link()}}</a><button type="button" class="secondary" (click)="copy()">{{copied()?'Lien copié':'Copier le lien'}}</button>@if(!published()){<p class="text-sm text-mute">La page est désactivée.</p>}</section>}
  <form [formGroup]="form" (ngSubmit)="save()" class="space-y-4">
    <label class="panel flex min-h-14 items-center gap-3 font-semibold"><input type="checkbox" formControlName="enabled">Accepter les demandes en ligne</label>
    <label class="block text-sm font-semibold">Métier affiché<input class="field mt-2" formControlName="trade" placeholder="Plombier, maçon…"></label>
    <div class="grid grid-cols-2 gap-3">
      <label class="block text-sm font-semibold">Durée (minutes)<input class="field mt-2" type="number" min="15" max="480" formControlName="slotMinutes"></label>
      <label class="block text-sm font-semibold">Délai minimum (heures)<input class="field mt-2" type="number" min="0" max="720" formControlName="minNoticeHours"></label>
    </div>
    <div formArrayName="days" class="space-y-3">@for(d of days.controls;track $index){<fieldset class="panel space-y-3" [formGroupName]="$index">
      <label class="flex min-h-14 items-center gap-3 font-semibold"><input type="checkbox" formControlName="open">{{names[$index]}}</label>
      @if(d.value.open){<div class="grid grid-cols-2 gap-3">
        <label class="block text-sm">Matin, de<input class="field mt-2" type="time" formControlName="amStart"></label><label class="block text-sm">à<input class="field mt-2" type="time" formControlName="amEnd"></label>
        <label class="block text-sm">Après-midi, de<input class="field mt-2" type="time" formControlName="pmStart"></label><label class="block text-sm">à<input class="field mt-2" type="time" formControlName="pmEnd"></label>
      </div>}
    </fieldset>}</div>
    <section class="panel space-y-3"><h2 class="font-semibold">Congés et jours fermés</h2>
      <div class="flex gap-2"><input #closed class="field" type="date" aria-label="Jour à fermer"><button type="button" class="min-h-14 rounded-2xl border border-line px-4 font-semibold text-brand" (click)="close(closed.value);closed.value=''">Ajouter</button></div>
      @for(day of closedDays();track day){<div class="flex items-center justify-between"><span>{{frenchDate(day)}}</span><button type="button" class="min-h-14 font-semibold text-danger" (click)="reopen(day)">Retirer</button></div>}
    </section>
    @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
    @if(success()){<p role="status" class="text-sm">{{success()}}</p>}
    @if(api.session()?.role==='OWNER'){<button class="primary" [disabled]="!loaded()">Enregistrer</button>}
  </form>
</main>`})
export class AvailabilityPage implements OnInit {
  api=inject(Api);private bookings=inject(BookingApi);private fb=inject(FormBuilder);
  names=DAYS;loaded=signal(false);link=signal('');published=signal(false);copied=signal(false);error=signal('');success=signal('');closedDays=signal<string[]>([]);
  form=this.fb.nonNullable.group({enabled:[false],trade:['',Validators.maxLength(60)],slotMinutes:[60,[Validators.required,Validators.min(15),Validators.max(480)]],minNoticeHours:[24,[Validators.required,Validators.min(0),Validators.max(720)]],
    days:this.fb.array(DAYS.map(()=>this.fb.nonNullable.group({open:[false],amStart:['09:00'],amEnd:['12:00'],pmStart:['14:00'],pmEnd:['18:00']})))});
  get days(){return this.form.controls.days;}
  ngOnInit(){this.bookings.availability().subscribe({next:a=>this.show(a),error:()=>this.error.set('Chargement impossible.')});}
  private show(a:Availability){
    this.form.patchValue({enabled:a.enabled,trade:a.trade??'',slotMinutes:a.slotMinutes,minNoticeHours:a.minNoticeHours});
    if(a.slug){
      this.days.controls.forEach((group,index)=>{
        const rules=a.rules.filter(r=>r.weekday===index+1);
        const morning=rules.find(r=>r.start<'12:00'),afternoon=rules.find(r=>r!==morning);
        group.setValue({open:rules.length>0,amStart:morning?.start.slice(0,5)??'',amEnd:morning?.end.slice(0,5)??'',pmStart:afternoon?.start.slice(0,5)??'',pmEnd:afternoon?.end.slice(0,5)??''});
      });
      this.link.set(`${location.origin}/r/${a.slug}`);
    }
    this.published.set(a.enabled);this.closedDays.set(a.closedDays);this.loaded.set(true);
  }
  close(day:string){if(day&&!this.closedDays().includes(day))this.closedDays.set([...this.closedDays(),day].sort());}
  reopen(day:string){this.closedDays.set(this.closedDays().filter(d=>d!==day));}
  frenchDate(day:string){return new Date(day+'T12:00').toLocaleDateString('fr-FR',{weekday:'long',day:'numeric',month:'long',year:'numeric'});}
  copy(){navigator.clipboard.writeText(this.link()).then(()=>this.copied.set(true));}
  save(){
    this.success.set('');
    if(this.form.invalid){this.error.set('Vérifiez la durée et le délai.');return;}
    const v=this.form.getRawValue(),rules:Rule[]=[];
    for(const [index,d] of v.days.entries()){
      if(!d.open)continue;
      for(const [start,end] of [[d.amStart,d.amEnd],[d.pmStart,d.pmEnd]]){
        if(!start&&!end)continue;
        if(!start||!end||end<=start){this.error.set(`${DAYS[index]} : vérifiez les heures.`);return;}
        rules.push({weekday:index+1,start,end});
      }
    }
    this.error.set('');
    this.bookings.saveAvailability({enabled:v.enabled,trade:v.trade,slotMinutes:v.slotMinutes,minNoticeHours:v.minNoticeHours,rules,closedDays:this.closedDays()}).subscribe({
      next:a=>{this.show(a);this.success.set('Disponibilités enregistrées.');},error:e=>this.error.set(e.error?.detail||'Enregistrement impossible.')});
  }
}
