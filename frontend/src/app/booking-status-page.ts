import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { Observable } from 'rxjs';
import { BookingApi, STATUS_LABELS, Slot, Tracking, formatWhen } from './booking-api';
import { PublicHeader } from './public-header';

@Component({standalone:true,imports:[PublicHeader],template:`
<app-public-header />
<main class="mx-auto max-w-xl space-y-5 p-4 lg:py-8">
  <div><h1 class="text-2xl font-bold text-ink">Mon rendez-vous</h1><p class="text-sm text-mute">Gardez l’adresse de cette page pour suivre, déplacer ou annuler.</p></div>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(data();as r){
    <section class="panel space-y-2"><div class="flex justify-between gap-3"><strong>{{r.artisan}}</strong><strong class="text-brand">{{labels[r.status]}}</strong></div><p>{{when(r.startsAt)}}</p><p class="text-sm text-mute">{{r.address}}</p>@if(r.photoCount){<p class="text-sm text-mute">{{r.photoCount}} photo(s) jointe(s)</p>}@if(r.artisanPhone){<a class="secondary flex items-center justify-center" [href]="'tel:'+r.artisanPhone">Appeler l’artisan</a>}</section>
    @if(r.status==='PENDING'){<p class="panel text-mute">L’artisan doit confirmer. Sans réponse sous 24 heures, la demande expire.</p>}
    @if(r.status==='PROPOSED'){<section class="panel space-y-3"><p>L’artisan vous propose ce nouveau créneau : <strong>{{when(r.startsAt)}}</strong>.</p><button type="button" class="primary" (click)="run(api.confirm(ref))">Accepter ce créneau</button></section>}
    @if(r.status==='PENDING'&&r.photoCount<3){<label class="block text-sm font-semibold">Ajouter des photos<input class="field mt-2 py-4" type="file" accept="image/jpeg,image/png" multiple (change)="photos($event)"></label>}
    @if(active(r)){
      <button type="button" class="secondary" (click)="openSlots(r)">Déplacer le rendez-vous</button>
      @if(slots();as list){<section class="panel space-y-3"><label class="block text-sm font-semibold">Nouveau créneau<select class="field mt-2" #pick><option value="">Choisir</option>@for(s of list;track s.startsAt){<option [value]="s.startsAt">{{when(s.startsAt)}}</option>}</select></label><button type="button" class="primary" (click)="pick.value&&run(api.reschedule(ref,pick.value))">Demander ce créneau</button></section>}
      <button type="button" class="secondary !text-danger" (click)="cancel()">{{confirming()?'Confirmer l’annulation':'Annuler le rendez-vous'}}</button>
    }
    @if(r.canReview){<section class="panel space-y-3"><h2 class="text-lg font-semibold">Votre avis</h2><label class="block text-sm font-semibold">Note<select class="field mt-2" #note><option value="5">5 sur 5</option><option value="4">4 sur 5</option><option value="3">3 sur 5</option><option value="2">2 sur 5</option><option value="1">1 sur 5</option></select></label><label class="block text-sm font-semibold">Commentaire (facultatif, publié avec votre prénom)<textarea class="field mt-2 py-4" rows="3" maxlength="1000" #comment></textarea></label><button type="button" class="primary" (click)="run(api.review(ref,+note.value,comment.value))">Publier mon avis</button></section>}
    @if(r.rating){<p class="panel">Vous avez donné la note de {{r.rating}}/5.</p>}
    <button type="button" class="secondary" (click)="copy()">{{copied()?'Lien copié':'Copier le lien de cette page'}}</button>
    <button type="button" class="secondary" (click)="refresh()">Actualiser</button>
  }
</main>`})
export class BookingStatusPage implements OnInit {
  api=inject(BookingApi);private route=inject(ActivatedRoute);ref='';
  data=signal<Tracking|null>(null);slots=signal<Slot[]|null>(null);error=signal('');confirming=signal(false);copied=signal(false);
  labels=STATUS_LABELS;when=formatWhen;
  ngOnInit(){
    this.ref=this.route.snapshot.paramMap.get('token')!;this.refresh();
    if(this.route.snapshot.queryParamMap.get('photos'))this.error.set('La demande est envoyée, mais les photos n’ont pas pu être ajoutées. Réessayez ci-dessous.');
  }
  refresh(){this.api.tracking(this.ref).subscribe({next:r=>this.data.set(r),error:()=>this.error.set('Rendez-vous introuvable.')});}
  active(r:Tracking){return ['PENDING','PROPOSED','ACCEPTED'].includes(r.status)&&new Date(r.startsAt)>new Date();}
  run(request:Observable<Tracking>){
    this.error.set('');
    request.subscribe({next:r=>{this.data.set(r);this.slots.set(null);this.confirming.set(false);},error:e=>{this.error.set(e.error?.detail||'Action impossible.');this.refresh();}});
  }
  photos(event:Event){const files=[...((event.target as HTMLInputElement).files??[])];if(files.length)this.run(this.api.addPhotos(this.ref,files));}
  openSlots(r:Tracking){this.api.page(r.artisanSlug).subscribe({next:p=>this.slots.set(p.slots),error:()=>this.error.set('Les créneaux ne sont pas disponibles.')});}
  copy(){navigator.clipboard.writeText(location.href).then(()=>this.copied.set(true));}
  cancel(){if(!this.confirming()){this.confirming.set(true);return;}this.run(this.api.cancel(this.ref));}
}
