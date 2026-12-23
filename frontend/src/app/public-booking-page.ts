import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { BookingApi, BookingPageData, Slot, dayKey, formatTime, formatWhen } from './booking-api';
import { AddressSearch, Address } from './address-search';
import { PublicHeader } from './public-header';

@Component({standalone:true,imports:[ReactiveFormsModule,RouterLink,AddressSearch,PublicHeader],template:`
<app-public-header />
<main class="mx-auto max-w-5xl space-y-5 p-4 lg:py-8">
  @if(data();as page){
    <div><h1 class="text-2xl font-bold text-ink lg:text-3xl">{{page.name}}</h1><p class="text-sm text-mute">{{page.trades.join(', ')||'Artisan'}}@if(page.city){ · {{page.city}}} · Rendez-vous de {{page.slotMinutes}} minutes@if(page.reviewCount){ · Note {{page.rating}}/5 ({{page.reviewCount}} avis)}</p></div>
    <div class="space-y-5 lg:grid lg:grid-cols-2 lg:items-start lg:gap-5 lg:space-y-0">
      <div class="space-y-5">
        <section class="panel space-y-4" aria-label="Créneaux disponibles">
          <h2 class="text-lg font-semibold">1. Choisissez un créneau</h2>
          @if(page.slots.length===0){<p class="text-mute">Aucun créneau disponible dans les prochaines semaines.</p>}
          @else{
            <label class="block text-sm font-semibold">Jour<select class="field mt-2" (change)="day.set($any($event.target).value)">@for(d of days();track d.key){<option [value]="d.key" [selected]="d.key===day()">{{d.label}}</option>}</select></label>
            <div class="grid grid-cols-3 gap-2 sm:grid-cols-4">@for(s of daySlots();track s.startsAt){<button type="button" class="min-h-14 rounded-2xl border font-semibold" [class]="selected()?.startsAt===s.startsAt?'border-brand bg-brand text-white':'border-line bg-card text-brand'" [attr.aria-pressed]="selected()?.startsAt===s.startsAt" (click)="selected.set(s)">{{time(s.startsAt)}}</button>}</div>
          }
        </section>
        @if(page.reviews.length){<section class="panel space-y-3"><h2 class="text-lg font-semibold">Avis de clients</h2>@for(r of page.reviews;track r.createdAt){<div><p class="font-semibold">{{r.author}} · {{r.rating}}/5</p>@if(r.comment){<p class="text-sm">{{r.comment}}</p>}</div>}</section>}
      </div>
      <form class="panel space-y-4" [formGroup]="form" (ngSubmit)="send()">
        <h2 class="text-lg font-semibold">2. Vos coordonnées</h2>
        @if(!signedIn()){<p class="text-sm text-mute"><a routerLink="/compte" class="text-brand underline">Connectez-vous</a> pour retrouver vos rendez-vous. Ce n’est pas obligatoire.</p>}
        <app-address-search label="Adresse des travaux" [value]="form.controls.address.value" (typed)="form.controls.address.setValue($event)" (picked)="pick($event)" />
        <div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Code postal<input class="field mt-2" formControlName="postcode" autocomplete="postal-code"></label><label class="block text-sm font-semibold">Ville<input class="field mt-2" formControlName="city" autocomplete="address-level2"></label></div>
        <label class="block text-sm font-semibold">Étage, code d’entrée, stationnement<input class="field mt-2" formControlName="accessNotes"></label>
        <label class="block text-sm font-semibold">Décrivez le besoin<textarea class="field mt-2 py-4" rows="3" formControlName="description"></textarea></label>
        <label class="block text-sm font-semibold">Photos (3 au maximum, facultatif)<input class="field mt-2 py-4" type="file" accept="image/jpeg,image/png" multiple (change)="choosePhotos($event)"></label>
        <label class="block text-sm font-semibold">Nom<input class="field mt-2" formControlName="name" autocomplete="name"></label>
        <label class="block text-sm font-semibold">Téléphone<input class="field mt-2" type="tel" formControlName="phone" autocomplete="tel"></label>
        <label class="block text-sm font-semibold">E-mail<input class="field mt-2" type="email" formControlName="email" autocomplete="email"></label>
        <p class="text-sm text-mute">Ces informations servent à ce rendez-vous. L’artisan voit votre adresse exacte et votre téléphone après avoir accepté.</p>
        @if(selected();as s){<p class="font-semibold text-ink">{{when(s.startsAt)}}</p>}
        @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
        <button class="primary" [disabled]="busy()">{{busy()?'Envoi…':'Demander ce rendez-vous'}}</button>
      </form>
    </div>
  } @else {<p class="panel text-mute">{{error()||'Chargement…'}}</p>}
</main>`})
export class PublicBookingPage implements OnInit {
  private api=inject(BookingApi);private route=inject(ActivatedRoute);private router=inject(Router);private fb=inject(FormBuilder);
  private slug='';private photos:File[]=[];
  data=signal<BookingPageData|null>(null);day=signal('');selected=signal<Slot|null>(null);error=signal('');busy=signal(false);signedIn=signal(false);
  form=this.fb.nonNullable.group({address:['',Validators.required],postcode:['',Validators.required],city:['',Validators.required],accessNotes:['',Validators.maxLength(300)],description:['',[Validators.required,Validators.maxLength(1000)]],name:['',Validators.required],phone:['',[Validators.required,Validators.pattern(/^\+?[0-9 .()-]{6,}$/)]],email:['',[Validators.required,Validators.email]]});
  time=formatTime;when=formatWhen;
  ngOnInit(){
    this.slug=this.route.snapshot.paramMap.get('slug')!;this.load(this.route.snapshot.queryParamMap.get('creneau'));
    // Un 401 signifie simplement que le visiteur n'a pas de compte ouvert.
    this.api.me().subscribe({next:a=>{this.signedIn.set(true);this.form.patchValue({name:a.name,email:a.email,phone:a.phone??'',address:a.address??'',postcode:a.postcode??'',city:a.city??''});},error:()=>this.signedIn.set(false)});
  }
  private load(wanted:string|null=null){
    this.api.page(this.slug).subscribe({next:p=>{
      this.data.set(p);
      const slot=p.slots.find(s=>s.startsAt===wanted);
      if(slot){this.selected.set(slot);this.day.set(dayKey(slot.startsAt));}
      else if(!this.days().some(d=>d.key===this.day()))this.day.set(this.days()[0]?.key??'');
    },error:()=>this.error.set('Cette page de réservation n’est pas disponible.')});
  }
  days(){const keys=new Map<string,string>();for(const s of this.data()?.slots??[])keys.set(dayKey(s.startsAt),new Date(s.startsAt).toLocaleDateString('fr-FR',{weekday:'long',day:'numeric',month:'long',timeZone:'Europe/Paris'}));return [...keys].map(([key,label])=>({key,label}));}
  daySlots(){return (this.data()?.slots??[]).filter(s=>dayKey(s.startsAt)===this.day());}
  pick(a:Address){this.form.patchValue({address:a.name,postcode:a.postcode,city:a.city});}
  choosePhotos(event:Event){
    const files=[...((event.target as HTMLInputElement).files??[])];
    if(files.length>3||files.some(f=>f.size>30_000_000)){this.error.set('Trois photos au maximum, de 30 Mo chacune.');(event.target as HTMLInputElement).value='';this.photos=[];return;}
    this.photos=files;this.error.set('');
  }
  send(){
    const slot=this.selected();
    if(!slot){this.error.set('Choisissez un créneau.');return;}
    if(this.form.invalid){this.error.set('Complétez l’adresse, le besoin, le nom, un téléphone et un e-mail valides.');return;}
    this.busy.set(true);this.error.set('');
    this.api.book(this.slug,{startsAt:slot.startsAt,...this.form.getRawValue()}).subscribe({
      next:async r=>{
        let photosFailed=false;
        if(this.photos.length){try{await firstValueFrom(this.api.addPhotos(r.token,this.photos));}catch{photosFailed=true;}}
        this.router.navigate(['/rdv',r.token],{queryParams:photosFailed?{photos:'echec'}:{}});
      },
      error:e=>{this.busy.set(false);if(e.status===409){this.selected.set(null);this.load();this.error.set('Ce créneau vient d’être pris. Choisissez-en un autre.');}else this.error.set(e.error?.detail||'Envoi impossible. Réessayez.');}
    });
  }
}
