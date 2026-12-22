import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { BookingApi, BookingPageData, Slot, formatWhen } from './booking-api';

interface Suggestion { label:string; name:string; postcode:string; city:string }

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="mx-auto max-w-5xl space-y-5 p-4 lg:py-8">
  @if(data();as page){
    <div><h1 class="text-2xl font-bold text-ink lg:text-3xl">{{page.name}}</h1><p class="text-sm text-mute">{{page.trade||'Artisan'}}@if(page.city){ · {{page.city}}} · Rendez-vous de {{page.slotMinutes}} minutes</p></div>
    <div class="space-y-5 lg:grid lg:grid-cols-2 lg:items-start lg:gap-5 lg:space-y-0">
      <section class="panel space-y-4" aria-label="Créneaux disponibles">
        <h2 class="text-lg font-semibold">1. Choisissez un créneau</h2>
        @if(page.slots.length===0){<p class="text-mute">Aucun créneau disponible dans les prochaines semaines.</p>}
        @else{
          <label class="block text-sm font-semibold">Jour<select class="field mt-2" [value]="day()" (change)="day.set($any($event.target).value)">@for(d of days();track d.key){<option [value]="d.key">{{d.label}}</option>}</select></label>
          <div class="grid grid-cols-3 gap-2 sm:grid-cols-4">@for(s of daySlots();track s.startsAt){<button type="button" class="min-h-14 rounded-2xl border font-semibold" [class]="selected()?.startsAt===s.startsAt?'border-brand bg-brand text-white':'border-line bg-card text-brand'" [attr.aria-pressed]="selected()?.startsAt===s.startsAt" (click)="selected.set(s)">{{time(s.startsAt)}}</button>}</div>
        }
      </section>
      <form class="panel space-y-4" [formGroup]="form" (ngSubmit)="send()">
        <h2 class="text-lg font-semibold">2. Vos coordonnées</h2>
        <label class="block text-sm font-semibold">Adresse des travaux<input class="field mt-2" formControlName="address" autocomplete="street-address" (input)="suggest()"></label>
        @if(suggestions().length){<div class="overflow-hidden rounded-2xl border border-line">@for(s of suggestions();track s.label){<button type="button" class="block min-h-14 w-full border-b border-line bg-card px-4 text-left text-sm" (click)="pick(s)">{{s.label}}</button>}</div>}
        <div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Code postal<input class="field mt-2" formControlName="postcode" autocomplete="postal-code"></label><label class="block text-sm font-semibold">Ville<input class="field mt-2" formControlName="city" autocomplete="address-level2"></label></div>
        <label class="block text-sm font-semibold">Étage, code d’entrée, stationnement<input class="field mt-2" formControlName="accessNotes"></label>
        <label class="block text-sm font-semibold">Décrivez le besoin<textarea class="field mt-2 py-4" rows="3" formControlName="description"></textarea></label>
        <label class="block text-sm font-semibold">Nom<input class="field mt-2" formControlName="name" autocomplete="name"></label>
        <label class="block text-sm font-semibold">Téléphone<input class="field mt-2" type="tel" formControlName="phone" autocomplete="tel"></label>
        <label class="block text-sm font-semibold">E-mail<input class="field mt-2" type="email" formControlName="email" autocomplete="email"></label>
        <p class="text-sm text-mute">Ces informations servent uniquement à ce rendez-vous. L’artisan voit votre adresse exacte et votre téléphone après avoir accepté.</p>
        @if(selected();as s){<p class="font-semibold text-ink">{{when(s.startsAt)}}</p>}
        @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
        <button class="primary" [disabled]="busy()">{{busy()?'Envoi…':'Demander ce rendez-vous'}}</button>
      </form>
    </div>
  } @else {<p class="panel text-mute">{{error()||'Chargement…'}}</p>}
</main>`})
export class PublicBookingPage implements OnInit {
  private api=inject(BookingApi);private route=inject(ActivatedRoute);private router=inject(Router);private fb=inject(FormBuilder);
  private slug='';private timer?:ReturnType<typeof setTimeout>;
  data=signal<BookingPageData|null>(null);day=signal('');selected=signal<Slot|null>(null);suggestions=signal<Suggestion[]>([]);error=signal('');busy=signal(false);
  form=this.fb.nonNullable.group({address:['',Validators.required],postcode:['',Validators.required],city:['',Validators.required],accessNotes:['',Validators.maxLength(300)],description:['',[Validators.required,Validators.maxLength(1000)]],name:['',Validators.required],phone:['',[Validators.required,Validators.pattern(/^\+?[0-9 .()-]{6,}$/)]],email:['',[Validators.required,Validators.email]]});
  ngOnInit(){this.slug=this.route.snapshot.paramMap.get('slug')!;this.load();}
  private load(){this.api.page(this.slug).subscribe({next:p=>{this.data.set(p);if(!this.days().some(d=>d.key===this.day()))this.day.set(this.days()[0]?.key??'');},error:()=>this.error.set('Cette page de réservation n’est pas disponible.')});}
  private key(value:string){return value.slice(0,10);}
  days(){const keys=new Map<string,string>();for(const s of this.data()?.slots??[])keys.set(this.key(s.startsAt),new Date(s.startsAt).toLocaleDateString('fr-FR',{weekday:'long',day:'numeric',month:'long',timeZone:'Europe/Paris'}));return [...keys].map(([key,label])=>({key,label}));}
  daySlots(){return (this.data()?.slots??[]).filter(s=>this.key(s.startsAt)===this.day());}
  time(value:string){return new Date(value).toLocaleTimeString('fr-FR',{hour:'2-digit',minute:'2-digit',timeZone:'Europe/Paris'});}
  when=formatWhen;
  // Service public de géocodage. fetch() évite d'y joindre les cookies et le jeton de l'application.
  suggest(){
    clearTimeout(this.timer);const q=this.form.controls.address.value.trim();
    if(q.length<5){this.suggestions.set([]);return;}
    this.timer=setTimeout(async()=>{
      try{
        const response=await fetch('https://data.geopf.fr/geocodage/search?limit=4&q='+encodeURIComponent(q),{credentials:'omit',referrerPolicy:'no-referrer'});
        const body=await response.json();
        if(q===this.form.controls.address.value.trim())this.suggestions.set(body.features.map((f:{properties:Suggestion})=>f.properties));
      }catch{this.suggestions.set([]);}
    },300);
  }
  pick(s:Suggestion){clearTimeout(this.timer);this.form.patchValue({address:s.name,postcode:s.postcode,city:s.city});this.suggestions.set([]);}
  send(){
    const slot=this.selected();
    if(!slot){this.error.set('Choisissez un créneau.');return;}
    if(this.form.invalid){this.error.set('Complétez l’adresse, le besoin, le nom, un téléphone et un e-mail valides.');return;}
    this.busy.set(true);this.error.set('');
    this.api.book(this.slug,{startsAt:slot.startsAt,...this.form.getRawValue()}).subscribe({
      next:r=>this.router.navigate(['/rdv',r.token]),
      error:e=>{this.busy.set(false);if(e.status===409){this.selected.set(null);this.load();this.error.set('Ce créneau vient d’être pris. Choisissez-en un autre.');}else this.error.set(e.error?.detail||'Envoi impossible. Réessayez.');}
    });
  }
}
